package com.banfieldpatin.backend.empadronamiento;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.empadronamiento.presentacion.EnviosAbiertos;
import com.banfieldpatin.backend.empadronamiento.presentacion.TramiteFederativo;
import com.banfieldpatin.backend.empadronamiento.dto.EmpadronamientoDetalle;
import com.banfieldpatin.backend.empadronamiento.dto.EntradaHistorialEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.dto.TransicionEmpadronamiento;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.DeportistaTemporadaAdminService;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Trámite de empadronamiento federativo por deportista y temporada (U22-1, diseño {@code docs/U22-EMPADRONAMIENTO.md} §3.1).
 *
 * <ul>
 * <li><b>Solo ADMIN</b> abre y transiciona (O5-A); la escuela sale de la sesión y un deportista o temporada de otra escuela
 * es el mismo 404 que uno inexistente.</li>
 * <li><b>Bandera:</b> con {@code banfield.empadronamiento.habilitado=false} las escrituras responden 503 antes de tocar la
 * base; las lecturas no dependen de ella.</li>
 * <li><b>Apertura:</b> deportista activo con fila en el padrón interno ({@code deportista_temporada}) de esa temporada y
 * licencia Federativa o Nacional vigente (409 {@code LICENCIA_COMPETITIVA_REQUERIDA}, U22-3); un solo trámite por deportista y
 * temporada (409 {@code EMPADRONAMIENTO_YA_ABIERTO}).</li>
 * <li><b>Transiciones:</b> CAS por {@code versionEsperada} (409 {@code EDICION_DESACTUALIZADA}) sobre la fila bloqueada
 * {@code FOR NO KEY UPDATE} con {@code lock_timeout}; una acción que no corresponde al estado actual es 409
 * {@code TRANSICION_NO_PERMITIDA}; marcar listo y presentar consultan {@link RequisitosEmpadronamiento} en la misma
 * transacción (409 {@code REQUISITOS_INCOMPLETOS}). {@code EMPADRONADO} no admite ninguna acción.</li>
 * <li><b>Historial:</b> lo escribe V31 en la misma transacción (trigger), con el actor, el estado anterior y nuevo y la
 * observación; no se puede modificar ni borrar.</li>
 * <li><b>Auditoría:</b> {@code EMPADRONAMIENTO_ABIERTO} / {@code EMPADRONAMIENTO_TRANSICIONADO} con ids, acción y
 * estados; nunca la observación ni datos personales.</li>
 * </ul>
 */
@Service
@EnableConfigurationProperties(EmpadronamientoPropiedades.class)
public class EmpadronamientoAdminService {

	private static final String RECURSO = "EMPADRONAMIENTO";

	private static final String DETALLE = """
			SELECT id, deportista_id, temporada_id, estado, version, observaciones, fecha_presentacion, fecha_confirmacion,
			       creado_en, actualizado_en
			FROM gestion_patin.empadronamiento
			WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final RequisitosEmpadronamiento requisitos;
	private final EmpadronamientoPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public EmpadronamientoAdminService(JdbcClient jdbc, AuditoriaService auditoria, RequisitosEmpadronamiento requisitos,
			EmpadronamientoPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.requisitos = requisitos;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	public static ExcepcionNegocio deshabilitado() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "EMPADRONAMIENTO_DESHABILITADO",
				"El empadronamiento federativo no está habilitado.");
	}

	public static ExcepcionNegocio noEncontrado() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "EMPADRONAMIENTO_NO_ENCONTRADO",
				"El deportista no tiene un trámite de empadronamiento en esta temporada.");
	}

	static ExcepcionNegocio yaAbierto() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "EMPADRONAMIENTO_YA_ABIERTO",
				"El deportista ya tiene un trámite de empadronamiento en esta temporada.");
	}

	static ExcepcionNegocio licenciaCompetitivaRequerida() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "LICENCIA_COMPETITIVA_REQUERIDA",
				"El deportista no tiene una licencia Federativa o Nacional vigente en esta temporada.");
	}

	static ExcepcionNegocio deportistaInactivo() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "DEPORTISTA_INACTIVO", "El deportista está inactivo.");
	}

	static ExcepcionNegocio transicionNoPermitida() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSICION_NO_PERMITIDA",
				"Esta acción no corresponde al estado actual del trámite.");
	}

	/** {@code detalles} nombra cada requisito incumplido (campo = código del requisito), sin datos personales. */
	static ExcepcionNegocio requisitosIncompletos(java.util.List<String> incumplidos) {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "REQUISITOS_INCOMPLETOS",
				"El checklist de empadronamiento no está completo.",
				incumplidos.stream().map(c -> new com.banfieldpatin.backend.compartido.error.DetalleError(c,
						"Requisito incumplido.")).toList());
	}

	private static ExcepcionNegocio validacion(String mensaje) {
		return new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", mensaje);
	}

	@Transactional(readOnly = true)
	public EmpadronamientoDetalle consultar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId) {
		exigirAdmin(admin);
		exigirDeportistaYTemporada(admin.escuelaId(), deportistaId, temporadaId, false);
		return detalle(admin.escuelaId(), deportistaId, temporadaId);
	}

	@Transactional
	public EmpadronamientoDetalle abrir(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw deshabilitado();
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		if (!exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, true)) {
			throw deportistaInactivo();
		}
		boolean enPadron = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.deportista_temporada
				               WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada)
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(Boolean.class).single();
		if (!enPadron) {
			throw DeportistaTemporadaAdminService.filaNoEncontrada();
		}
		// Solo compite (y entra al circuito) quien tiene licencia Federativa o Nacional vigente; no se exige pago ni aprobación
		// de la licencia, que pide el checklist para presentar (U22-2). V32 repite la condición en la base.
		boolean conLicencia = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.licencia
				               WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				                 AND situacion = 'VIGENTE' AND tipo IN ('FEDERATIVA', 'NACIONAL'))
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(Boolean.class).single();
		if (!conLicencia) {
			throw licenciaCompetitivaRequerida();
		}
		List<UUID> creado = jdbc.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:escuela, :deportista, :temporada, :actor)
				ON CONFLICT (deportista_id, temporada_id) DO NOTHING
				RETURNING id
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.param("actor", admin.id()).query(UUID.class).list();
		if (creado.isEmpty()) {
			throw yaAbierto();
		}
		auditar(admin, AccionAuditoria.EMPADRONAMIENTO_ABIERTO, creado.get(0), deportistaId, temporadaId, null, null,
				EstadoEmpadronamiento.PENDIENTE, datos);
		return detalle(escuela, deportistaId, temporadaId);
	}

	@Transactional
	public EmpadronamientoDetalle transicionar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TransicionEmpadronamiento pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw deshabilitado();
		}
		AccionEmpadronamiento accion = pedido.accion();
		String observacion = normalizarObservacion(pedido.observacion());
		if (accion.exigeObservacion() && observacion == null) {
			throw validacion("La observación es obligatoria para registrar una observación federativa.");
		}
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, false);
		record Actual(UUID id, EstadoEmpadronamiento estado, long version) {
		}
		Actual actual = jdbc.sql("""
				SELECT id, estado, version FROM gestion_patin.empadronamiento
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query((rs, n) -> new Actual(rs.getObject("id", UUID.class),
						EstadoEmpadronamiento.valueOf(rs.getString("estado")), rs.getLong("version")))
				.optional().orElseThrow(EmpadronamientoAdminService::noEncontrado);
		if (actual.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		EnviosAbiertos.exigirNinguno(jdbc, escuela, deportistaId, temporadaId, TramiteFederativo.EMPADRONAMIENTO);
		if (!accion.aplicaA(actual.estado())) {
			throw transicionNoPermitida();
		}
		// Revalidación con datos actuales, dentro de la transacción y con el trámite bloqueado (U22-2).
		if (accion.exigeRequisitos()) {
			fijarRequisitos(escuela, deportistaId, temporadaId);
			var incumplidos = requisitos.incumplidos(escuela, deportistaId, temporadaId);
			if (!incumplidos.isEmpty()) {
				throw requisitosIncompletos(incumplidos);
			}
		}
		jdbc.sql("""
				UPDATE gestion_patin.empadronamiento
				SET estado = :estado, observaciones = :observacion, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("estado", accion.destino().name()).param("observacion", observacion).param("actor", admin.id())
				.param("id", actual.id()).update();
		auditar(admin, AccionAuditoria.EMPADRONAMIENTO_TRANSICIONADO, actual.id(), deportistaId, temporadaId, accion,
				actual.estado(), accion.destino(), datos);
		return detalle(escuela, deportistaId, temporadaId);
	}

	/**
	 * Bloquea {@code FOR SHARE} lo que el checklist va a leer (deportista, sus documentos, sus licencias de la temporada y sus
	 * responsables), para que una baja, una observación o una anulación concurrentes no queden sin ver. Si otra operación ya
	 * los está cambiando, se espera hasta el plazo de bloqueo y se responde 409.
	 */
	private void fijarRequisitos(UUID escuela, UUID deportistaId, UUID temporadaId) {
		for (String consulta : List.of(
				"SELECT id FROM gestion_patin.deportista WHERE escuela_id = :e AND id = :d FOR SHARE",
				"SELECT id FROM gestion_patin.documento WHERE escuela_id = :e AND deportista_id = :d AND vigente ORDER BY id FOR SHARE",
				"SELECT id FROM gestion_patin.licencia WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t ORDER BY id FOR SHARE",
				"""
						SELECT t.id FROM gestion_patin.tutor_deportista td
						JOIN gestion_patin.tutor t ON t.id = td.tutor_id AND t.escuela_id = td.escuela_id
						WHERE td.escuela_id = :e AND td.deportista_id = :d AND td.cerrado_en IS NULL ORDER BY t.id FOR SHARE OF t
						""")) {
			var sql = jdbc.sql(consulta).param("e", escuela).param("d", deportistaId);
			(consulta.contains(":t") ? sql.param("t", temporadaId) : sql).query(UUID.class).list();
		}
	}

	/**
	 * 404 si el deportista o la temporada no son de la escuela. Con {@code bloquear}, toma el deportista {@code FOR SHARE}
	 * para que una baja concurrente espere a la apertura. Devuelve si el deportista está activo.
	 */
	private boolean exigirDeportistaYTemporada(UUID escuela, UUID deportistaId, UUID temporadaId, boolean bloquear) {
		Boolean activo = jdbc.sql("SELECT activo FROM gestion_patin.deportista WHERE id = :id AND escuela_id = :escuela"
				+ (bloquear ? " FOR SHARE" : "")).param("id", deportistaId).param("escuela", escuela).query(Boolean.class)
				.optional().orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
		boolean temporada = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela)
				""").param("id", temporadaId).param("escuela", escuela).query(Boolean.class).single();
		if (!temporada) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
		return activo;
	}

	private EmpadronamientoDetalle detalle(UUID escuela, UUID deportistaId, UUID temporadaId) {
		record Fila(UUID id, String estado, long version, String observacion, Instant presentacion, Instant confirmacion,
				Instant creado, Instant actualizado) {
		}
		Fila fila = jdbc.sql(DETALLE).param("escuela", escuela).param("deportista", deportistaId)
				.param("temporada", temporadaId)
				.query((rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getString("estado"), rs.getLong("version"),
						rs.getString("observaciones"), instante(rs.getObject("fecha_presentacion", OffsetDateTime.class)),
						instante(rs.getObject("fecha_confirmacion", OffsetDateTime.class)),
						instante(rs.getObject("creado_en", OffsetDateTime.class)),
						instante(rs.getObject("actualizado_en", OffsetDateTime.class))))
				.optional().orElseThrow(EmpadronamientoAdminService::noEncontrado);
		List<EntradaHistorialEmpadronamiento> historial = jdbc.sql("""
				SELECT estado_anterior, estado_nuevo, actor_id, ocurrido_en, observacion
				FROM gestion_patin.empadronamiento_historial
				WHERE escuela_id = :escuela AND empadronamiento_id = :id
				ORDER BY secuencia
				""").param("escuela", escuela).param("id", fila.id())
				.query((rs, n) -> new EntradaHistorialEmpadronamiento(rs.getString("estado_anterior"),
						rs.getString("estado_nuevo"), rs.getObject("actor_id", UUID.class),
						instante(rs.getObject("ocurrido_en", OffsetDateTime.class)), rs.getString("observacion")))
				.list();
		return new EmpadronamientoDetalle(fila.id(), deportistaId, temporadaId, fila.estado(), Long.toString(fila.version()),
				fila.observacion(), fila.presentacion(), fila.confirmacion(), fila.creado(), fila.actualizado(), historial);
	}

	/** Recorta; en blanco es «sin observación»; rechaza caracteres de control (salvo saltos de línea y tabulaciones). */
	public static String normalizarObservacion(String observacion) {
		if (observacion == null || observacion.isBlank()) {
			return null;
		}
		String recortada = observacion.strip();
		if (recortada.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
			throw validacion("La observación contiene caracteres no permitidos.");
		}
		return recortada;
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria tipo, UUID tramite, UUID deportistaId, UUID temporadaId,
			AccionEmpadronamiento accion, EstadoEmpadronamiento anterior, EstadoEmpadronamiento nuevo, DatosSolicitud datos) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		if (accion != null) {
			detalle.put("accion", accion.name());
			detalle.put("estadoAnterior", anterior.name());
		}
		detalle.put("estadoNuevo", nuevo.name());
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), tipo, RECURSO, tramite, detalle, datos));
	}

	private static Instant instante(OffsetDateTime fecha) {
		return fecha == null ? null : fecha.toInstant();
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
	}
}
