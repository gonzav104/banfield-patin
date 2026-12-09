package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.DocumentoIdentidad;
import com.banfieldpatin.backend.familias.perfil.PerfilPropioService;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/**
 * Family requests to correct an athlete's identity or contact (U21-BIS C5-2) or a verified adult's identity (C5-4). A
 * request only records what the family declares: nothing is compared with the person, with other documents or with other
 * families, so the answer and the path are the same whatever is proposed. Every mutation is serialized on the family row by
 * the database functions. Audit and errors carry no values.
 */
@Service
@EnableConfigurationProperties(SolicitudesCorreccionesPropiedades.class)
public class SolicitudesCorreccionesService {

	private static final String RECURSO = "SOLICITUD_CORRECCION";

	private final SolicitudesCorreccionesRepository repositorio;
	private final SolicitudesCorreccionesPropiedades propiedades;
	private final LockTimeoutVinculos lockTimeout;
	private final AuditoriaService auditoria;
	private final JsonMapper json;

	SolicitudesCorreccionesService(SolicitudesCorreccionesRepository repositorio, SolicitudesCorreccionesPropiedades propiedades,
			LockTimeoutVinculos lockTimeout, AuditoriaService auditoria, JsonMapper json) {
		this.repositorio = repositorio;
		this.propiedades = propiedades;
		this.lockTimeout = lockTimeout;
		this.auditoria = auditoria;
		this.json = json;
	}

	public record AltaHttp(int codigo, ResultadoAlta respuesta) { }

	@Transactional(readOnly = true)
	public Pagina<Resumen> listar(UsuarioAutenticado u, Pageable pagina) {
		exigirDisponible(u);
		return SolicitudesFamiliaService.proteger(() -> repositorio.listar(u, pagina));
	}

	@Transactional(readOnly = true)
	public Detalle consultar(UsuarioAutenticado u, UUID id) {
		exigirDisponible(u);
		return SolicitudesFamiliaService.proteger(() -> propia(u, id));
	}

	@Transactional
	public AltaHttp crear(UsuarioAutenticado u, UUID clave, Alta alta, DatosSolicitud origen) {
		return mutar(u, () -> {
			boolean adulto = alta.tipo() == Tipo.CORRECCION_IDENTIDAD_ADULTO;
			UUID destino = adulto ? alta.tutorId() : alta.deportistaId();
			String datos = json.writeValueAsString(normalizados(alta.identidad(), alta.contacto(), adulto));
			String huella = huella(destino + "\n" + alta.tipo().name() + "\n" + datos);
			var r = adulto ? repositorio.crearDeAdulto(u, clave, destino, datos, huella, propiedades)
					: repositorio.crear(u, clave, destino, alta.tipo(), datos, huella, propiedades);
			return switch (r.codigo()) {
				case "CREADA" -> {
					auditar(u, r.id(), AccionAuditoria.SOLICITUD_CORRECCION_CREADA, origen);
					yield new AltaHttp(r.http(), new ResultadoAlta(r.id(), r.estado()));
				}
				case "REPLAY", "EXISTENTE" -> new AltaHttp(r.http(), new ResultadoAlta(r.id(), r.estado()));
				default -> throw error(r.codigo(), adulto);
			};
		});
	}

	@Transactional
	public Detalle corregir(UsuarioAutenticado u, UUID id, Cambio cambio, DatosSolicitud origen) {
		return mutar(u, () -> {
			boolean adulto = repositorio.esDeAdulto(u, id);
			// An adult request only takes the adult's data; anything else keeps its own type and the function refuses it.
			Tipo tipo = adulto && cambio.identidad() != null && cambio.identidad().isDeAdulto()
					? Tipo.CORRECCION_IDENTIDAD_ADULTO : cambio.tipo();
			String datos = json.writeValueAsString(
					normalizados(cambio.identidad(), cambio.contacto(), tipo == Tipo.CORRECCION_IDENTIDAD_ADULTO));
			exigirExito(repositorio.transicionar(u, id, cambio.versionEsperada(), tipo, datos, adulto));
			auditar(u, id, AccionAuditoria.SOLICITUD_CORRECCION_CORREGIDA, origen);
			return propia(u, id);
		});
	}

	@Transactional
	public void cancelar(UsuarioAutenticado u, UUID id, long version, DatosSolicitud origen) {
		mutar(u, () -> {
			exigirExito(repositorio.transicionar(u, id, version, null, null, repositorio.esDeAdulto(u, id)));
			auditar(u, id, AccionAuditoria.SOLICITUD_CORRECCION_CANCELADA, origen);
			return null;
		});
	}

	private <T> T mutar(UsuarioAutenticado u, Supplier<T> operacion) {
		exigirDisponible(u);
		return SolicitudesFamiliaService.proteger(() -> {
			lockTimeout.aplicar();
			return operacion.get();
		});
	}

	private Detalle propia(UsuarioAutenticado u, UUID id) {
		return repositorio.detalle(u, id).orElseThrow(() -> error("SOLICITUD_NO_ENCONTRADA", false));
	}

	private void exigirDisponible(UsuarioAutenticado u) {
		if (u.rol() != Rol.FAMILIA || u.familiaId() == null) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tiene permisos para esta acción.");
		}
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_CORRECCIONES_DESHABILITADO",
					"Las solicitudes de corrección todavía no están habilitadas.");
		}
	}

	private static void exigirExito(String codigo) {
		if (!"OK".equals(codigo)) {
			throw error(codigo, false);
		}
	}

	private static ExcepcionNegocio error(String codigo, boolean adulto) {
		return switch (codigo) {
			case "SOLICITUD_NO_ENCONTRADA" -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, codigo, "No se encontró la solicitud.");
			case "SOLICITUD_INVALIDA" -> new ExcepcionNegocio(HttpStatus.BAD_REQUEST, codigo, "La solicitud no es válida.");
			case "EDICION_DESACTUALIZADA" -> PerfilPropioService.edicionDesactualizada();
			case "OPERACION_NO_REPETIBLE" -> conflicto(codigo, "Ese envío ya se usó con otros datos.");
			case "SOLICITUD_ABIERTA_DUPLICADA" -> conflicto(codigo,
					"Ya hay una solicitud abierta de ese tipo para " + (adulto ? "esa persona." : "ese deportista."));
			case "TOPE_SOLICITUDES_ALCANZADO" -> conflicto(codigo, "Tu familia alcanzó el máximo de solicitudes abiertas.");
			case "ESTADO_INCOMPATIBLE" -> conflicto(codigo, "La solicitud ya no está abierta.");
			case "TOPE_CLAVES_IDEMPOTENTES_ALCANZADO" -> new ExcepcionNegocio(HttpStatus.TOO_MANY_REQUESTS, codigo,
					"Se alcanzó el límite de claves protegidas. Se puede reenviar una operación con su clave vigente.");
			default -> new ExcepcionNegocio(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrió un error inesperado.");
		};
	}

	private static ExcepcionNegocio conflicto(String codigo, String mensaje) {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, codigo, mensaje);
	}

	private void auditar(UsuarioAutenticado u, UUID id, AccionAuditoria accion, DatosSolicitud origen) {
		auditoria.registrar(new EventoAuditoria(u.escuelaId(), u.id(), accion, RECURSO, id, Map.of(), origen));
	}

	/** Column names in a fixed order, normalized like the person's own data, so a fingerprint never depends on the format. */
	private static Map<String, Object> normalizados(IdentidadSolicitada i, Contacto c, boolean adulto) {
		var r = new LinkedHashMap<String, Object>();
		if (i != null) {
			r.put("nombre", i.nombre());
			r.put("apellido", i.apellido());
			r.put("dni", DocumentoIdentidad.normalizarDni(i.dni()));
			if (!adulto) {
				r.put("cuil", DocumentoIdentidad.normalizarCuil(i.cuil()));
				r.put("fecha_nacimiento", i.fechaNacimiento() == null ? null : i.fechaNacimiento().toString());
			}
		} else {
			r.put("domicilio", c.domicilio());
			r.put("otros_datos_domicilio", c.otrosDatosDomicilio());
			r.put("localidad", c.localidad());
			r.put("partido", c.partido());
			r.put("codigo_postal", c.codigoPostal());
			r.put("telefono_contacto", c.telefonoContacto());
		}
		return r;
	}

	private static String huella(String canonico) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(("solicitud-correccion/v1\n" + canonico).getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
