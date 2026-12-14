package com.banfieldpatin.backend.competencias;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService.Bloqueada;
import com.banfieldpatin.backend.competencias.dto.CandidatoRespuesta;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaRespuesta;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaResultado;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.EstadoDeportivo;

/**
 * Convocatoria de una competencia para ADMIN (F6-2): candidatos, convocados, convocar y desconvocar.
 *
 * <ul>
 * <li><b>R1:</b> solo se convoca (o se vuelve a convocar) a un deportista activo con fila {@code ACTIVO} en la temporada de
 * la competencia; el resto se informa como omitido.</li>
 * <li><b>Concurrencia:</b> toda escritura bloquea primero la competencia, así que el estado y la cantidad de convocados no
 * cambian mientras se decide. Convocar es idempotente; desconvocar usa CAS sobre la versión de la convocatoria.</li>
 * <li><b>Nada se borra:</b> desconvocar marca la fila y conserva la respuesta; volver a convocar la recupera (R3).</li>
 * <li><b>Auditoría:</b> ids y cantidades, sin nombres ni motivos.</li>
 * </ul>
 */
@Service
public class ConvocatoriaAdminService {

	private static final String SIN_PERSONAS_REPETIDAS = """
			 FROM gestion_patin.deportista d
			 LEFT JOIN gestion_patin.deportista_temporada dt
			        ON dt.deportista_id = d.id AND dt.escuela_id = d.escuela_id AND dt.temporada_id = :temporada
			 LEFT JOIN gestion_patin.inscripcion_competencia i
			        ON i.deportista_id = d.id AND i.escuela_id = d.escuela_id AND i.competencia_id = :competencia
			 WHERE d.escuela_id = :escuela
			""";
	private static final String COLUMNAS_PERSONA = """
			SELECT d.id, d.nombre, d.apellido, d.activo, dt.categoria, dt.divisional, dt.estado_deportivo,
			       i.id AS inscripcion_id, i.desconvocado_en
			""";
	private static final String ORDEN_PERSONA = " ORDER BY lower(d.apellido), lower(d.nombre), d.id";

	private static final String CONVOCATORIAS = """
			SELECT i.id, i.deportista_id, d.nombre, d.apellido, i.estado, i.convocado_en, i.fecha_respuesta, i.version,
			       i.desconvocado_en
			 FROM gestion_patin.inscripcion_competencia i
			 JOIN gestion_patin.deportista d ON d.id = i.deportista_id AND d.escuela_id = i.escuela_id
			 WHERE i.escuela_id = :escuela AND i.competencia_id = :competencia
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public ConvocatoriaAdminService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	private record Persona(UUID id, String nombre, String apellido, String categoria, String divisional,
			MotivoOmision motivo, UUID inscripcion, boolean desconvocada) {

		boolean convocada() {
			return inscripcion != null && !desconvocada;
		}
	}

	@Transactional(readOnly = true)
	public Pagina<CandidatoRespuesta> candidatos(UsuarioAutenticado admin, UUID competencia, Pageable pageable) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		UUID temporada = temporadaDe(escuela, competencia);
		long total = jdbc.sql("SELECT count(*) FROM gestion_patin.deportista WHERE escuela_id = :escuela")
				.param("escuela", escuela).query(Long.class).single();
		List<Persona> personas = jdbc
				.sql(COLUMNAS_PERSONA + SIN_PERSONAS_REPETIDAS + ORDEN_PERSONA + " LIMIT :limite OFFSET :desde")
				.param("temporada", temporada).param("competencia", competencia).param("escuela", escuela)
				.param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> persona(rs)).list();
		var avisos = AdvertenciasCompetencia.de(jdbc, escuela, competencia, personas.stream().map(Persona::id).toList());
		List<CandidatoRespuesta> filas = personas.stream()
				.map(p -> new CandidatoRespuesta(p.id(), p.nombre(), p.apellido(), p.categoria(), p.divisional(),
						p.motivo() == null, p.motivo(), p.convocada(), avisos.get(p.id())))
				.toList();
		return new Pagina<>(filas, pageable.getPageNumber(), pageable.getPageSize(), total);
	}

	@Transactional(readOnly = true)
	public Pagina<ConvocatoriaRespuesta> listar(UsuarioAutenticado admin, UUID competencia, Pageable pageable) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		temporadaDe(escuela, competencia);
		long total = CompetenciaAdminService.contarConvocados(jdbc, escuela, competencia);
		List<ConvocatoriaRespuesta> filas = jdbc
				.sql(CONVOCATORIAS + " AND i.desconvocado_en IS NULL" + ORDEN_PERSONA + " LIMIT :limite OFFSET :desde")
				.param("escuela", escuela).param("competencia", competencia).param("limite", pageable.getPageSize())
				.param("desde", pageable.getOffset()).query((rs, n) -> convocatoria(rs)).list();
		return new Pagina<>(filas, pageable.getPageNumber(), pageable.getPageSize(), total);
	}

	@Transactional
	public ConvocatoriaResultado convocar(UsuarioAutenticado admin, UUID competencia, List<UUID> deportistas,
			DatosSolicitud datos) {
		return materializar(admin, competencia, new LinkedHashSet<>(deportistas), datos);
	}

	/** «Convocar todos»: cada deportista de la escuela que hoy cumple R1, incluidos los desconvocados antes. */
	@Transactional
	public ConvocatoriaResultado convocarTodos(UsuarioAutenticado admin, UUID competencia, DatosSolicitud datos) {
		return materializar(admin, competencia, null, datos);
	}

	@Transactional
	public ConvocatoriaRespuesta desconvocar(UsuarioAutenticado admin, UUID competencia, UUID convocatoria,
			Desconvocatoria pedido, DatosSolicitud datos) {
		Bloqueada actual = bloquearModificable(admin, competencia);
		UUID escuela = admin.escuelaId();
		record Fila(long version, boolean desconvocada) {
		}
		Fila fila = jdbc.sql("""
				SELECT version, desconvocado_en IS NOT NULL AS desconvocada FROM gestion_patin.inscripcion_competencia
				WHERE escuela_id = :escuela AND competencia_id = :competencia AND id = :id
				""").param("escuela", escuela).param("competencia", competencia).param("id", convocatoria)
				.query((rs, n) -> new Fila(rs.getLong("version"), rs.getBoolean("desconvocada"))).optional()
				.orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "CONVOCATORIA_NO_ENCONTRADA",
						"La convocatoria no existe."));
		CompetenciaAdminService.exigirVersion(fila.version(), pedido.versionEsperada());
		if (fila.desconvocada()) {
			throw CompetenciaAdminService.conflicto("CONVOCATORIA_NO_VIGENTE", "El deportista ya no está convocado.");
		}
		if (actual.estado() == EstadoCompetencia.ABIERTA) {
			if (pedido.motivo() == null) {
				throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos inválidos en la solicitud.",
						List.of(new DetalleError("motivo", "Publicada la competencia, el motivo es obligatorio.")));
			}
			if (CompetenciaAdminService.contarConvocados(jdbc, escuela, competencia) <= 1) {
				throw CompetenciaAdminService.sinConvocados();
			}
		}
		jdbc.sql("""
				UPDATE gestion_patin.inscripcion_competencia
				SET desconvocado_en = now(), motivo_desconvocatoria = :motivo, version = version + 1, actualizado_por = :actor
				WHERE escuela_id = :escuela AND id = :id
				""").param("motivo", pedido.motivo()).param("actor", admin.id()).param("escuela", escuela)
				.param("id", convocatoria).update();
		CompetenciaAdminService.auditar(auditoria, admin, AccionAuditoria.COMPETENCIA_DESCONVOCATORIA, competencia,
				actual.temporada(), actual.tipo(), actual.estado(), Map.of("inscripcionId", convocatoria.toString()), datos);
		return jdbc.sql(CONVOCATORIAS + " AND i.id = :id").param("escuela", escuela).param("competencia", competencia)
				.param("id", convocatoria).query((rs, n) -> convocatoria(rs)).single();
	}

	/** @param pedidos deportistas elegidos, o {@code null} para todos los de la escuela */
	private ConvocatoriaResultado materializar(UsuarioAutenticado admin, UUID competencia, Set<UUID> pedidos,
			DatosSolicitud datos) {
		Bloqueada actual = bloquearModificable(admin, competencia);
		UUID escuela = admin.escuelaId();
		var consulta = jdbc.sql(COLUMNAS_PERSONA + SIN_PERSONAS_REPETIDAS
				+ (pedidos == null ? "" : " AND d.id IN (:pedidos)") + ORDEN_PERSONA)
				.param("temporada", actual.temporada()).param("competencia", competencia).param("escuela", escuela);
		if (pedidos != null) {
			consulta = consulta.param("pedidos", pedidos);
		}
		List<Persona> personas = consulta.query((rs, n) -> persona(rs)).list();
		// Uno inexistente o de otra escuela es el mismo 404 y no se convoca a nadie.
		if (pedidos != null && personas.size() != pedidos.size()) {
			throw DeportistaAdminService.deportistaNoEncontrado();
		}
		List<UUID> nuevos = new ArrayList<>();
		List<UUID> reconvocados = new ArrayList<>();
		List<UUID> inscripciones = new ArrayList<>();
		List<UUID> yaConvocados = new ArrayList<>();
		List<ConvocatoriaResultado.Omitido> omitidos = new ArrayList<>();
		for (Persona p : personas) {
			if (p.convocada()) {
				yaConvocados.add(p.id());
			} else if (p.motivo() != null) {
				omitidos.add(new ConvocatoriaResultado.Omitido(p.id(), p.nombre(), p.apellido(), p.motivo()));
			} else if (p.inscripcion() == null) {
				nuevos.add(p.id());
			} else {
				reconvocados.add(p.id());
				inscripciones.add(p.inscripcion());
			}
		}
		if (!nuevos.isEmpty()) {
			jdbc.sql("""
					INSERT INTO gestion_patin.inscripcion_competencia (escuela_id, competencia_id, deportista_id, actualizado_por)
					SELECT d.escuela_id, :competencia, d.id, :actor FROM gestion_patin.deportista d
					WHERE d.escuela_id = :escuela AND d.id IN (:ids)
					""").param("competencia", competencia).param("actor", admin.id()).param("escuela", escuela)
					.param("ids", nuevos).update();
		}
		if (!inscripciones.isEmpty()) {
			jdbc.sql("""
					UPDATE gestion_patin.inscripcion_competencia
					SET desconvocado_en = NULL, motivo_desconvocatoria = NULL, version = version + 1, actualizado_por = :actor
					WHERE escuela_id = :escuela AND id IN (:ids)
					""").param("actor", admin.id()).param("escuela", escuela).param("ids", inscripciones).update();
		}
		// Repetir la acción sin cambios no deja rastro.
		if (!nuevos.isEmpty() || !reconvocados.isEmpty()) {
			CompetenciaAdminService.auditar(auditoria, admin, AccionAuditoria.COMPETENCIA_CONVOCATORIA, competencia,
					actual.temporada(), actual.tipo(), actual.estado(),
					Map.of("convocados", nuevos.size(), "reconvocados", reconvocados.size()), datos);
		}
		return new ConvocatoriaResultado(nuevos, reconvocados, yaConvocados, omitidos);
	}

	private Bloqueada bloquearModificable(UsuarioAutenticado admin, UUID competencia) {
		exigirEscritura(admin, propiedades);
		lockTimeout.aplicar(propiedades.lockTimeout());
		Bloqueada actual = bloquear(jdbc, admin.escuelaId(), competencia);
		if (!actual.modificable()) {
			throw CompetenciaAdminService.noEditable(actual.estado());
		}
		return actual;
	}

	private UUID temporadaDe(UUID escuela, UUID competencia) {
		return jdbc.sql("SELECT temporada_id FROM gestion_patin.competencia WHERE escuela_id = :escuela AND id = :id")
				.param("escuela", escuela).param("id", competencia).query(UUID.class).optional()
				.orElseThrow(CompetenciaAdminService::noEncontrada);
	}

	private static Persona persona(ResultSet rs) throws SQLException {
		String estado = rs.getString("estado_deportivo");
		return new Persona(rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("apellido"),
				rs.getString("categoria"), rs.getString("divisional"), motivo(rs.getBoolean("activo"), estado),
				rs.getObject("inscripcion_id", UUID.class), rs.getObject("desconvocado_en") != null);
	}

	/** R1: {@code null} si se puede convocar. */
	static MotivoOmision motivo(boolean activo, String estadoDeportivo) {
		if (!activo) {
			return MotivoOmision.DEPORTISTA_INACTIVO;
		}
		if (estadoDeportivo == null) {
			return MotivoOmision.SIN_TEMPORADA;
		}
		return switch (EstadoDeportivo.valueOf(estadoDeportivo)) {
			case ACTIVO -> null;
			case INACTIVO -> MotivoOmision.ESTADO_INACTIVO;
			case SUSPENDIDO -> MotivoOmision.ESTADO_SUSPENDIDO;
		};
	}

	private static ConvocatoriaRespuesta convocatoria(ResultSet rs) throws SQLException {
		OffsetDateTime respuesta = rs.getObject("fecha_respuesta", OffsetDateTime.class);
		Instant respondida = respuesta == null ? null : respuesta.toInstant();
		return new ConvocatoriaRespuesta(rs.getObject("id", UUID.class), rs.getObject("deportista_id", UUID.class),
				rs.getString("nombre"), rs.getString("apellido"), EstadoInscripcion.valueOf(rs.getString("estado")),
				rs.getObject("convocado_en", OffsetDateTime.class).toInstant(), respondida,
				Long.toString(rs.getLong("version")));
	}
}
