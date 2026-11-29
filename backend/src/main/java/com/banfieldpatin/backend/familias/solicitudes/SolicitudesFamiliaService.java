package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.familias.perfil.PerfilPropioService;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

@Service
@EnableConfigurationProperties(SolicitudesFamiliaPropiedades.class)
public class SolicitudesFamiliaService {

	private static final Logger log = LoggerFactory.getLogger(SolicitudesFamiliaService.class);

	private final SolicitudesFamiliaRepository repositorio;
	private final SolicitudesFamiliaPropiedades propiedades;
	private final LockTimeoutVinculos lockTimeout;
	private final AuditoriaService auditoria;
	private final JsonMapper json;

	SolicitudesFamiliaService(SolicitudesFamiliaRepository repositorio, SolicitudesFamiliaPropiedades propiedades,
			LockTimeoutVinculos lockTimeout, AuditoriaService auditoria, JsonMapper json) {
		this.repositorio = repositorio;
		this.propiedades = propiedades;
		this.lockTimeout = lockTimeout;
		this.auditoria = auditoria;
		this.json = json;
	}

	public record AltaHttp(int codigo, ResultadoAlta respuesta) { }

	@Transactional(readOnly = true)
	public List<Resumen> listar(UsuarioAutenticado u) {
		exigirDisponible(u);
		return proteger(() -> repositorio.listar(u));
	}

	@Transactional(readOnly = true)
	public SolicitudDetalle consultar(UsuarioAutenticado u, UUID id) {
		exigirDisponible(u);
		return proteger(() -> propia(u, id));
	}

	@Transactional
	public AltaHttp crear(UsuarioAutenticado u, UUID clave, Alta alta, DatosSolicitud origen) {
		exigirDisponible(u);
		return conBloqueo(u, () -> {
			var datos = SolicitudesFamiliaRepository.datosNormalizados(alta);
			String huella = huella(json.writeValueAsString(datos));
			var instante = repositorio.instanteServidor();
			var previo = repositorio.replay(u, clave, instante).orElse(null);
			if (previo != null) {
				if (!huella.equals(previo.huella())) {
					throw new ExcepcionNegocio(HttpStatus.CONFLICT, "OPERACION_NO_REPETIBLE",
							"Ese envío ya se usó con otros datos.");
				}
				return new AltaHttp(previo.codigo(), previo.respuesta());
			}
			// No comprobar cupo ni limpiar en un reenvío protegido. Una clave vencida ya no reserva el UUID.
			if (!repositorio.depurarClavesVencidas(u, instante)) {
				throw noEncontrada();
			}
			if (repositorio.clavesAlmacenadas(u) >= propiedades.topeClavesProtegidas()) {
				throw new ExcepcionNegocio(HttpStatus.TOO_MANY_REQUESTS, "TOPE_CLAVES_IDEMPOTENTES_ALCANZADO",
						"Se alcanzó el límite de claves protegidas. Las operaciones ya enviadas se pueden reenviar con su clave vigente.");
			}
			var venceEn = instante.plusDays(propiedades.proteccionIdempotenteDias());
			var abierta = repositorio.abierta(u, (String) datos.get("dni")).orElse(null);
			if (abierta != null) {
				repositorio.guardarReplay(u, clave, huella, 200, abierta, instante, venceEn);
				return new AltaHttp(200, abierta);
			}
			if (repositorio.abiertas(u) >= propiedades.topeAbiertas()) {
				throw new ExcepcionNegocio(HttpStatus.CONFLICT, "TOPE_SOLICITUDES_ALCANZADO",
						"Tu familia alcanzó el máximo de solicitudes abiertas.");
			}
			var id = UUID.randomUUID();
			repositorio.crear(u, id, datos);
			var resultado = new ResultadoAlta(id, Estado.PENDIENTE);
			repositorio.guardarReplay(u, clave, huella, 201, resultado, instante, venceEn);
			auditar(u, id, AccionAuditoria.SOLICITUD_DEPORTISTA_CREADA, origen);
			return new AltaHttp(201, resultado);
		});
	}

	@Transactional
	public SolicitudDetalle corregir(UsuarioAutenticado u, UUID id, Correccion cambio, DatosSolicitud origen) {
		exigirDisponible(u);
		return conBloqueo(u, () -> {
			exigirAbierta(u, id, cambio.versionEsperada());
			var datos = SolicitudesFamiliaRepository.datosNormalizados(new Alta(cambio.datos(), cambio.relacionDeclarada()));
			if (repositorio.abierta(u, (String) datos.get("dni")).filter(r -> !r.id().equals(id)).isPresent()) {
				throw new ExcepcionNegocio(HttpStatus.CONFLICT, "SOLICITUD_ABIERTA_DUPLICADA",
						"Ya hay otra solicitud abierta de tu familia con ese dato.");
			}
			transicionar(u, id, cambio.versionEsperada(), json.writeValueAsString(datos));
			auditar(u, id, AccionAuditoria.SOLICITUD_DEPORTISTA_CORREGIDA, origen);
			return propia(u, id);
		});
	}

	@Transactional
	public void cancelar(UsuarioAutenticado u, UUID id, long version, DatosSolicitud origen) {
		exigirDisponible(u);
		conBloqueo(u, () -> {
			exigirAbierta(u, id, version);
			transicionar(u, id, version, null);
			auditar(u, id, AccionAuditoria.SOLICITUD_DEPORTISTA_CANCELADA, origen);
			return null;
		});
	}

	private SolicitudDetalle propia(UsuarioAutenticado u, UUID id) {
		return repositorio.detalle(u, id).orElseThrow(SolicitudesFamiliaService::noEncontrada);
	}

	private void exigirAbierta(UsuarioAutenticado u, UUID id, long version) {
		var previa = propia(u, id);
		if (!previa.version().equals(Long.toString(version))) {
			throw PerfilPropioService.edicionDesactualizada();
		}
		if (!previa.estado().abierta()) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "ESTADO_INCOMPATIBLE", "La solicitud ya no está abierta.");
		}
	}

	private void transicionar(UsuarioAutenticado u, UUID id, long v, String datos) {
		if (!repositorio.transicionar(u, id, v, datos)) {
			throw PerfilPropioService.edicionDesactualizada();
		}
	}

	private <T> T conBloqueo(UsuarioAutenticado u, Supplier<T> operacion) {
		return proteger(() -> {
			lockTimeout.aplicar();
			if (!repositorio.bloquearFamiliaActiva(u)) {
				throw noEncontrada();
			}
			return operacion.get();
		});
	}

	private static <T> T proteger(Supplier<T> operacion) {
		try {
			return operacion.get();
		} catch (DataAccessException e) {
			String estado = e.getMostSpecificCause() instanceof SQLException s ? s.getSQLState() : null;
			if ("55P03".equals(estado) || "40P01".equals(estado)) {
				throw new ExcepcionNegocio(HttpStatus.CONFLICT, "CONFLICTO_CONCURRENCIA",
						"No se pudo obtener el bloqueo. Intente nuevamente.");
			}
			// PostgreSQL puede incluir datos declarados, incluso DNI, en mensajes y detalles.
			log.warn("Error de persistencia de solicitudes familiares: clase={} sqlState={}", e.getClass().getName(), estado);
			throw new ExcepcionNegocio(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrió un error inesperado.");
		}
	}

	private void exigirDisponible(UsuarioAutenticado u) {
		if (u.rol() != Rol.FAMILIA || u.familiaId() == null) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tiene permisos para esta acción.");
		}
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_SOLICITUDES_DESHABILITADO",
					"Las solicitudes de deportistas todavía no están habilitadas.");
		}
	}

	private static ExcepcionNegocio noEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "SOLICITUD_NO_ENCONTRADA", "No se encontró la solicitud.");
	}

	private void auditar(UsuarioAutenticado u, UUID id, AccionAuditoria accion, DatosSolicitud origen) {
		auditoria.registrar(new EventoAuditoria(u.escuelaId(), u.id(), accion, "SOLICITUD_DEPORTISTA", id, Map.of(), origen));
	}

	private static String huella(String canonico) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(("solicitud-deportista/v1\n" + canonico).getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
