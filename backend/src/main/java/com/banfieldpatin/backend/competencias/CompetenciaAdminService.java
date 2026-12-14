package com.banfieldpatin.backend.competencias;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaRespuesta;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.familias.portal.EdadDeportista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Competencias para ADMIN (F6-1, diseño {@code docs/F6-COMPETENCIAS.md}).
 *
 * <ul>
 * <li><b>Solo ADMIN</b>; la escuela y el actor salen de la sesión y una competencia o temporada de otra escuela es el mismo
 * 404 que una inexistente.</li>
 * <li><b>Bandera:</b> con {@code banfield.competencias.habilitado=false} las escrituras responden 503 antes de tocar la
 * base; las lecturas no dependen de ella.</li>
 * <li><b>Límite de confirmación:</b> su fecha en la zona de la escuela no puede ser posterior a la de la competencia.</li>
 * <li><b>Edición:</b> solo en {@code BORRADOR}, con CAS por {@code versionEsperada} sobre la fila bloqueada
 * {@code FOR NO KEY UPDATE} con {@code lock_timeout}.</li>
 * <li><b>Historial:</b> lo escribe V41 en la misma transacción. <b>Auditoría:</b> ids, tipo y estado, sin textos.</li>
 * </ul>
 */
@Service
@EnableConfigurationProperties(CompetenciasPropiedades.class)
public class CompetenciaAdminService {

	private static final String RECURSO = "COMPETENCIA";
	private static final LocalDate FECHA_MINIMA = LocalDate.of(2020, 1, 1);
	private static final LocalDate FECHA_MAXIMA = LocalDate.of(2100, 12, 31);

	private static final String COLUMNAS = """
			SELECT c.id, c.temporada_id, t.anio, c.nombre, c.tipo, c.lugar, c.fecha, c.fecha_limite_confirmacion,
			       c.descripcion, c.estado, c.version
			""";
	private static final String DESDE = """
			 FROM gestion_patin.competencia c
			 JOIN gestion_patin.temporada t ON t.id = c.temporada_id AND t.escuela_id = c.escuela_id
			 WHERE c.escuela_id = :escuela
			""";
	private static final String FILTROS = """
			  AND (CAST(:temporada AS uuid) IS NULL OR c.temporada_id = CAST(:temporada AS uuid))
			  AND (CAST(:estado AS text) IS NULL OR c.estado = CAST(:estado AS text))
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public CompetenciaAdminService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	public static ExcepcionNegocio deshabilitadas() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "COMPETENCIAS_DESHABILITADAS",
				"Las competencias no están habilitadas.");
	}

	public static ExcepcionNegocio noEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "COMPETENCIA_NO_ENCONTRADA", "La competencia no existe.");
	}

	static ExcepcionNegocio noEditable() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "COMPETENCIA_NO_EDITABLE",
				"La competencia no se puede editar en su estado actual.");
	}

	static ExcepcionNegocio conConvocados() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "COMPETENCIA_CON_CONVOCADOS",
				"No se puede cambiar la temporada de una competencia con convocados.");
	}

	@Transactional(readOnly = true)
	public Pagina<CompetenciaRespuesta> listar(UsuarioAutenticado admin, UUID temporadaId, EstadoCompetencia estado,
			Pageable pageable) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		if (temporadaId != null) {
			exigirTemporada(escuela, temporadaId);
		}
		String filtroEstado = estado == null ? null : estado.name();
		long total = jdbc.sql("SELECT count(*) " + DESDE + FILTROS).param("escuela", escuela).param("temporada", temporadaId)
				.param("estado", filtroEstado).query(Long.class).single();
		List<CompetenciaRespuesta> filas = jdbc
				.sql(COLUMNAS + DESDE + FILTROS + " ORDER BY c.fecha DESC, lower(c.nombre), c.id LIMIT :limite OFFSET :desde")
				.param("escuela", escuela).param("temporada", temporadaId).param("estado", filtroEstado)
				.param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> fila(rs)).list();
		return new Pagina<>(filas, pageable.getPageNumber(), pageable.getPageSize(), total);
	}

	@Transactional(readOnly = true)
	public CompetenciaRespuesta obtener(UsuarioAutenticado admin, UUID id) {
		exigirAdmin(admin);
		return detalle(admin.escuelaId(), id);
	}

	@Transactional
	public CompetenciaRespuesta crear(UsuarioAutenticado admin, CompetenciaSolicitud pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		validarFechas(pedido.fecha(), pedido.fechaLimiteConfirmacion());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirTemporada(escuela, pedido.temporadaId());
		UUID id = jdbc.sql("""
				INSERT INTO gestion_patin.competencia (escuela_id, temporada_id, nombre, tipo, lugar, fecha,
				    fecha_limite_confirmacion, descripcion, creado_por, actualizado_por)
				VALUES (:escuela, :temporada, :nombre, :tipo, :lugar, :fecha, :limite, :descripcion, :actor, :actor)
				RETURNING id
				""").param("escuela", escuela).param("temporada", pedido.temporadaId()).param("nombre", pedido.nombre())
				.param("tipo", pedido.tipo().name()).param("lugar", pedido.lugar()).param("fecha", pedido.fecha())
				.param("limite", paraBase(pedido.fechaLimiteConfirmacion())).param("descripcion", pedido.descripcion())
				.param("actor", admin.id()).query(UUID.class).single();
		auditar(admin, AccionAuditoria.COMPETENCIA_CREADA, id, pedido.temporadaId(), pedido.tipo(), datos);
		return detalle(escuela, id);
	}

	@Transactional
	public CompetenciaRespuesta actualizar(UsuarioAutenticado admin, UUID id, CompetenciaActualizacion pedido,
			DatosSolicitud datos) {
		exigirEscritura(admin);
		validarFechas(pedido.fecha(), pedido.fechaLimiteConfirmacion());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		record Actual(UUID temporada, EstadoCompetencia estado, long version) {
		}
		Actual actual = jdbc.sql("""
				SELECT temporada_id, estado, version FROM gestion_patin.competencia
				WHERE escuela_id = :escuela AND id = :id
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("id", id)
				.query((rs, n) -> new Actual(rs.getObject("temporada_id", UUID.class),
						EstadoCompetencia.valueOf(rs.getString("estado")), rs.getLong("version")))
				.optional().orElseThrow(CompetenciaAdminService::noEncontrada);
		if (actual.version() != pedido.versionEsperada()) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (actual.estado() != EstadoCompetencia.BORRADOR) {
			throw noEditable();
		}
		exigirTemporada(escuela, pedido.temporadaId());
		if (!actual.temporada().equals(pedido.temporadaId()) && jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.inscripcion_competencia
				               WHERE escuela_id = :escuela AND competencia_id = :id AND desconvocado_en IS NULL)
				""").param("escuela", escuela).param("id", id).query(Boolean.class).single()) {
			throw conConvocados();
		}
		jdbc.sql("""
				UPDATE gestion_patin.competencia
				SET temporada_id = :temporada, nombre = :nombre, tipo = :tipo, lugar = :lugar, fecha = :fecha,
				    fecha_limite_confirmacion = :limite, descripcion = :descripcion, version = version + 1,
				    actualizado_por = :actor
				WHERE escuela_id = :escuela AND id = :id
				""").param("temporada", pedido.temporadaId()).param("nombre", pedido.nombre())
				.param("tipo", pedido.tipo().name()).param("lugar", pedido.lugar()).param("fecha", pedido.fecha())
				.param("limite", paraBase(pedido.fechaLimiteConfirmacion())).param("descripcion", pedido.descripcion())
				.param("actor", admin.id()).param("escuela", escuela).param("id", id).update();
		auditar(admin, AccionAuditoria.COMPETENCIA_ACTUALIZADA, id, pedido.temporadaId(), pedido.tipo(), datos);
		return detalle(escuela, id);
	}

	private void exigirEscritura(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw deshabilitadas();
		}
	}

	private static void validarFechas(LocalDate fecha, Instant limite) {
		if (fecha.isBefore(FECHA_MINIMA) || fecha.isAfter(FECHA_MAXIMA)) {
			throw invalido("fecha", "La fecha está fuera del rango admitido.");
		}
		if (limite.isBefore(FECHA_MINIMA.atStartOfDay(EdadDeportista.ZONA_ESCUELA).toInstant())) {
			throw invalido("fechaLimiteConfirmacion", "La fecha límite está fuera del rango admitido.");
		}
		// La fecha se acotó arriba, así que el fin de su día se puede calcular sin desbordes.
		if (!limite.isBefore(fecha.plusDays(1).atStartOfDay(EdadDeportista.ZONA_ESCUELA).toInstant())) {
			throw invalido("fechaLimiteConfirmacion", "La fecha límite no puede ser posterior a la fecha de la competencia.");
		}
	}

	private static ExcepcionNegocio invalido(String campo, String mensaje) {
		return new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos inválidos en la solicitud.",
				List.of(new DetalleError(campo, mensaje)));
	}

	private void exigirTemporada(UUID escuela, UUID temporadaId) {
		boolean existe = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela)
				""").param("id", temporadaId).param("escuela", escuela).query(Boolean.class).single();
		if (!existe) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
	}

	private CompetenciaRespuesta detalle(UUID escuela, UUID id) {
		return jdbc.sql(COLUMNAS + DESDE + " AND c.id = :id").param("escuela", escuela).param("id", id)
				.query((rs, n) -> fila(rs)).optional().orElseThrow(CompetenciaAdminService::noEncontrada);
	}

	private static CompetenciaRespuesta fila(ResultSet rs) throws SQLException {
		return new CompetenciaRespuesta(rs.getObject("id", UUID.class), rs.getObject("temporada_id", UUID.class),
				rs.getInt("anio"), rs.getString("nombre"), TipoCompetencia.valueOf(rs.getString("tipo")), rs.getString("lugar"),
				rs.getObject("fecha", LocalDate.class),
				rs.getObject("fecha_limite_confirmacion", OffsetDateTime.class).toInstant(), rs.getString("descripcion"),
				EstadoCompetencia.valueOf(rs.getString("estado")), Long.toString(rs.getLong("version")));
	}

	/** PostgreSQL guarda microsegundos: se trunca para no redondear el límite hacia el día siguiente. */
	private static OffsetDateTime paraBase(Instant instante) {
		return instante.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria accion, UUID competencia, UUID temporadaId,
			TipoCompetencia tipo, DatosSolicitud datos) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("temporadaId", temporadaId.toString());
		detalle.put("tipo", tipo.name());
		detalle.put("estado", EstadoCompetencia.BORRADOR.name());
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, RECURSO, competencia, detalle, datos));
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
	}
}
