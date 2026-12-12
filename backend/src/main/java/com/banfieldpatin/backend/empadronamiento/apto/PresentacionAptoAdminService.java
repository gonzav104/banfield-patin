package com.banfieldpatin.backend.empadronamiento.apto;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.empadronamiento.presentacion.EnviosAbiertos;
import com.banfieldpatin.backend.empadronamiento.presentacion.TramiteFederativo;
import com.banfieldpatin.backend.empadronamiento.apto.dto.EntradaHistorialPresentacionApto;
import com.banfieldpatin.backend.empadronamiento.apto.dto.PresentacionAptoDetalle;
import com.banfieldpatin.backend.empadronamiento.apto.dto.TransicionPresentacionApto;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Preparación y presentación federativa del apto físico (U22-4, diseño {@code docs/U22-EMPADRONAMIENTO.md} §3.3), sobre
 * {@code apto_fisico} (V1, V38). La aprobación médica sigue siendo el estado del documento {@code APTO_FISICO} (U21); esta
 * entidad registra solo la presentación ante la federación.
 *
 * <ul>
 * <li><b>Solo ADMIN</b>; la escuela sale de la sesión. Escrituras con la bandera {@code banfield.empadronamiento.habilitado}
 * (503 apagada, antes de tocar la base); la lectura no depende de ella.</li>
 * <li><b>Condiciones</b> al abrir, marcar listo y presentar: deportista activo (409 {@code DEPORTISTA_INACTIVO}), trámite
 * {@code EMPADRONADO} en la temporada (409 {@code EMPADRONAMIENTO_NO_CONFIRMADO}) y apto vigente, aprobado y no vencido de la
 * temporada (409 {@code APTO_NO_VIGENTE_APROBADO}, con su estado derivado en {@code detalles}).</li>
 * <li><b>Concurrencia:</b> fila bloqueada {@code FOR NO KEY UPDATE} con CAS por versión, luego el deportista y el documento
 * {@code FOR SHARE}, así nadie lo cambia entre la validación y la escritura. Presentar exige el mismo documento preparado (409
 * {@code APTO_DISTINTO_DEL_PREPARADO}).</li>
 * <li><b>Historial</b> e inmutabilidad: V38 (trigger), en la misma transacción. <b>Auditoría</b> sin observación ni datos del
 * médico.</li>
 * </ul>
 */
@Service
public class PresentacionAptoAdminService {

	private static final String RECURSO = "APTO_FISICO";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final EmpadronamientoPropiedades propiedades;
	private final Clock reloj;
	private final LockTimeoutTransaccion lockTimeout;

	public PresentacionAptoAdminService(JdbcClient jdbc, AuditoriaService auditoria, EmpadronamientoPropiedades propiedades,
			Clock reloj) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.reloj = reloj;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	public static ExcepcionNegocio noEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "PRESENTACION_APTO_NO_ENCONTRADA",
				"El deportista no tiene una presentación de apto físico en esta temporada.");
	}

	static ExcepcionNegocio yaAbierta() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PRESENTACION_APTO_YA_ABIERTA",
				"El deportista ya tiene una presentación de apto físico en esta temporada.");
	}

	static ExcepcionNegocio empadronamientoNoConfirmado() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "EMPADRONAMIENTO_NO_CONFIRMADO",
				"El apto físico se presenta después de la confirmación federativa del empadronamiento.");
	}

	static ExcepcionNegocio aptoNoVigenteAprobado(EstadoApto estado) {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "APTO_NO_VIGENTE_APROBADO",
				"El apto físico de la temporada no está vigente y aprobado.", List.of(new DetalleError("APTO_FISICO", estado.name())));
	}

	static ExcepcionNegocio distintoDelPreparado() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "APTO_DISTINTO_DEL_PREPARADO",
				"El apto vigente ya no es el preparado; volvé a pendiente y preparalo de nuevo.");
	}

	static ExcepcionNegocio deportistaInactivo() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "DEPORTISTA_INACTIVO", "El deportista está inactivo.");
	}

	static ExcepcionNegocio transicionNoPermitida() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSICION_NO_PERMITIDA",
				"Esta acción no corresponde al estado actual de la presentación.");
	}

	@Transactional(readOnly = true)
	public PresentacionAptoDetalle consultar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId) {
		exigirAdmin(admin);
		deportistaActivo(admin.escuelaId(), deportistaId, false);
		exigirTemporada(admin.escuelaId(), temporadaId);
		return detalle(admin.escuelaId(), deportistaId, temporadaId);
	}

	@Transactional
	public PresentacionAptoDetalle abrir(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		deportistaActivo(escuela, deportistaId, false);
		int anio = exigirTemporada(escuela, temporadaId);
		exigirCondiciones(escuela, deportistaId, temporadaId, anio);
		List<UUID> creada = jdbc.sql("""
				INSERT INTO gestion_patin.apto_fisico (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:escuela, :deportista, :temporada, :actor)
				ON CONFLICT (deportista_id, temporada_id) DO NOTHING
				RETURNING id
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.param("actor", admin.id()).query(UUID.class).list();
		if (creada.isEmpty()) {
			throw yaAbierta();
		}
		auditar(admin, AccionAuditoria.APTO_PRESENTACION_ABIERTA, creada.get(0), deportistaId, temporadaId, null, null,
				EstadoPresentacionApto.PENDIENTE, null, datos);
		return detalle(escuela, deportistaId, temporadaId);
	}

	@Transactional
	public PresentacionAptoDetalle transicionar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TransicionPresentacionApto pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		AccionPresentacionApto accion = pedido.accion();
		String observacion = EmpadronamientoAdminService.normalizarObservacion(pedido.observacion());
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		deportistaActivo(escuela, deportistaId, false);
		int anio = exigirTemporada(escuela, temporadaId);
		record Actual(UUID id, EstadoPresentacionApto estado, long version, UUID documento, Long documentoVersion) {
		}
		Actual actual = jdbc.sql("""
				SELECT id, estado, version, documento_id, documento_version FROM gestion_patin.apto_fisico
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query((rs, n) -> new Actual(rs.getObject("id", UUID.class),
						EstadoPresentacionApto.valueOf(rs.getString("estado")), rs.getLong("version"),
						rs.getObject("documento_id", UUID.class), rs.getObject("documento_version", Long.class)))
				.optional().orElseThrow(PresentacionAptoAdminService::noEncontrada);
		if (actual.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		EnviosAbiertos.exigirNinguno(jdbc, escuela, deportistaId, temporadaId, TramiteFederativo.APTO);
		if (!accion.aplicaA(actual.estado())) {
			throw transicionNoPermitida();
		}
		UUID documento = null;
		if (accion.exigeCondiciones()) {
			AptoVigente apto = exigirCondiciones(escuela, deportistaId, temporadaId, anio);
			// Lo preparado es lo presentado: otro documento, o el mismo corregido después de prepararlo, no se presenta.
			if (accion == AccionPresentacionApto.REGISTRAR_PRESENTACION && (!apto.id().equals(actual.documento())
					|| !Long.valueOf(apto.version()).equals(actual.documentoVersion()))) {
				throw distintoDelPreparado();
			}
			documento = apto.id();
		}
		jdbc.sql("""
				UPDATE gestion_patin.apto_fisico
				SET estado = :estado, documento_id = :documento, observaciones = :observacion, version = version + 1,
				    actualizado_por = :actor
				WHERE id = :id
				""").param("estado", accion.destino().name()).param("documento", documento).param("observacion", observacion)
				.param("actor", admin.id()).param("id", actual.id()).update();
		auditar(admin, AccionAuditoria.APTO_PRESENTACION_TRANSICIONADA, actual.id(), deportistaId, temporadaId, accion,
				actual.estado(), accion.destino(), documento, datos);
		return detalle(escuela, deportistaId, temporadaId);
	}

	/**
	 * Deportista activo (bloqueado {@code FOR SHARE}), trámite {@code EMPADRONADO} y apto vigente de la temporada bloqueado
	 * {@code FOR SHARE} con estado derivado {@code CUMPLIDO}. Devuelve ese documento y su versión.
	 */
	private AptoVigente exigirCondiciones(UUID escuela, UUID deportistaId, UUID temporadaId, int anio) {
		if (!deportistaActivo(escuela, deportistaId, true)) {
			throw deportistaInactivo();
		}
		boolean empadronado = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.empadronamiento
				               WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				                 AND estado = 'EMPADRONADO')
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(Boolean.class).single();
		if (!empadronado) {
			throw empadronamientoNoConfirmado();
		}
		record Apto(UUID id, EstadoDocumento estado, long version) {
		}
		Apto apto = jdbc.sql("""
				SELECT id, estado, version FROM gestion_patin.documento
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				  AND tipo = 'APTO_FISICO' AND vigente
				FOR SHARE
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query((rs, n) -> new Apto(rs.getObject("id", UUID.class), EstadoDocumento.valueOf(rs.getString("estado")),
						rs.getLong("version")))
				.optional().orElse(null);
		EstadoApto estado = CalculadoraEstadoApto.calcular(apto == null ? null : apto.estado(),
				ReglaVigenciaApto.paraTemporada(anio), LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA)));
		if (estado != EstadoApto.CUMPLIDO) {
			throw aptoNoVigenteAprobado(estado);
		}
		return new AptoVigente(apto.id(), apto.version());
	}

	private record AptoVigente(UUID id, long version) {
	}

	/** 404 si el deportista no es de la escuela; devuelve si está activo. */
	private boolean deportistaActivo(UUID escuela, UUID deportistaId, boolean bloquear) {
		return jdbc.sql("SELECT activo FROM gestion_patin.deportista WHERE id = :id AND escuela_id = :escuela"
				+ (bloquear ? " FOR SHARE" : "")).param("id", deportistaId).param("escuela", escuela).query(Boolean.class)
				.optional().orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
	}

	/** 404 si la temporada no es de la escuela; devuelve su año. */
	private int exigirTemporada(UUID escuela, UUID temporadaId) {
		return jdbc.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela")
				.param("id", temporadaId).param("escuela", escuela).query(Integer.class).optional()
				.orElseThrow(TemporadaAdminService::temporadaNoEncontrada);
	}

	private PresentacionAptoDetalle detalle(UUID escuela, UUID deportistaId, UUID temporadaId) {
		record Fila(UUID id, String estado, long version, UUID documento, LocalDate emision, String medico, String matricula,
				String observacion, Instant presentacion, UUID presentadoPor, Instant creado, Instant actualizado) {
		}
		Fila fila = jdbc.sql("""
				SELECT id, estado, version, documento_id, fecha_emision, medico_nombre, medico_matricula, observaciones,
				       fecha_presentacion, presentado_por, creado_en, actualizado_en
				FROM gestion_patin.apto_fisico
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query((rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getString("estado"), rs.getLong("version"),
						rs.getObject("documento_id", UUID.class), rs.getObject("fecha_emision", LocalDate.class),
						rs.getString("medico_nombre"), rs.getString("medico_matricula"), rs.getString("observaciones"),
						instante(rs.getObject("fecha_presentacion", OffsetDateTime.class)),
						rs.getObject("presentado_por", UUID.class), instante(rs.getObject("creado_en", OffsetDateTime.class)),
						instante(rs.getObject("actualizado_en", OffsetDateTime.class))))
				.optional().orElseThrow(PresentacionAptoAdminService::noEncontrada);
		List<EntradaHistorialPresentacionApto> historial = jdbc.sql("""
				SELECT estado_anterior, estado_nuevo, documento_id, actor_id, ocurrido_en, observacion
				FROM gestion_patin.apto_fisico_historial
				WHERE escuela_id = :escuela AND apto_fisico_id = :id
				ORDER BY secuencia
				""").param("escuela", escuela).param("id", fila.id())
				.query((rs, n) -> new EntradaHistorialPresentacionApto(rs.getString("estado_anterior"),
						rs.getString("estado_nuevo"), rs.getObject("documento_id", UUID.class),
						rs.getObject("actor_id", UUID.class), instante(rs.getObject("ocurrido_en", OffsetDateTime.class)),
						rs.getString("observacion")))
				.list();
		return new PresentacionAptoDetalle(fila.id(), deportistaId, temporadaId, fila.estado(), Long.toString(fila.version()),
				fila.documento(), fila.emision(), fila.medico(), fila.matricula(), fila.observacion(), fila.presentacion(),
				fila.presentadoPor(), fila.creado(), fila.actualizado(), historial);
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria tipo, UUID presentacion, UUID deportistaId,
			UUID temporadaId, AccionPresentacionApto accion, EstadoPresentacionApto anterior, EstadoPresentacionApto nuevo,
			UUID documento, DatosSolicitud datos) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		if (accion != null) {
			detalle.put("accion", accion.name());
			detalle.put("estadoAnterior", anterior.name());
		}
		detalle.put("estadoNuevo", nuevo.name());
		if (documento != null) {
			detalle.put("documentoId", documento.toString());
		}
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), tipo, RECURSO, presentacion, detalle, datos));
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
