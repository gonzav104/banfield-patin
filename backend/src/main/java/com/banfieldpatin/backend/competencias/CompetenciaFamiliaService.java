package com.banfieldpatin.backend.competencias;

import static com.banfieldpatin.backend.competencias.ConvocatoriasFamilia.ALCANCE;
import static com.banfieldpatin.backend.competencias.ConvocatoriasFamilia.puedeResponder;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.dto.CambioPublicado;
import com.banfieldpatin.backend.competencias.dto.CompetenciaDeFamilia;
import com.banfieldpatin.backend.competencias.dto.CompetenciasDeFamilia;
import com.banfieldpatin.backend.competencias.dto.DeportistaConvocado;
import com.banfieldpatin.backend.competencias.dto.DetalleCompetenciaDeFamilia;
import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ResumenCompetenciasFamilia;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Competencias para FAMILIA (F6-3).
 *
 * <ul>
 * <li><b>Alcance (R4):</b> solo competencias publicadas con algún deportista propio (vínculo ACTIVO, familia activa, misma
 * escuela) convocado, o desconvocado después de publicar. La autorización es el WHERE, y todo lo que queda fuera es el
 * mismo 404.</li>
 * <li><b>Bandera:</b> apagada, las lecturas responden {@code habilitado=false} sin consultar la base y la escritura 503.</li>
 * <li><b>Plazo (R11):</b> lo decide la hora de la base ({@code clock_timestamp()}), acá y otra vez en el disparador de
 * V41.</li>
 * <li><b>Concurrencia:</b> competencia {@code FOR SHARE} (antes de tocar la inscripción: ADMIN la toma
 * {@code FOR NO KEY UPDATE} primero) → usuario y familia {@code FOR SHARE} → deportista {@code FOR NO KEY UPDATE} →
 * vínculo {@code FOR SHARE}, el mismo orden que la carga documental; CAS por versión de la convocatoria.</li>
 * <li><b>Privacidad:</b> sin observaciones, motivos, autores ni deportistas ajenos. Auditoría con ids y estados.</li>
 * </ul>
 */
@Service
public class CompetenciaFamiliaService {

	private static final String COLUMNAS = """
			SELECT c.id, t.anio, c.nombre, c.tipo, c.lugar, c.fecha, c.fecha_limite_confirmacion, c.descripcion, c.estado
			""";
	private static final String VISIBLES = """
			 FROM gestion_patin.competencia c
			 JOIN gestion_patin.temporada t ON t.id = c.temporada_id AND t.escuela_id = c.escuela_id
			 WHERE c.escuela_id = :escuela AND c.publicada_en IS NOT NULL
			   AND EXISTS (SELECT 1
			""" + ALCANCE + ")";

	/**
	 * Las visibles con su situación. {@code now()} es el inicio de la transacción: el resumen y la página miran el mismo
	 * instante aunque un plazo venza entre las dos sentencias.
	 */
	private static final String CON_SITUACION = """
			 FROM (
				SELECT c.id, t.anio, c.nombre, c.tipo, c.lugar, c.fecha, c.fecha_limite_confirmacion, c.descripcion, c.estado,
					   a.sin_responder,
					   CASE WHEN a.sin_responder > 0 THEN 'PENDIENTES'
							WHEN a.abiertas > 0 THEN 'RESPONDIDAS'
							WHEN c.estado <> 'FINALIZADA'
								AND c.fecha >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date THEN 'CERRADAS'
							ELSE 'HISTORIAL' END AS situacion
				 FROM gestion_patin.competencia c
				 JOIN gestion_patin.temporada t ON t.id = c.temporada_id AND t.escuela_id = c.escuela_id
				 CROSS JOIN LATERAL (
					SELECT count(*) AS propias,
						   count(*) FILTER (WHERE %1$s) AS abiertas,
						   count(*) FILTER (WHERE i.estado = 'SIN_RESPONDER' AND %1$s) AS sin_responder
					%2$s
				 ) a
				 WHERE c.escuela_id = :escuela AND c.publicada_en IS NOT NULL AND a.propias > 0
			 ) v
			""".formatted(puedeResponder("now()"), ALCANCE);

	private static final String DEPORTISTAS = """
			SELECT c.id AS competencia_id, a.*
			 FROM gestion_patin.competencia c
			 CROSS JOIN LATERAL (
				SELECT i.id AS inscripcion_id, i.deportista_id, d.nombre, d.apellido, i.estado, i.version,
					   i.desconvocado_en IS NULL AS convocado,
			""" + puedeResponder("clock_timestamp()") + " AS puede" + ALCANCE + """
			 ) a
			 WHERE c.escuela_id = :escuela AND c.publicada_en IS NOT NULL AND c.id IN (:ids)
			 ORDER BY lower(a.apellido), lower(a.nombre), a.deportista_id
			""";

	/** Cambios hechos después de publicar (S6): los de versión posterior a la que abrió la competencia. */
	private static final String CAMBIOS = """
			SELECT h.competencia_id, h.campo, h.valor_anterior, h.valor_nuevo, h.ocurrido_en
			 FROM gestion_patin.competencia_historial h
			 WHERE h.escuela_id = :escuela AND h.competencia_id IN (:ids) AND h.campo <> 'estado'
			   AND h.version > (SELECT p.version FROM gestion_patin.competencia_historial p
					WHERE p.competencia_id = h.competencia_id AND p.campo = 'estado' AND p.valor_nuevo = 'ABIERTA')
			 ORDER BY h.secuencia DESC
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public CompetenciaFamiliaService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	private record Fila(UUID id, int anio, String nombre, TipoCompetencia tipo, String lugar, LocalDate fecha,
			OffsetDateTime limite, String descripcion, EstadoCompetencia estado) {
	}

	private record Propio(UUID competencia, UUID inscripcion, DeportistaConvocado deportista) {
	}

	private record Cambio(UUID competencia, CambioPublicado dato) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public CompetenciasDeFamilia listar(UsuarioAutenticado usuario, SituacionFamilia situacion, Pageable pageable) {
		exigirFamilia(usuario);
		if (!propiedades.habilitado()) {
			return new CompetenciasDeFamilia(false, List.of(), pageable.getPageNumber(), pageable.getPageSize(), 0, null);
		}
		ResumenCompetenciasFamilia resumen = resumen(usuario);
		List<Fila> filas = jdbc
				.sql("SELECT v.*" + CON_SITUACION
						+ " WHERE CAST(:situacion AS text) IS NULL OR v.situacion = CAST(:situacion AS text)"
						+ " ORDER BY " + SituacionFamilia.orden(situacion) + " LIMIT :limite OFFSET :desde")
				.param("escuela", usuario.escuelaId()).param("familia", usuario.familiaId())
				.param("situacion", situacion == null ? null : situacion.name())
				.param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> fila(rs)).list();
		return new CompetenciasDeFamilia(true, completar(usuario, filas), pageable.getPageNumber(), pageable.getPageSize(),
				total(resumen, situacion), resumen);
	}

	private ResumenCompetenciasFamilia resumen(UsuarioAutenticado usuario) {
		return jdbc.sql("""
				SELECT count(*) FILTER (WHERE v.situacion = 'PENDIENTES') AS pendientes,
				       count(*) FILTER (WHERE v.situacion = 'RESPONDIDAS') AS respondidas,
				       count(*) FILTER (WHERE v.situacion = 'CERRADAS') AS cerradas,
				       count(*) FILTER (WHERE v.situacion = 'HISTORIAL') AS historial,
				       coalesce(sum(v.sin_responder), 0) AS respuestas
				""" + CON_SITUACION).param("escuela", usuario.escuelaId()).param("familia", usuario.familiaId())
				.query((rs, n) -> new ResumenCompetenciasFamilia(rs.getLong("pendientes"), rs.getLong("respondidas"),
						rs.getLong("cerradas"), rs.getLong("historial"), rs.getLong("respuestas")))
				.single();
	}

	private static long total(ResumenCompetenciasFamilia r, SituacionFamilia situacion) {
		return switch (situacion) {
			case null -> r.pendientes() + r.respondidas() + r.cerradas() + r.historial();
			case PENDIENTES -> r.pendientes();
			case RESPONDIDAS -> r.respondidas();
			case CERRADAS -> r.cerradas();
			case HISTORIAL -> r.historial();
		};
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public DetalleCompetenciaDeFamilia obtener(UsuarioAutenticado usuario, UUID competencia) {
		exigirFamilia(usuario);
		if (!propiedades.habilitado()) {
			return new DetalleCompetenciaDeFamilia(false, null);
		}
		Fila fila = jdbc.sql(COLUMNAS + VISIBLES + " AND c.id = :id").param("escuela", usuario.escuelaId())
				.param("familia", usuario.familiaId()).param("id", competencia).query((rs, n) -> fila(rs)).optional()
				.orElseThrow(CompetenciaAdminService::noEncontrada);
		return new DetalleCompetenciaDeFamilia(true, completar(usuario, List.of(fila)).getFirst());
	}

	private record Bloqueada(UUID temporada, TipoCompetencia tipo, EstadoCompetencia estado, OffsetDateTime limite) {
	}

	@Transactional
	public DeportistaConvocado responder(UsuarioAutenticado usuario, long versionSesion, UUID competencia,
			UUID deportista, RespuestaSolicitud pedido, DatosSolicitud datos) {
		exigirFamilia(usuario);
		if (!propiedades.habilitado()) {
			throw CompetenciaAdminService.deshabilitadas();
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = usuario.escuelaId();
		// El alcance se comprueba antes de esperar un bloqueo: lo ajeno responde 404 aunque la competencia esté retenida.
		propio(usuario, competencia, deportista);
		Bloqueada actual = jdbc.sql("""
				SELECT temporada_id, tipo, estado, fecha_limite_confirmacion FROM gestion_patin.competencia
				WHERE escuela_id = :escuela AND id = :id AND publicada_en IS NOT NULL
				FOR SHARE
				""").param("escuela", escuela).param("id", competencia)
				.query((rs, n) -> new Bloqueada(rs.getObject("temporada_id", UUID.class),
						TipoCompetencia.valueOf(rs.getString("tipo")), EstadoCompetencia.valueOf(rs.getString("estado")),
						rs.getObject("fecha_limite_confirmacion", OffsetDateTime.class)))
				.optional().orElseThrow(CompetenciaAdminService::noEncontrada);
		bloquearVinculo(usuario, versionSesion, deportista);
		// Se relee bajo los bloqueos: el vínculo, la convocatoria o la versión pudieron cambiar mientras esperaba.
		Propio propio = propio(usuario, competencia, deportista);
		DeportistaConvocado vigente = propio.deportista();
		if (actual.estado() != EstadoCompetencia.ABIERTA) {
			throw CompetenciaAdminService.noEditable(actual.estado());
		}
		if (!vigente.convocado()) {
			throw CompetenciaAdminService.conflicto("CONVOCATORIA_NO_VIGENTE", "El deportista ya no está convocado.");
		}
		if (jdbc.sql("SELECT clock_timestamp() > :limite").param("limite", actual.limite().withOffsetSameInstant(ZoneOffset.UTC))
				.query(Boolean.class).single()) {
			throw plazoVencido();
		}
		CompetenciaAdminService.exigirVersion(Long.parseLong(vigente.version()), pedido.versionEsperada());
		EstadoInscripcion respuesta = EstadoInscripcion.valueOf(pedido.respuesta().name());
		if (vigente.respuesta() == respuesta) {
			return vigente;
		}
		try {
			jdbc.sql("""
					UPDATE gestion_patin.inscripcion_competencia
					SET estado = :estado, version = version + 1, actualizado_por = :actor
					WHERE escuela_id = :escuela AND id = :id
					""").param("estado", respuesta.name()).param("actor", usuario.id()).param("escuela", escuela)
					.param("id", propio.inscripcion()).update();
		} catch (DataIntegrityViolationException e) {
			// El plazo pudo vencer entre el control y la escritura: el disparador mira la hora real.
			if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("F6_FUERA_DE_PLAZO")) {
				throw plazoVencido();
			}
			throw e;
		}
		CompetenciaAdminService.auditar(auditoria, usuario, AccionAuditoria.COMPETENCIA_RESPUESTA_FAMILIA, competencia,
				actual.temporada(), actual.tipo(), actual.estado(),
				Map.of("inscripcionId", propio.inscripcion().toString(), "familiaId", usuario.familiaId().toString(),
						"respuesta", respuesta.name()),
				datos);
		return propio(usuario, competencia, deportista).deportista();
	}

	/**
	 * Escuela, sesión y familia activas, deportista y vínculo, bloqueados hasta el commit: una revocación o una baja concurrente
	 * espera, y la que llegó antes se ve.
	 */
	private void bloquearVinculo(UsuarioAutenticado usuario, long versionSesion, UUID deportista) {
		// La sesión del token se vuelve a comprobar después de esperar: una revocación que llegó antes la anula.
		if (jdbc.sql("SELECT id FROM gestion_patin.escuela WHERE id = :escuela AND activa FOR SHARE")
				.param("escuela", usuario.escuelaId()).query(UUID.class).optional().isEmpty()
				|| jdbc.sql("""
						SELECT id FROM gestion_patin.usuario WHERE id = :usuario AND escuela_id = :escuela
						AND version_sesion = :version FOR SHARE
						""").param("usuario", usuario.id()).param("escuela", usuario.escuelaId())
						.param("version", versionSesion).query(UUID.class).optional().isEmpty()) {
			throw new ExcepcionNegocio(HttpStatus.UNAUTHORIZED, "SESION_NO_VIGENTE", "La sesión ya no está vigente.");
		}
		exigirBloqueado("""
				SELECT id FROM gestion_patin.usuario
				WHERE id = :usuario AND escuela_id = :escuela AND familia_id = :familia AND rol = 'FAMILIA' AND activo
				FOR SHARE
				""", usuario, deportista);
		exigirBloqueado("""
				SELECT id FROM gestion_patin.familia WHERE id = :familia AND escuela_id = :escuela AND activa FOR SHARE
				""", usuario, deportista);
		exigirBloqueado("""
				SELECT id FROM gestion_patin.deportista WHERE id = :deportista AND escuela_id = :escuela FOR NO KEY UPDATE
				""", usuario, deportista);
		exigirBloqueado("""
				SELECT id FROM gestion_patin.familia_deportista
				WHERE escuela_id = :escuela AND familia_id = :familia AND deportista_id = :deportista AND estado = 'ACTIVO'
				FOR SHARE
				""", usuario, deportista);
	}

	private void exigirBloqueado(String sql, UsuarioAutenticado usuario, UUID deportista) {
		boolean sinFila = jdbc.sql(sql).param("usuario", usuario.id()).param("escuela", usuario.escuelaId())
				.param("familia", usuario.familiaId()).param("deportista", deportista).query(UUID.class).list().isEmpty();
		if (sinFila) {
			throw CompetenciaAdminService.noEncontrada();
		}
	}

	private Propio propio(UsuarioAutenticado usuario, UUID competencia, UUID deportista) {
		return propios(usuario, List.of(competencia)).stream()
				.filter(p -> p.deportista().deportistaId().equals(deportista)).findFirst()
				.orElseThrow(CompetenciaAdminService::noEncontrada);
	}

	private List<Propio> propios(UsuarioAutenticado usuario, List<UUID> competencias) {
		return jdbc.sql(DEPORTISTAS).param("escuela", usuario.escuelaId()).param("familia", usuario.familiaId())
				.param("ids", competencias)
				.query((rs, n) -> new Propio(rs.getObject("competencia_id", UUID.class),
						rs.getObject("inscripcion_id", UUID.class),
						new DeportistaConvocado(rs.getObject("deportista_id", UUID.class), rs.getString("nombre"),
								rs.getString("apellido"), EstadoInscripcion.valueOf(rs.getString("estado")),
								rs.getBoolean("convocado"), rs.getBoolean("puede"), Long.toString(rs.getLong("version")))))
				.list();
	}

	/** Deportistas y cambios de toda la página en dos sentencias. */
	private List<CompetenciaDeFamilia> completar(UsuarioAutenticado usuario, List<Fila> filas) {
		if (filas.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = filas.stream().map(Fila::id).toList();
		Map<UUID, List<DeportistaConvocado>> deportistas = new LinkedHashMap<>();
		propios(usuario, ids)
				.forEach(p -> deportistas.computeIfAbsent(p.competencia(), k -> new ArrayList<>()).add(p.deportista()));
		Map<UUID, List<CambioPublicado>> cambios = new LinkedHashMap<>();
		jdbc.sql(CAMBIOS).param("escuela", usuario.escuelaId()).param("ids", ids)
				.query((rs, n) -> new Cambio(rs.getObject("competencia_id", UUID.class),
						new CambioPublicado(CompetenciaAdminService.campo(rs.getString("campo")),
								rs.getString("valor_anterior"), rs.getString("valor_nuevo"),
								rs.getObject("ocurrido_en", OffsetDateTime.class).toInstant())))
				.list().forEach(c -> cambios.computeIfAbsent(c.competencia(), k -> new ArrayList<>()).add(c.dato()));
		return filas.stream()
				.map(f -> new CompetenciaDeFamilia(f.id(), f.anio(), f.nombre(), f.tipo(), f.lugar(), f.fecha(),
						f.limite().toInstant(), f.descripcion(), f.estado(), deportistas.getOrDefault(f.id(), List.of()),
						cambios.getOrDefault(f.id(), List.of())))
				.toList();
	}

	private static Fila fila(ResultSet rs) throws SQLException {
		return new Fila(rs.getObject("id", UUID.class), rs.getInt("anio"), rs.getString("nombre"),
				TipoCompetencia.valueOf(rs.getString("tipo")), rs.getString("lugar"),
				rs.getObject("fecha", LocalDate.class), rs.getObject("fecha_limite_confirmacion", OffsetDateTime.class),
				rs.getString("descripcion"), EstadoCompetencia.valueOf(rs.getString("estado")));
	}

	private static ExcepcionNegocio plazoVencido() {
		return CompetenciaAdminService.conflicto("FECHA_LIMITE_VENCIDA",
				"Venció el plazo para responder esta competencia.");
	}

	private static void exigirFamilia(UsuarioAutenticado usuario) {
		if (usuario.rol() != Rol.FAMILIA || usuario.familiaId() == null) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
	}
}
