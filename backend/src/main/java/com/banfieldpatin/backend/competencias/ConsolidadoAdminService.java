package com.banfieldpatin.backend.competencias;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService.Bloqueada;
import com.banfieldpatin.backend.competencias.dto.ConsolidadoRespuesta;
import com.banfieldpatin.backend.competencias.dto.EntradaHistorialConvocatoria;
import com.banfieldpatin.backend.competencias.dto.FilaConsolidado;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.competencias.dto.TotalesConvocatoria;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Consolidado de una competencia para ADMIN (F6-4): totales y detalle con advertencias, respuesta registrada o corregida por
 * ADMIN e historial de cada convocatoria.
 *
 * <ul>
 * <li><b>Totales (RF-17):</b> solo convocatorias vigentes; las desconvocadas se informan aparte. Totales, filas y
 * advertencias salen de una misma foto ({@code REPEATABLE READ}).</li>
 * <li><b>Advertencias (S1, R2):</b> se calculan al leer y nunca bloquean.</li>
 * <li><b>Respuesta de ADMIN (S4):</b> solo en {@code ABIERTA}, antes o después del límite, con observación obligatoria y CAS
 * sobre la versión de la convocatoria, con la competencia bloqueada. En {@code CERRADA}, {@code FINALIZADA} y
 * {@code CANCELADA} el listado se lee y no cambia (S5).</li>
 * <li><b>Auditoría:</b> ids y respuesta, sin observación ni datos personales.</li>
 * </ul>
 */
@Service
public class ConsolidadoAdminService {

	private static final String FILAS = """
			 FROM gestion_patin.inscripcion_competencia i
			 JOIN gestion_patin.deportista d ON d.id = i.deportista_id AND d.escuela_id = i.escuela_id
			 LEFT JOIN gestion_patin.usuario u ON u.id = i.respondido_por AND u.escuela_id = i.escuela_id
			 WHERE i.escuela_id = :escuela AND i.competencia_id = :competencia
			""";
	private static final String COLUMNAS = """
			SELECT i.id, i.deportista_id, d.nombre, d.apellido, i.estado, i.convocado_en, i.fecha_respuesta, u.rol,
			       i.observaciones, i.desconvocado_en, i.motivo_desconvocatoria, i.version
			""";
	private static final String FILTROS = """
			  AND (i.desconvocado_en IS NOT NULL) = :desconvocados
			  AND (CAST(:respuesta AS text) IS NULL OR i.estado = CAST(:respuesta AS text))
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public ConsolidadoAdminService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	private record Cabecera(EstadoCompetencia estado, long version) {
	}

	static final TotalesConvocatoria SIN_CONVOCADOS = new TotalesConvocatoria(0, 0, 0, 0, 0);

	/** Totales de varias competencias en una sentencia; la que no convocó a nadie no figura. */
	static Map<UUID, TotalesConvocatoria> totales(JdbcClient jdbc, UUID escuela, List<UUID> competencias) {
		Map<UUID, TotalesConvocatoria> totales = new HashMap<>();
		jdbc.sql("""
				SELECT competencia_id,
				       count(*) FILTER (WHERE desconvocado_en IS NULL) AS convocados,
				       count(*) FILTER (WHERE desconvocado_en IS NULL AND estado = 'PARTICIPA') AS participa,
				       count(*) FILTER (WHERE desconvocado_en IS NULL AND estado = 'NO_PARTICIPA') AS no_participa,
				       count(*) FILTER (WHERE desconvocado_en IS NULL AND estado = 'SIN_RESPONDER') AS sin_responder,
				       count(*) FILTER (WHERE desconvocado_en IS NOT NULL) AS desconvocados
				 FROM gestion_patin.inscripcion_competencia
				 WHERE escuela_id = :escuela AND competencia_id IN (:competencias)
				 GROUP BY competencia_id
				""").param("escuela", escuela).param("competencias", competencias)
				.query(rs -> {
					totales.put(rs.getObject("competencia_id", UUID.class),
							new TotalesConvocatoria(rs.getLong("convocados"), rs.getLong("participa"),
									rs.getLong("no_participa"), rs.getLong("sin_responder"), rs.getLong("desconvocados")));
				});
		return totales;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ConsolidadoRespuesta consolidado(UsuarioAutenticado admin, UUID competencia, EstadoInscripcion respuesta,
			boolean desconvocados, Pageable pageable) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		Cabecera cabecera = cabecera(escuela, competencia);
		TotalesConvocatoria totales = totales(jdbc, escuela, List.of(competencia)).getOrDefault(competencia, SIN_CONVOCADOS);
		String filtro = respuesta == null ? null : respuesta.name();
		long total = jdbc.sql("SELECT count(*)" + FILAS + FILTROS).param("escuela", escuela)
				.param("competencia", competencia).param("desconvocados", desconvocados).param("respuesta", filtro)
				.query(Long.class).single();
		List<FilaConsolidado> filas = jdbc
				.sql(COLUMNAS + FILAS + FILTROS
						+ " ORDER BY lower(d.apellido), lower(d.nombre), d.id LIMIT :limite OFFSET :desde")
				.param("escuela", escuela).param("competencia", competencia).param("desconvocados", desconvocados)
				.param("respuesta", filtro).param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> fila(rs)).list();
		return new ConsolidadoRespuesta(competencia, cabecera.estado(), Long.toString(cabecera.version()), totales,
				new Pagina<>(conAdvertencias(escuela, competencia, filas), pageable.getPageNumber(), pageable.getPageSize(),
						total));
	}

	@Transactional
	public FilaConsolidado responder(UsuarioAutenticado admin, UUID competencia, UUID convocatoria,
			RespuestaAdminSolicitud pedido, DatosSolicitud datos) {
		exigirEscritura(admin, propiedades);
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		Bloqueada actual = bloquear(jdbc, escuela, competencia);
		if (actual.estado() != EstadoCompetencia.ABIERTA) {
			throw CompetenciaAdminService.conflicto("COMPETENCIA_NO_EDITABLE",
					"Solo se registran respuestas mientras la competencia está ABIERTA.");
		}
		FilaConsolidado vigente = fila(escuela, competencia, convocatoria);
		CompetenciaAdminService.exigirVersion(Long.parseLong(vigente.version()), pedido.versionEsperada());
		if (!vigente.convocado()) {
			throw CompetenciaAdminService.conflicto("CONVOCATORIA_NO_VIGENTE", "El deportista ya no está convocado.");
		}
		// V41 exige una observación propia en cada respuesta de ADMIN.
		if (pedido.observacion().equals(vigente.observacion())) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos inválidos en la solicitud.", List.of(
					new DetalleError("observacion", "La observación no puede repetir la de la respuesta anterior.")));
		}
		jdbc.sql("""
				UPDATE gestion_patin.inscripcion_competencia
				SET estado = :estado, observaciones = :observacion, version = version + 1, actualizado_por = :actor
				WHERE escuela_id = :escuela AND id = :id
				""").param("estado", pedido.respuesta().name()).param("observacion", pedido.observacion())
				.param("actor", admin.id()).param("escuela", escuela).param("id", convocatoria).update();
		CompetenciaAdminService.auditar(auditoria, admin, AccionAuditoria.COMPETENCIA_RESPUESTA_ADMIN, competencia,
				actual.temporada(), actual.tipo(), actual.estado(),
				Map.of("inscripcionId", convocatoria.toString(), "respuesta", pedido.respuesta().name()), datos);
		return conAdvertencias(escuela, competencia, List.of(fila(escuela, competencia, convocatoria))).getFirst();
	}

	/** Eventos de una convocatoria, lo más reciente primero. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Pagina<EntradaHistorialConvocatoria> historial(UsuarioAutenticado admin, UUID competencia, UUID convocatoria,
			Pageable pageable) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		cabecera(escuela, competencia);
		fila(escuela, competencia, convocatoria);
		String desde = """
				 FROM gestion_patin.inscripcion_competencia_historial h
				 JOIN gestion_patin.usuario u ON u.id = h.actor_id AND u.escuela_id = h.escuela_id
				 WHERE h.escuela_id = :escuela AND h.inscripcion_id = :id
				""";
		long total = jdbc.sql("SELECT count(*)" + desde).param("escuela", escuela).param("id", convocatoria)
				.query(Long.class).single();
		List<EntradaHistorialConvocatoria> filas = jdbc.sql("""
				SELECT h.tipo, h.estado_anterior, h.estado_nuevo, h.actor_id, u.rol, h.observacion, h.ocurrido_en
				""" + desde + " ORDER BY h.secuencia DESC LIMIT :limite OFFSET :desde").param("escuela", escuela)
				.param("id", convocatoria).param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> new EntradaHistorialConvocatoria(rs.getString("tipo"),
						estado(rs.getString("estado_anterior")), estado(rs.getString("estado_nuevo")),
						rs.getObject("actor_id", UUID.class), Rol.valueOf(rs.getString("rol")), rs.getString("observacion"),
						instante(rs, "ocurrido_en")))
				.list();
		return new Pagina<>(filas, pageable.getPageNumber(), pageable.getPageSize(), total);
	}

	private Cabecera cabecera(UUID escuela, UUID competencia) {
		return jdbc.sql("SELECT estado, version FROM gestion_patin.competencia WHERE escuela_id = :escuela AND id = :id")
				.param("escuela", escuela).param("id", competencia)
				.query((rs, n) -> new Cabecera(EstadoCompetencia.valueOf(rs.getString("estado")), rs.getLong("version")))
				.optional().orElseThrow(CompetenciaAdminService::noEncontrada);
	}

	/** Una convocatoria de la competencia, vigente o no, todavía sin advertencias. */
	private FilaConsolidado fila(UUID escuela, UUID competencia, UUID convocatoria) {
		return jdbc.sql(COLUMNAS + FILAS + " AND i.id = :id").param("escuela", escuela).param("competencia", competencia)
				.param("id", convocatoria).query((rs, n) -> fila(rs)).optional()
				.orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "CONVOCATORIA_NO_ENCONTRADA",
						"La convocatoria no existe."));
	}

	private List<FilaConsolidado> conAdvertencias(UUID escuela, UUID competencia, List<FilaConsolidado> filas) {
		var avisos = AdvertenciasCompetencia.de(jdbc, escuela, competencia,
				filas.stream().map(FilaConsolidado::deportistaId).toList());
		return filas.stream()
				.map(f -> new FilaConsolidado(f.id(), f.deportistaId(), f.nombre(), f.apellido(), f.respuesta(),
						f.convocado(), f.convocadoEn(), f.fechaRespuesta(), f.respondidoPor(), f.observacion(),
						f.desconvocadoEn(), f.motivoDesconvocatoria(), f.version(), avisos.get(f.deportistaId())))
				.toList();
	}

	private static FilaConsolidado fila(ResultSet rs) throws SQLException {
		String rol = rs.getString("rol");
		Instant desconvocado = instante(rs, "desconvocado_en");
		return new FilaConsolidado(rs.getObject("id", UUID.class), rs.getObject("deportista_id", UUID.class),
				rs.getString("nombre"), rs.getString("apellido"), estado(rs.getString("estado")), desconvocado == null,
				instante(rs, "convocado_en"), instante(rs, "fecha_respuesta"), rol == null ? null : Rol.valueOf(rol),
				rs.getString("observaciones"), desconvocado, rs.getString("motivo_desconvocatoria"),
				Long.toString(rs.getLong("version")), List.of());
	}

	private static EstadoInscripcion estado(String valor) {
		return valor == null ? null : EstadoInscripcion.valueOf(valor);
	}

	private static Instant instante(ResultSet rs, String columna) throws SQLException {
		OffsetDateTime valor = rs.getObject(columna, OffsetDateTime.class);
		return valor == null ? null : valor.toInstant();
	}
}
