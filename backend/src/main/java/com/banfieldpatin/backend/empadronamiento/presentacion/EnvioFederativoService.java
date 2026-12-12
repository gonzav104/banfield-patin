package com.banfieldpatin.backend.empadronamiento.presentacion;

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
import com.banfieldpatin.backend.empadronamiento.AccionEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.empadronamiento.apto.AccionPresentacionApto;
import com.banfieldpatin.backend.empadronamiento.apto.PresentacionAptoAdminService;
import com.banfieldpatin.backend.empadronamiento.apto.dto.TransicionPresentacionApto;
import com.banfieldpatin.backend.empadronamiento.dto.TransicionEmpadronamiento;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Envío asistido (U22-8 T8-2): ADMIN inicia el envío sobre la preparación que revisó, lo hace en el formulario de la
 * federación y declara el resultado. El sistema no envía nada y no puede garantizar que la federación reciba exactamente un
 * formulario: por eso un envío abierto bloquea otro hasta que ADMIN lo resuelva, y solo {@code CONFIRMADO} registra
 * {@code PRESENTADO}, en la misma transacción.
 *
 * <p>La fila del trámite se bloquea primero (mismo orden que las transiciones manuales).
 */
@Service
public class EnvioFederativoService {

	private final JdbcClient jdbc;
	private final PreparacionFederativaService preparacion;
	private final EmpadronamientoAdminService empadronamientos;
	private final PresentacionAptoAdminService aptos;
	private final EmpadronamientoPropiedades propiedades;
	private final AuditoriaService auditoria;
	private final LockTimeoutTransaccion lockTimeout;

	public EnvioFederativoService(JdbcClient jdbc, PreparacionFederativaService preparacion,
			EmpadronamientoAdminService empadronamientos, PresentacionAptoAdminService aptos,
			EmpadronamientoPropiedades propiedades, AuditoriaService auditoria) {
		this.jdbc = jdbc;
		this.preparacion = preparacion;
		this.empadronamientos = empadronamientos;
		this.aptos = aptos;
		this.propiedades = propiedades;
		this.auditoria = auditoria;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	private static ExcepcionNegocio conflicto(String codigo, String mensaje) {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, codigo, mensaje);
	}

	@Transactional
	public PaqueteFederativo iniciar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, InicioEnvioSolicitud pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		bloquearTramite(escuela, deportistaId, temporadaId, tramite);
		PaqueteFederativo paquete = preparacion.armar(escuela, deportistaId, temporadaId, tramite);
		EnviosAbiertos.exigirNinguno(jdbc, escuela, deportistaId, temporadaId, tramite);
		if (!"LISTO_PARA_PRESENTAR".equals(paquete.estadoTramite())) {
			throw conflicto("TRAMITE_NO_LISTO", "El trámite todavía no está listo para presentar.");
		}
		if (!paquete.huella().equals(pedido.huella())) {
			throw PreparacionFederativaService.desactualizada();
		}
		if (!paquete.listo()) {
			throw conflicto("PREPARACION_INCOMPLETA", "Faltan requisitos o datos del formulario.");
		}
		String observacion = EmpadronamientoAdminService.normalizarObservacion(pedido.observacion());
		if (!paquete.casos().isEmpty() && observacion == null) {
			throw conflicto("RESOLUCION_REQUERIDA", "Indicá cómo se resolvieron los casos señalados antes de enviar.");
		}
		if (tramite == TramiteFederativo.APTO) {
			exigirAptoPreparado(deportistaId, temporadaId, paquete);
		}
		List<UUID> creado = jdbc.sql("""
				INSERT INTO gestion_patin.envio_federativo
				    (escuela_id, deportista_id, temporada_id, tramite, huella, observacion_inicio, iniciado_por, actualizado_por)
				VALUES (:e, :d, :t, :tramite, :huella, :observacion, :actor, :actor)
				ON CONFLICT (deportista_id, temporada_id, tramite) WHERE estado IN ('EN_ENVIO', 'INCIERTO') DO NOTHING
				RETURNING id
				""").param("e", escuela).param("d", deportistaId).param("t", temporadaId).param("tramite", tramite.name())
				.param("huella", paquete.huella()).param("observacion", observacion).param("actor", admin.id())
				.query(UUID.class).list();
		if (creado.isEmpty()) {
			throw EnviosAbiertos.pendiente();
		}
		auditar(admin, AccionAuditoria.ENVIO_FEDERATIVO_INICIADO, creado.get(0), deportistaId, temporadaId, tramite,
				"EN_ENVIO", datos);
		return preparacion.consultado(admin, deportistaId, temporadaId, tramite, datos);
	}

	@Transactional
	public PaqueteFederativo resolver(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, UUID envioId, ResolucionEnvioSolicitud pedido, DatosSolicitud datos) {
		exigirEscritura(admin);
		String observacion = EmpadronamientoAdminService.normalizarObservacion(pedido.observacion());
		long versionEsperada = Long.parseLong(pedido.versionEsperada());
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		long versionTramite = bloquearTramite(escuela, deportistaId, temporadaId, tramite);
		record Actual(String estado, long version) {
		}
		Actual actual = jdbc.sql("""
				SELECT estado, version FROM gestion_patin.envio_federativo
				WHERE id = :id AND escuela_id = :e AND deportista_id = :d AND temporada_id = :t AND tramite = :tramite
				FOR NO KEY UPDATE
				""").param("id", envioId).param("e", escuela).param("d", deportistaId).param("t", temporadaId)
				.param("tramite", tramite.name())
				.query((rs, n) -> new Actual(rs.getString("estado"), rs.getLong("version"))).optional()
				.orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "ENVIO_FEDERATIVO_NO_ENCONTRADO",
						"No existe ese envío."));
		if (actual.version() != versionEsperada) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		String destino = pedido.resultado().name();
		boolean abierto = actual.estado().equals("EN_ENVIO") || actual.estado().equals("INCIERTO");
		if (!abierto || actual.estado().equals(destino)) {
			throw conflicto("TRANSICION_NO_PERMITIDA", "Esta acción no corresponde al estado actual del envío.");
		}
		if (observacion == null && (destino.equals("ANULADO") || actual.estado().equals("INCIERTO"))) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION",
					"La observación es obligatoria: indicá cómo se verificó el resultado.");
		}
		jdbc.sql("""
				UPDATE gestion_patin.envio_federativo
				SET estado = :estado, observacion_resolucion = :observacion, version = version + 1, actualizado_por = :actor
				WHERE id = :id
				""").param("estado", destino).param("observacion", observacion).param("actor", admin.id())
				.param("id", envioId).update();
		auditar(admin, AccionAuditoria.ENVIO_FEDERATIVO_RESUELTO, envioId, deportistaId, temporadaId, tramite, destino, datos);
		if (pedido.resultado() == ResolucionEnvioSolicitud.Resultado.CONFIRMADO) {
			registrarPresentacion(admin, deportistaId, temporadaId, tramite, versionTramite, datos);
		}
		return preparacion.consultado(admin, deportistaId, temporadaId, tramite, datos);
	}

	/** Con las mismas condiciones que la acción manual; si ya no se cumplen, el envío sigue abierto. */
	private void registrarPresentacion(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, long version, DatosSolicitud datos) {
		if (tramite == TramiteFederativo.EMPADRONAMIENTO) {
			empadronamientos.transicionar(admin, deportistaId, temporadaId, new TransicionEmpadronamiento(
					AccionEmpadronamiento.REGISTRAR_PRESENTACION, Long.toString(version), null), datos);
		} else {
			aptos.transicionar(admin, deportistaId, temporadaId, new TransicionPresentacionApto(
					AccionPresentacionApto.REGISTRAR_PRESENTACION, Long.toString(version), null), datos);
		}
	}

	/** El apto que se envía es el que quedó preparado (U22-4). */
	private void exigirAptoPreparado(UUID deportistaId, UUID temporadaId, PaqueteFederativo paquete) {
		var archivo = paquete.secciones().stream().flatMap(s -> s.campos().stream())
				.filter(c -> c.codigo().equals("documento.APTO_FISICO")).map(PaqueteFederativo.Campo::archivo)
				.findFirst().orElseThrow();
		boolean preparado = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.apto_fisico
				               WHERE deportista_id = :d AND temporada_id = :t AND documento_id = :doc
				                 AND documento_version = :version)
				""").param("d", deportistaId).param("t", temporadaId).param("doc", archivo.documentoId())
				.param("version", Long.parseLong(archivo.version())).query(Boolean.class).single();
		if (!preparado) {
			throw conflicto("APTO_DISTINTO_DEL_PREPARADO",
					"El apto vigente ya no es el preparado; volvé a pendiente y preparalo de nuevo.");
		}
	}

	/** Bloquea la fila del trámite y devuelve su versión. */
	private long bloquearTramite(UUID escuela, UUID deportistaId, UUID temporadaId, TramiteFederativo tramite) {
		String tabla = tramite == TramiteFederativo.EMPADRONAMIENTO ? "empadronamiento" : "apto_fisico";
		return jdbc.sql("SELECT version FROM gestion_patin." + tabla
				+ " WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t FOR NO KEY UPDATE")
				.param("e", escuela).param("d", deportistaId).param("t", temporadaId).query(Long.class).optional()
				.orElseThrow(() -> tramite == TramiteFederativo.EMPADRONAMIENTO ? EmpadronamientoAdminService.noEncontrado()
						: PresentacionAptoAdminService.noEncontrada());
	}

	private void exigirEscritura(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria accion, UUID envio, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite, String estado, DatosSolicitud datos) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("deportistaId", deportistaId.toString());
		detalle.put("temporadaId", temporadaId.toString());
		detalle.put("tramite", tramite.name());
		detalle.put("estadoNuevo", estado);
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, "ENVIO_FEDERATIVO", envio, detalle, datos));
	}
}
