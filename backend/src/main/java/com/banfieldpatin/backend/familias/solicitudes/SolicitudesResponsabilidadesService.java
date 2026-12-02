package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudResponsabilidadDtos.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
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
import com.banfieldpatin.backend.familias.perfil.PerfilPropioService;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

@Service
@EnableConfigurationProperties(SolicitudesResponsabilidadesPropiedades.class)
public class SolicitudesResponsabilidadesService {
	private final SolicitudesResponsabilidadesRepository repositorio;
	private final SolicitudesResponsabilidadesPropiedades propiedades;
	private final LockTimeoutVinculos lockTimeout;
	private final AuditoriaService auditoria;

	SolicitudesResponsabilidadesService(SolicitudesResponsabilidadesRepository repositorio,
			SolicitudesResponsabilidadesPropiedades propiedades, LockTimeoutVinculos lockTimeout, AuditoriaService auditoria) {
		this.repositorio = repositorio;
		this.propiedades = propiedades;
		this.lockTimeout = lockTimeout;
		this.auditoria = auditoria;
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
			var r = repositorio.crear(u, clave, alta, huella(alta), propiedades);
			return switch (r.codigo()) {
				case "CREADA" -> {
					auditar(u, r.id(), AccionAuditoria.SOLICITUD_RESPONSABILIDAD_CREADA, origen);
					yield new AltaHttp(r.http(), new ResultadoAlta(r.id(), r.estado()));
				}
				case "REPLAY", "EXISTENTE" -> new AltaHttp(r.http(), new ResultadoAlta(r.id(), r.estado()));
				default -> throw error(r.codigo());
			};
		});
	}

	@Transactional
	public Detalle corregir(UsuarioAutenticado u, UUID id, Correccion cambio, DatosSolicitud origen) {
		return mutar(u, () -> {
			exigirExito(repositorio.transicionar(u, id, cambio.versionEsperada(), cambio.tipoDeclarado()));
			auditar(u, id, AccionAuditoria.SOLICITUD_RESPONSABILIDAD_CORREGIDA, origen);
			return propia(u, id);
		});
	}

	@Transactional
	public void cancelar(UsuarioAutenticado u, UUID id, long version, DatosSolicitud origen) {
		mutar(u, () -> {
			exigirExito(repositorio.transicionar(u, id, version, null));
			auditar(u, id, AccionAuditoria.SOLICITUD_RESPONSABILIDAD_CANCELADA, origen);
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
		return repositorio.detalle(u, id).orElseThrow(() -> error("SOLICITUD_NO_ENCONTRADA"));
	}

	private void exigirDisponible(UsuarioAutenticado u) {
		if (u.rol() != Rol.FAMILIA || u.familiaId() == null) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tiene permisos para esta acción.");
		}
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO",
					"Las solicitudes de responsabilidad todavía no están habilitadas.");
		}
	}

	private static void exigirExito(String codigo) {
		if (!"OK".equals(codigo)) {
			throw error(codigo);
		}
	}

	private static ExcepcionNegocio error(String codigo) {
		return switch (codigo) {
			case "SOLICITUD_NO_ENCONTRADA" -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, codigo, "No se encontró la solicitud.");
			case "EDICION_DESACTUALIZADA" -> PerfilPropioService.edicionDesactualizada();
			case "OPERACION_NO_REPETIBLE" -> conflicto(codigo, "Ese envío ya se usó con otros datos.");
			case "SOLICITUD_ABIERTA_DUPLICADA" -> conflicto(codigo, "Ya hay una solicitud abierta para ese adulto y deportista.");
			case "RESPONSABILIDAD_YA_VIGENTE" -> conflicto(codigo, "Ya existe una responsabilidad vigente para ese adulto y deportista.");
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
		auditoria.registrar(new EventoAuditoria(u.escuelaId(), u.id(), accion, "SOLICITUD_RESPONSABILIDAD", id, Map.of(), origen));
	}

	private static String huella(Alta alta) {
		String canonico = "solicitud-responsabilidad/v1\n" + alta.tutorId() + "\n" + alta.deportistaId() + "\n" + alta.tipoDeclarado().name();
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonico.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
