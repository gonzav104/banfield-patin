package com.banfieldpatin.backend.licencias.transferencias;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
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
import com.banfieldpatin.backend.licencias.transferencias.dto.AnulacionTransferencia;
import com.banfieldpatin.backend.licencias.transferencias.dto.LicenciaTransferencia;
import com.banfieldpatin.backend.licencias.transferencias.dto.RegistroTransferencia;
import com.banfieldpatin.backend.licencias.transferencias.dto.ResumenTransferencias;
import com.banfieldpatin.backend.licencias.transferencias.dto.TransferenciaDetalle;
import com.banfieldpatin.backend.licencias.transferencias.dto.TransferenciasLicencia;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Transferencias del club a la federación (U22-7b, simplificada). Solo ADMIN, con la misma bandera que el empadronamiento.
 * <ul>
 * <li>Una marca vigente por licencia pagada: importe del pago (el congelado de la licencia), fecha no futura ni anterior al pago y
 * nota opcional. Sin comprobantes, sin transferencias agrupadas.</li>
 * <li>Anulación con motivo y CAS por la versión de la marca; la anulada se conserva como historial y se puede registrar otra.</li>
 * <li>Resumen por temporada con cada licencia contada una vez, incluidas las reemplazadas que se cobraron.</li>
 * </ul>
 * No es requisito del checklist federativo. V39 repite las reglas en la base; U22-7a no cambia.
 */
@Service
public class TransferenciaFederacionService {

	private static final String RECURSO = "TRANSFERENCIA_FEDERACION";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final EmpadronamientoPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public TransferenciaFederacionService(JdbcClient jdbc, AuditoriaService auditoria, EmpadronamientoPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	static ExcepcionNegocio licenciaNoEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "LICENCIA_NO_ENCONTRADA",
				"La licencia no existe para este deportista y temporada.");
	}

	static ExcepcionNegocio transferenciaNoEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "TRANSFERENCIA_NO_ENCONTRADA",
				"La transferencia no existe para esta licencia.");
	}

	static ExcepcionNegocio sinPago() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSFERENCIA_SIN_PAGO",
				"La licencia no tiene un pago registrado: no hay importe cobrado para transferir.");
	}

	static ExcepcionNegocio yaRegistrada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSFERENCIA_YA_REGISTRADA",
				"La licencia ya tiene una transferencia vigente; anulala para registrar otra.");
	}

	static ExcepcionNegocio transicionNoPermitida() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "TRANSICION_NO_PERMITIDA",
				"La transferencia ya está anulada.");
	}

	@Transactional(readOnly = true)
	public TransferenciasLicencia consultar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId) {
		exigirAdmin(admin);
		exigirDeportistaYTemporada(admin.escuelaId(), deportistaId, temporadaId);
		exigirLicencia(admin.escuelaId(), deportistaId, temporadaId, licenciaId);
		return licencia(admin.escuelaId(), licenciaId);
	}

	@Transactional
	public TransferenciasLicencia registrar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId,
			RegistroTransferencia pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId);
		exigirLicencia(escuela, deportistaId, temporadaId, licenciaId);
		// El pago es inmutable (V34): su fecha e importe no cambian entre esta lectura y el registro.
		LocalDate fechaPago = jdbc.sql("""
				SELECT fecha_pago FROM gestion_patin.pago_licencia WHERE licencia_id = :licencia AND escuela_id = :escuela
				""").param("licencia", licenciaId).param("escuela", escuela).query(LocalDate.class).optional()
				.orElseThrow(TransferenciaFederacionService::sinPago);
		// La fecha se compara con la de la base, la misma que usa V39 (y el pago en V34).
		boolean futura = jdbc.sql("SELECT CAST(:fecha AS date) > current_date").param("fecha", pedido.fechaTransferencia())
				.query(Boolean.class).single();
		if (futura) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "La fecha de la transferencia no puede ser futura.");
		}
		if (pedido.fechaTransferencia().isBefore(fechaPago)) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION",
					"La fecha de la transferencia no puede ser anterior a la del pago.");
		}
		String nota = pedido.nota() == null || pedido.nota().isBlank() ? null : pedido.nota().strip();
		// Dos registros simultáneos: el segundo espera el índice único parcial y no inserta nada.
		List<Map<String, Object>> creada = jdbc.sql("""
				INSERT INTO gestion_patin.transferencia_federacion
				    (escuela_id, licencia_id, fecha_transferencia, nota, registrado_por)
				VALUES (:escuela, :licencia, :fecha, :nota, :actor)
				ON CONFLICT (licencia_id) WHERE estado = 'VIGENTE' DO NOTHING
				RETURNING id, importe
				""").param("escuela", escuela).param("licencia", licenciaId).param("fecha", pedido.fechaTransferencia())
				.param("nota", nota).param("actor", admin.id()).query().listOfRows();
		if (creada.isEmpty()) {
			throw yaRegistrada();
		}
		UUID id = (UUID) creada.get(0).get("id");
		Map<String, Object> detalle = base(deportistaId, temporadaId, licenciaId);
		detalle.put("importe", importe((BigDecimal) creada.get(0).get("importe")));
		detalle.put("fechaTransferencia", pedido.fechaTransferencia().toString());
		auditar(admin, AccionAuditoria.TRANSFERENCIA_FEDERACION_REGISTRADA, id, detalle, datos);
		return licencia(escuela, licenciaId);
	}

	@Transactional
	public TransferenciasLicencia anular(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId, UUID licenciaId,
			UUID transferenciaId, AnulacionTransferencia pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		UUID escuela = admin.escuelaId();
		exigirDeportistaYTemporada(escuela, deportistaId, temporadaId);
		exigirLicencia(escuela, deportistaId, temporadaId, licenciaId);
		record Actual(String estado, long version) {
		}
		Actual actual = jdbc.sql("""
				SELECT estado, version FROM gestion_patin.transferencia_federacion
				WHERE id = :id AND escuela_id = :escuela AND licencia_id = :licencia
				FOR NO KEY UPDATE
				""").param("id", transferenciaId).param("escuela", escuela).param("licencia", licenciaId)
				.query((rs, n) -> new Actual(rs.getString("estado"), rs.getLong("version"))).optional()
				.orElseThrow(TransferenciaFederacionService::transferenciaNoEncontrada);
		if (actual.version() != Long.parseLong(pedido.versionEsperada())) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (!"VIGENTE".equals(actual.estado())) {
			throw transicionNoPermitida();
		}
		jdbc.sql("""
				UPDATE gestion_patin.transferencia_federacion
				SET estado = 'ANULADA', motivo_anulacion = :motivo, version = version + 1, anulado_por = :actor
				WHERE id = :id
				""").param("motivo", pedido.motivo().strip()).param("actor", admin.id()).param("id", transferenciaId).update();
		Map<String, Object> detalle = base(deportistaId, temporadaId, licenciaId);
		detalle.put("estadoAnterior", "VIGENTE");
		detalle.put("estadoNuevo", "ANULADA");
		auditar(admin, AccionAuditoria.TRANSFERENCIA_FEDERACION_ANULADA, transferenciaId, detalle, datos);
		return licencia(escuela, licenciaId);
	}

	@Transactional(readOnly = true)
	public ResumenTransferencias resumen(UsuarioAutenticado admin, UUID temporadaId) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		exigirTemporada(escuela, temporadaId);
		// Una fila por licencia: el pago es único (uq_pago_licencia) y la marca vigente también (índice parcial de V39).
		// Las canceladas no se cobran ni se transfieren; las reemplazadas cuentan solo si se cobraron.
		List<LicenciaTransferencia> licencias = jdbc.sql("""
				SELECT l.id, l.deportista_id, d.nombre, d.apellido, l.tipo, l.situacion, l.importe,
				       p.fecha_pago, t.id AS transferencia_id, t.fecha_transferencia, t.version,
				       p.id IS NOT NULL AS pagada
				FROM gestion_patin.licencia l
				JOIN gestion_patin.deportista d ON d.id = l.deportista_id AND d.escuela_id = l.escuela_id
				LEFT JOIN gestion_patin.pago_licencia p ON p.licencia_id = l.id AND p.escuela_id = l.escuela_id
				LEFT JOIN gestion_patin.transferencia_federacion t
				       ON t.licencia_id = l.id AND t.escuela_id = l.escuela_id AND t.estado = 'VIGENTE'
				WHERE l.escuela_id = :escuela AND l.temporada_id = :temporada
				  AND (p.id IS NOT NULL OR l.situacion IN ('VIGENTE', 'PENDIENTE_REEMPLAZO'))
				ORDER BY d.apellido, d.nombre, l.deportista_id, l.creado_en
				""").param("escuela", escuela).param("temporada", temporadaId)
				.query(TransferenciaFederacionService::filaResumen).list();
		BigDecimal recaudado = BigDecimal.ZERO;
		BigDecimal pendienteCobro = BigDecimal.ZERO;
		BigDecimal pendienteCambio = BigDecimal.ZERO;
		BigDecimal transferido = BigDecimal.ZERO;
		for (LicenciaTransferencia l : licencias) {
			BigDecimal importe = new BigDecimal(l.importe());
			switch (l.estado()) {
				// Una Nacional en cambio pendiente aún no rige: si se hace efectiva, la Federativa que reemplaza deja de cobrarse
				// (queda REEMPLAZADA sin pago). Contar las dos a la vez duplicaría lo adeudado, así que solo cuenta la que rige;
				// la pendiente sigue en el detalle como COBRO_PENDIENTE y su importe se informa aparte en pendienteCambio.
				case "COBRO_PENDIENTE" -> {
					if ("PENDIENTE_REEMPLAZO".equals(l.situacion())) pendienteCambio = pendienteCambio.add(importe);
					else pendienteCobro = pendienteCobro.add(importe);
				}
				case "TRANSFERIDA" -> {
					recaudado = recaudado.add(importe);
					transferido = transferido.add(importe);
				}
				default -> recaudado = recaudado.add(importe);
			}
		}
		return new ResumenTransferencias(temporadaId, importe(recaudado), importe(pendienteCobro), importe(pendienteCambio), importe(transferido),
				importe(recaudado.subtract(transferido)), licencias);
	}

	private static LicenciaTransferencia filaResumen(ResultSet rs, int n) throws SQLException {
		boolean pagada = rs.getBoolean("pagada");
		UUID transferencia = rs.getObject("transferencia_id", UUID.class);
		String estado = !pagada ? "COBRO_PENDIENTE" : transferencia == null ? "TRANSFERENCIA_PENDIENTE" : "TRANSFERIDA";
		return new LicenciaTransferencia(rs.getObject("id", UUID.class), rs.getObject("deportista_id", UUID.class),
				rs.getString("nombre"), rs.getString("apellido"), rs.getString("tipo"), rs.getString("situacion"),
				importe(rs.getBigDecimal("importe")), estado, rs.getObject("fecha_pago", LocalDate.class), transferencia,
				rs.getObject("fecha_transferencia", LocalDate.class),
				transferencia == null ? null : Long.toString(rs.getLong("version")));
	}

	private TransferenciasLicencia licencia(UUID escuela, UUID licenciaId) {
		List<TransferenciaDetalle> historial = jdbc.sql("""
				SELECT id, estado, version, importe, fecha_transferencia, nota, registrado_por, registrado_en,
				       motivo_anulacion, anulado_por, anulado_en
				FROM gestion_patin.transferencia_federacion
				WHERE escuela_id = :escuela AND licencia_id = :licencia
				ORDER BY registrado_en DESC, id
				""").param("escuela", escuela).param("licencia", licenciaId)
				.query((rs, n) -> new TransferenciaDetalle(rs.getObject("id", UUID.class), rs.getString("estado"),
						Long.toString(rs.getLong("version")), importe(rs.getBigDecimal("importe")),
						rs.getObject("fecha_transferencia", LocalDate.class), rs.getString("nota"),
						rs.getObject("registrado_por", UUID.class), instante(rs.getObject("registrado_en", OffsetDateTime.class)),
						rs.getString("motivo_anulacion"), rs.getObject("anulado_por", UUID.class),
						instante(rs.getObject("anulado_en", OffsetDateTime.class))))
				.list();
		return jdbc.sql("""
				SELECT l.id, l.deportista_id, l.temporada_id, l.tipo, l.situacion, l.importe, p.fecha_pago
				FROM gestion_patin.licencia l
				LEFT JOIN gestion_patin.pago_licencia p ON p.licencia_id = l.id AND p.escuela_id = l.escuela_id
				WHERE l.id = :licencia AND l.escuela_id = :escuela
				""").param("licencia", licenciaId).param("escuela", escuela)
				.query((rs, n) -> new TransferenciasLicencia(rs.getObject("id", UUID.class),
						rs.getObject("deportista_id", UUID.class), rs.getObject("temporada_id", UUID.class), rs.getString("tipo"),
						rs.getString("situacion"), importe(rs.getBigDecimal("importe")),
						rs.getObject("fecha_pago", LocalDate.class),
						historial.stream().filter(t -> "VIGENTE".equals(t.estado())).findFirst().orElse(null), historial))
				.single();
	}

	private void exigirEscritura(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
	}

	private void exigirDeportistaYTemporada(UUID escuela, UUID deportistaId, UUID temporadaId) {
		boolean deportista = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.deportista WHERE id = :id AND escuela_id = :escuela)
				""").param("id", deportistaId).param("escuela", escuela).query(Boolean.class).single();
		if (!deportista) {
			throw DeportistaAdminService.deportistaNoEncontrado();
		}
		exigirTemporada(escuela, temporadaId);
	}

	private void exigirTemporada(UUID escuela, UUID temporadaId) {
		boolean temporada = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela)
				""").param("id", temporadaId).param("escuela", escuela).query(Boolean.class).single();
		if (!temporada) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
	}

	private void exigirLicencia(UUID escuela, UUID deportistaId, UUID temporadaId, UUID licenciaId) {
		boolean existe = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.licencia
				               WHERE id = :id AND escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada)
				""").param("id", licenciaId).param("escuela", escuela).param("deportista", deportistaId)
				.param("temporada", temporadaId).query(Boolean.class).single();
		if (!existe) {
			throw licenciaNoEncontrada();
		}
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
	}

	private static Map<String, Object> base(UUID deportistaId, UUID temporadaId, UUID licenciaId) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		detalle.put("licenciaId", licenciaId.toString());
		return detalle;
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria tipo, UUID id, Map<String, Object> detalle,
			DatosSolicitud datos) {
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), tipo, RECURSO, id, detalle, datos));
	}

	/** Importe con dos decimales y sin notación científica, como lo muestra U22-7a. */
	static String importe(BigDecimal importe) {
		return importe == null ? null : importe.setScale(2).toPlainString();
	}

	private static java.time.Instant instante(OffsetDateTime fecha) {
		return fecha == null ? null : fecha.toInstant();
	}
}
