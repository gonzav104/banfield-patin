package com.banfieldpatin.backend.licencias;

import java.math.BigDecimal;
import java.sql.Date;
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
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.licencias.dto.AltaLicencia;
import com.banfieldpatin.backend.licencias.dto.CancelacionCambio;
import com.banfieldpatin.backend.licencias.dto.EfectivizacionCambio;
import com.banfieldpatin.backend.licencias.dto.EntradaHistorialLicencia;
import com.banfieldpatin.backend.licencias.dto.LicenciaDetalle;
import com.banfieldpatin.backend.licencias.dto.LicenciasTemporada;
import com.banfieldpatin.backend.licencias.dto.PagoLicencia;
import com.banfieldpatin.backend.licencias.dto.RegistroPago;
import com.banfieldpatin.backend.licencias.dto.TransicionLicencia;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.DeportistaTemporadaAdminService;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Licencias competitivas por deportista y temporada (U22-3, diseño {@code docs/U22-EMPADRONAMIENTO.md} §3.2).
 *
 * <ul>
 * <li><b>Solo ADMIN</b>; la escuela sale de la sesión y un deportista o temporada de otra escuela es el mismo 404 que uno
 * inexistente. Misma bandera que el empadronamiento ({@code banfield.empadronamiento.habilitado}): con {@code false} las
 * escrituras responden 503 antes de tocar la base.</li>
 * <li><b>Alta:</b> Federativa o Nacional, para un deportista activo con fila en el padrón interno, y solo si no tiene
 * ninguna licencia en la temporada (409 {@code LICENCIA_YA_REGISTRADA}). Nace {@code VIGENTE} y {@code PENDIENTE}.</li>
 * <li><b>Cambio:</b> solo de una Federativa vigente a Nacional. La Nacional nace {@code PENDIENTE_REEMPLAZO} y la
 * Federativa sigue vigente hasta {@link #efectivizarCambio}, que exige la Nacional {@code APROBADA} y con pago completo
 * ({@link PagosLicencia}); entonces la Federativa pasa a {@code REEMPLAZADA} y se conserva.</li>
 * <li><b>Cancelación (U22-3b):</b> {@link #cancelarCambio} cancela una solicitud de cambio pendiente, no presentada y sin
 * pago confirmado, con motivo y confirmación explícita; queda {@code CANCELADA} y se conserva.</li>
 * <li><b>Garantías:</b> V32 tiene índices únicos parciales (una vigente y un cambio en curso por deportista y temporada)
 * y un trigger diferido que impide confirmar un reemplazo sin vigente. El servicio bloquea las filas
 * {@code FOR NO KEY UPDATE} con {@code lock_timeout} (siempre por id ascendente cuando son varias) y usa CAS por versión.</li>
 * <li><b>Auditoría:</b> ids, tipo, acción y estados; nunca la observación.</li>
 * </ul>
 */
@Service
public class LicenciaAdminService {

	private static final String RECURSO = "LICENCIA";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final PagosLicencia pagos;
	private final EmpadronamientoPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public LicenciaAdminService(JdbcClient jdbc, AuditoriaService auditoria, PagosLicencia pagos,
			EmpadronamientoPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.pagos = pagos;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	static ExcepcionNegocio noEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "LICENCIA_NO_ENCONTRADA",
				"La licencia no existe para este deportista y temporada.");
	}

	static ExcepcionNegocio yaRegistrada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "LICENCIA_YA_REGISTRADA",
				"El deportista ya tiene una licencia en esta temporada.");
	}

	static ExcepcionNegocio cambioNoPermitido() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "CAMBIO_LICENCIA_NO_PERMITIDO",
				"Solo se permite el cambio de una licencia Federativa vigente a Nacional.");
	}

	static ExcepcionNegocio cambioEnCurso() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "CAMBIO_LICENCIA_EN_CURSO",
				"Ya hay un cambio de licencia pendiente en esta temporada.");
	}

	static ExcepcionNegocio noAprobada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "LICENCIA_NO_APROBADA",
				"La licencia nueva todavía no está aprobada.");
	}

	static ExcepcionNegocio pagoIncompleto() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PAGO_LICENCIA_INCOMPLETO",
				"La licencia nueva no tiene su pago completo confirmado.");
	}

	static ExcepcionNegocio arancelNoConfigurado() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "ARANCEL_NO_CONFIGURADO",
				"La temporada no tiene configurado el arancel de este tipo de licencia.");
	}

	static ExcepcionNegocio pagoYaRegistrado() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PAGO_LICENCIA_YA_REGISTRADO",
				"La licencia ya tiene su pago registrado: se paga una sola vez y por el importe completo.");
	}

	static ExcepcionNegocio pagoNoPermitido() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PAGO_LICENCIA_NO_PERMITIDO",
				"Solo se paga una licencia vigente o una solicitud de cambio en curso.");
	}

	static ExcepcionNegocio comprobanteInvalido() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "COMPROBANTE_PAGO_INVALIDO",
				"El comprobante debe ser un comprobante de pago vigente de este deportista y no respaldar otro pago.");
	}

	static ExcepcionNegocio noCancelable() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "CAMBIO_LICENCIA_NO_CANCELABLE",
				"Solo se cancela una solicitud de cambio pendiente, no presentada y sin pago confirmado.");
	}

	static ExcepcionNegocio transicionNoPermitida() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSICION_NO_PERMITIDA",
				"Esta acción no corresponde al estado actual de la licencia.");
	}

	static ExcepcionNegocio deportistaInactivo() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "DEPORTISTA_INACTIVO", "El deportista está inactivo.");
	}

	@Transactional(readOnly = true)
	public LicenciasTemporada listar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId) {
		exigirAdmin(admin);
		exigirDeportistaYTemporada(admin.escuelaId(), deportistaId, temporadaId, false);
		return temporada(admin.escuelaId(), deportistaId, temporadaId);
	}

	@Transactional
	public LicenciaDetalle registrar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, AltaLicencia alta,
			DatosSolicitud datos) {
		exigirEscritura(admin);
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
		boolean existe = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.licencia
				               WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada)
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(Boolean.class).single();
		if (existe) {
			throw yaRegistrada();
		}
		exigirArancel(escuela, temporadaId, alta.tipo());
		// Dos altas simultáneas: la segunda espera el índice único de la vigente y no inserta nada.
		List<UUID> creada = jdbc.sql("""
				INSERT INTO gestion_patin.licencia (escuela_id, deportista_id, temporada_id, tipo, situacion, actualizado_por)
				VALUES (:escuela, :deportista, :temporada, :tipo, 'VIGENTE', :actor)
				ON CONFLICT (deportista_id, temporada_id) WHERE situacion = 'VIGENTE' DO NOTHING
				RETURNING id
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.param("tipo", alta.tipo().name()).param("actor", admin.id()).query(UUID.class).list();
		if (creada.isEmpty()) {
			throw yaRegistrada();
		}
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("tipo", alta.tipo().name());
		auditar(admin, AccionAuditoria.LICENCIA_REGISTRADA, creada.get(0), detalle, datos);
		return licencia(escuela, creada.get(0));
	}

	@Transactional
	public LicenciaDetalle solicitarCambio(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, AltaLicencia alta,
			DatosSolicitud datos) {
		exigirEscritura(admin);
		UUID escuela = admin.escuelaId();
		if (!exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, true)) {
			throw deportistaInactivo();
		}
		// Bloquear la vigente serializa los pedidos de cambio y las transiciones sobre ella.
		Fila vigente = jdbc.sql(SELECCION + """
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				  AND situacion = 'VIGENTE'
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(LicenciaAdminService::fila).optional().orElseThrow(LicenciaAdminService::noEncontrada);
		if (alta.tipo() != TipoLicencia.NACIONAL || !TipoLicencia.FEDERATIVA.name().equals(vigente.tipo())) {
			throw cambioNoPermitido();
		}
		boolean enCurso = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.licencia
				               WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				                 AND situacion = 'PENDIENTE_REEMPLAZO')
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(Boolean.class).single();
		if (enCurso) {
			throw cambioEnCurso();
		}
		exigirArancel(escuela, temporadaId, alta.tipo());
		UUID creada = jdbc.sql("""
				INSERT INTO gestion_patin.licencia
				    (escuela_id, deportista_id, temporada_id, tipo, situacion, reemplaza_a, actualizado_por)
				VALUES (:escuela, :deportista, :temporada, :tipo, 'PENDIENTE_REEMPLAZO', :vigente, :actor)
				RETURNING id
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.param("tipo", alta.tipo().name()).param("vigente", vigente.id()).param("actor", admin.id())
				.query(UUID.class).single();
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("tipo", alta.tipo().name());
		detalle.put("licenciaAnteriorId", vigente.id().toString());
		auditar(admin, AccionAuditoria.LICENCIA_CAMBIO_SOLICITADO, creada, detalle, datos);
		return licencia(escuela, creada);
	}

	@Transactional
	public LicenciaDetalle transicionar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId,
			TransicionLicencia pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		AccionLicencia accion = pedido.accion();
		String observacion = EmpadronamientoAdminService.normalizarObservacion(pedido.observacion());
		if (accion.exigeObservacion() && observacion == null) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION",
					"La observación es obligatoria para observar una licencia.");
		}
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, false);
		Fila actual = jdbc.sql(SELECCION + """
				WHERE id = :id AND escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				FOR NO KEY UPDATE
				""").param("id", licenciaId).param("escuela", escuela).param("deportista", deportistaId)
				.param("temporada", temporadaId).query(LicenciaAdminService::fila).optional()
				.orElseThrow(LicenciaAdminService::noEncontrada);
		if (actual.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (actual.situacion() == SituacionLicencia.REEMPLAZADA || actual.situacion() == SituacionLicencia.CANCELADA
				|| !accion.aplicaA(actual.estado())) {
			throw transicionNoPermitida();
		}
		jdbc.sql("""
				UPDATE gestion_patin.licencia
				SET estado = :estado, observaciones = :observacion, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("estado", accion.destino().name()).param("observacion", observacion).param("actor", admin.id())
				.param("id", licenciaId).update();
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("accion", accion.name());
		detalle.put("estadoAnterior", actual.estado().name());
		detalle.put("estadoNuevo", accion.destino().name());
		auditar(admin, AccionAuditoria.LICENCIA_TRANSICIONADA, licenciaId, detalle, datos);
		return licencia(escuela, licenciaId);
	}

	@Transactional
	public LicenciasTemporada efectivizarCambio(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			UUID licenciaId, EfectivizacionCambio pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, false);
		// Las dos filas del cambio, siempre en el mismo orden para no cruzar bloqueos con otro pedido igual.
		List<Fila> filas = jdbc.sql(SELECCION + """
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				  AND situacion IN ('VIGENTE', 'PENDIENTE_REEMPLAZO')
				ORDER BY id
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(LicenciaAdminService::fila).list();
		Fila nueva = filas.stream().filter(f -> f.id().equals(licenciaId)).findFirst().orElse(null);
		if (nueva == null) {
			boolean existe = jdbc.sql("""
					SELECT EXISTS (SELECT 1 FROM gestion_patin.licencia
					               WHERE id = :id AND escuela_id = :escuela AND deportista_id = :deportista
					                 AND temporada_id = :temporada)
					""").param("id", licenciaId).param("escuela", escuela).param("deportista", deportistaId)
					.param("temporada", temporadaId).query(Boolean.class).single();
			throw existe ? transicionNoPermitida() : noEncontrada();
		}
		if (nueva.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (nueva.situacion() != SituacionLicencia.PENDIENTE_REEMPLAZO) {
			throw transicionNoPermitida();
		}
		if (nueva.estado() != EstadoLicencia.APROBADA) {
			throw noAprobada();
		}
		if (!pagos.pagoCompleto(escuela, licenciaId)) {
			throw pagoIncompleto();
		}
		// Orden exigido por V32: primero la vigente pasa a REEMPLAZADA y después la nueva a VIGENTE.
		jdbc.sql("""
				UPDATE gestion_patin.licencia
				SET situacion = 'REEMPLAZADA', observaciones = CASE WHEN estado = 'OBSERVADA' THEN observaciones END, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("actor", admin.id()).param("id", nueva.reemplazaA()).update();
		jdbc.sql("""
				UPDATE gestion_patin.licencia
				SET situacion = 'VIGENTE', observaciones = NULL, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("actor", admin.id()).param("id", licenciaId).update();
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("tipo", nueva.tipo());
		detalle.put("licenciaAnteriorId", nueva.reemplazaA().toString());
		auditar(admin, AccionAuditoria.LICENCIA_CAMBIO_EFECTIVIZADO, licenciaId, detalle, datos);
		return temporada(escuela, deportistaId, temporadaId);
	}

	/**
	 * Cancela una solicitud de cambio Federativa -> Nacional (U22-3b): solo si sigue {@code PENDIENTE_REEMPLAZO} en estado
	 * {@code PENDIENTE} (no presentada a la federación) y sin pago confirmado. La solicitud queda {@code CANCELADA} con su
	 * motivo e historial; la vigente no cambia y el cambio puede volver a pedirse. No hay devoluciones de dinero.
	 */
	@Transactional
	public LicenciasTemporada cancelarCambio(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId,
			CancelacionCambio pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		String motivo = EmpadronamientoAdminService.normalizarObservacion(pedido.motivo());
		if (motivo == null || !Boolean.TRUE.equals(pedido.confirmacion())) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION",
					"La cancelación exige un motivo y la confirmación explícita.");
		}
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, false);
		Fila actual = jdbc.sql(SELECCION + """
				WHERE id = :id AND escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				FOR NO KEY UPDATE
				""").param("id", licenciaId).param("escuela", escuela).param("deportista", deportistaId)
				.param("temporada", temporadaId).query(LicenciaAdminService::fila).optional()
				.orElseThrow(LicenciaAdminService::noEncontrada);
		if (actual.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (actual.situacion() != SituacionLicencia.PENDIENTE_REEMPLAZO) {
			throw transicionNoPermitida();
		}
		if (actual.estado() != EstadoLicencia.PENDIENTE || pagos.pagoCompleto(escuela, licenciaId)) {
			throw noCancelable();
		}
		jdbc.sql("""
				UPDATE gestion_patin.licencia
				SET situacion = 'CANCELADA', observaciones = :motivo, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("motivo", motivo).param("actor", admin.id()).param("id", licenciaId).update();
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("tipo", actual.tipo());
		detalle.put("licenciaAnteriorId", actual.reemplazaA().toString());
		auditar(admin, AccionAuditoria.LICENCIA_CAMBIO_CANCELADO, licenciaId, detalle, datos);
		return temporada(escuela, deportistaId, temporadaId);
	}

	/**
	 * Registra el único pago, completo, de una licencia vigente o de una solicitud de cambio en curso (U22-7a), con su
	 * comprobante. El importe es el congelado en la licencia. Toma la licencia como la cancelación y la efectivización, así
	 * que un pago y una cancelación simultáneos no se cruzan.
	 */
	@Transactional
	public LicenciaDetalle registrarPago(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId,
			RegistroPago pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId, false);
		Fila actual = jdbc.sql(SELECCION + """
				WHERE id = :id AND escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				FOR NO KEY UPDATE
				""").param("id", licenciaId).param("escuela", escuela).param("deportista", deportistaId)
				.param("temporada", temporadaId).query(LicenciaAdminService::fila).optional()
				.orElseThrow(LicenciaAdminService::noEncontrada);
		if (actual.situacion() != SituacionLicencia.VIGENTE && actual.situacion() != SituacionLicencia.PENDIENTE_REEMPLAZO) {
			throw pagoNoPermitido();
		}
		if (pagos.pagoCompleto(escuela, licenciaId)) {
			throw pagoYaRegistrado();
		}
		// La fecha se compara con la de la base, la misma que usa V34: la zona de la JVM puede adelantarse un día.
		boolean futura = jdbc.sql("SELECT CAST(:fecha AS date) > current_date").param("fecha", pedido.fechaPago())
				.query(Boolean.class).single();
		if (futura) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "La fecha de pago no puede ser futura.");
		}
		// El comprobante queda bloqueado (FOR SHARE) hasta el fin de la transacción: ningún cambio de su estado o vigencia se
		// intercala entre esta comprobación y el registro del pago (U22-7a, cierre). Orden: licencia y luego comprobante.
		boolean comprobanteValido = jdbc.sql("""
				SELECT d.id FROM gestion_patin.documento d
				WHERE d.id = :comprobante AND d.escuela_id = :escuela AND d.deportista_id = :deportista
				  AND d.tipo = 'COMPROBANTE_PAGO_LICENCIA' AND d.vigente AND d.estado IN ('CARGADO', 'APROBADO')
				FOR SHARE
				""").param("comprobante", pedido.comprobanteId()).param("escuela", escuela).param("deportista", deportistaId)
				.query(UUID.class).optional().isPresent()
				&& !jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.pago_licencia WHERE comprobante_id = :comprobante)")
						.param("comprobante", pedido.comprobanteId()).query(Boolean.class).single();
		if (!comprobanteValido) {
			throw comprobanteInvalido();
		}
		// El mismo comprobante presentado a la vez para dos licencias: lo resuelve uq_pago_comprobante sin error.
		List<String> registrado = jdbc.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				VALUES (:escuela, :licencia, :fecha, :comprobante, :actor)
				ON CONFLICT DO NOTHING
				RETURNING importe::text
				""").param("escuela", escuela).param("licencia", licenciaId).param("fecha", pedido.fechaPago())
				.param("comprobante", pedido.comprobanteId()).param("actor", admin.id()).query(String.class).list();
		if (registrado.isEmpty()) {
			throw comprobanteInvalido();
		}
		Map<String, Object> detalle = base(deportistaId, temporadaId);
		detalle.put("tipo", actual.tipo());
		detalle.put("importe", registrado.get(0));
		detalle.put("fechaPago", pedido.fechaPago().toString());
		detalle.put("comprobanteId", pedido.comprobanteId().toString());
		auditar(admin, AccionAuditoria.PAGO_LICENCIA_REGISTRADO, licenciaId, detalle, datos);
		return licencia(escuela, licenciaId);
	}

	private static final String SELECCION = """
			SELECT id, tipo, estado, situacion, reemplaza_a, version FROM gestion_patin.licencia
			""";

	private record Fila(UUID id, String tipo, EstadoLicencia estado, SituacionLicencia situacion, UUID reemplazaA,
			long version) {
	}

	private static Fila fila(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Fila(rs.getObject("id", UUID.class), rs.getString("tipo"), EstadoLicencia.valueOf(rs.getString("estado")),
				SituacionLicencia.valueOf(rs.getString("situacion")), rs.getObject("reemplaza_a", UUID.class),
				rs.getLong("version"));
	}

	/** 409 si la temporada no tiene arancel para el tipo: la base congela ese importe en la licencia (V34). */
	private void exigirArancel(UUID escuela, UUID temporadaId, TipoLicencia tipo) {
		boolean configurado = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.arancel_licencia
				               WHERE escuela_id = :escuela AND temporada_id = :temporada AND tipo = :tipo)
				""").param("escuela", escuela).param("temporada", temporadaId).param("tipo", tipo.name())
				.query(Boolean.class).single();
		if (!configurado) {
			throw arancelNoConfigurado();
		}
	}

	/** Admin, bandera y {@code lock_timeout} de toda escritura que bloquea al deportista. */
	private void exigirEscritura(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
	}

	/**
	 * 404 si el deportista o la temporada no son de la escuela. Con {@code bloquear}, toma el deportista {@code FOR SHARE}
	 * para que una baja concurrente espere al alta. Devuelve si el deportista está activo.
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

	private LicenciasTemporada temporada(UUID escuela, UUID deportistaId, UUID temporadaId) {
		List<UUID> ids = jdbc.sql("""
				SELECT id FROM gestion_patin.licencia
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				ORDER BY creado_en, id
				""").param("escuela", escuela).param("deportista", deportistaId).param("temporada", temporadaId)
				.query(UUID.class).list();
		return new LicenciasTemporada(deportistaId, temporadaId, ids.stream().map(id -> licencia(escuela, id)).toList());
	}

	private LicenciaDetalle licencia(UUID escuela, UUID id) {
		LicenciaDetalle l = jdbc.sql("""
				SELECT l.id, l.deportista_id, l.temporada_id, l.tipo, l.estado, l.situacion, l.reemplaza_a, l.importe, l.version,
				       l.observaciones, l.fecha_solicitud, l.fecha_aprobacion, l.creado_en, l.actualizado_en,
				       p.importe AS pago_importe, p.fecha_pago, p.comprobante_id, p.registrado_por, p.registrado_en
				FROM gestion_patin.licencia l
				LEFT JOIN gestion_patin.pago_licencia p ON p.licencia_id = l.id
				WHERE l.id = :id AND l.escuela_id = :escuela
				""").param("id", id).param("escuela", escuela)
				.query((rs, n) -> new LicenciaDetalle(rs.getObject("id", UUID.class),
						rs.getObject("deportista_id", UUID.class), rs.getObject("temporada_id", UUID.class),
						rs.getString("tipo"), rs.getString("estado"), rs.getString("situacion"),
						rs.getObject("reemplaza_a", UUID.class), importe(rs.getBigDecimal("importe")), pago(rs),
						Long.toString(rs.getLong("version")),
						rs.getString("observaciones"), fecha(rs.getDate("fecha_solicitud")),
						fecha(rs.getDate("fecha_aprobacion")), instante(rs.getObject("creado_en", OffsetDateTime.class)),
						instante(rs.getObject("actualizado_en", OffsetDateTime.class)), List.of()))
				.single();
		List<EntradaHistorialLicencia> historial = jdbc.sql("""
				SELECT estado_anterior, estado_nuevo, situacion_anterior, situacion_nueva, actor_id, ocurrido_en, observacion
				FROM gestion_patin.licencia_historial
				WHERE escuela_id = :escuela AND licencia_id = :id
				ORDER BY secuencia
				""").param("escuela", escuela).param("id", id)
				.query((rs, n) -> new EntradaHistorialLicencia(rs.getString("estado_anterior"), rs.getString("estado_nuevo"),
						rs.getString("situacion_anterior"), rs.getString("situacion_nueva"),
						rs.getObject("actor_id", UUID.class), instante(rs.getObject("ocurrido_en", OffsetDateTime.class)),
						rs.getString("observacion")))
				.list();
		return new LicenciaDetalle(l.id(), l.deportistaId(), l.temporadaId(), l.tipo(), l.estado(), l.situacion(),
				l.reemplazaA(), l.importe(), l.pago(), l.version(), l.observacion(), l.fechaSolicitud(), l.fechaAprobacion(), l.creadoEn(),
				l.actualizadoEn(), historial);
	}

	private static Map<String, Object> base(UUID deportistaId, UUID temporadaId) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		return detalle;
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria tipo, UUID licenciaId, Map<String, Object> detalle,
			DatosSolicitud datos) {
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), tipo, RECURSO, licenciaId, detalle, datos));
	}

	private static PagoLicencia pago(java.sql.ResultSet rs) throws java.sql.SQLException {
		if (rs.getObject("comprobante_id") == null) {
			return null;
		}
		return new PagoLicencia(importe(rs.getBigDecimal("pago_importe")), fecha(rs.getDate("fecha_pago")),
				rs.getObject("comprobante_id", UUID.class), rs.getObject("registrado_por", UUID.class),
				instante(rs.getObject("registrado_en", OffsetDateTime.class)));
	}

	/** Importe con dos decimales y sin notación científica, tal como se guarda. */
	static String importe(BigDecimal importe) {
		return importe == null ? null : importe.setScale(2).toPlainString();
	}

	private static LocalDate fecha(Date fecha) {
		return fecha == null ? null : fecha.toLocalDate();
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
