package com.banfieldpatin.backend.familias.solicitudes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.bd.ConexionesResolucionAdmin;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.familias.perfil.ReglasAutoservicioTutores;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.Alcance;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.CoincidenciaAdulto;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.Detalle;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.DetalleAdulto;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.ResultadoAdulto;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.VersionPresente;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.Resultado;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Accion;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Entrada;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.IdentidadSolicitada;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.validation.Validator;

/**
 * ADMIN review of family corrections (U21-BIS C5-3 athletes, C5-4 verified adults). A database function applies the change,
 * resolves the request, returns an approved DNI to review and audits field names in one transaction. Matches with other
 * athletes or adults exist only here.
 */
@Service
public class ResolucionCorreccionService {
	private final SolicitudesAdminRepository repositorio;
	private final SolicitudesCorreccionesPropiedades propiedades;
	private final ConexionesResolucionAdmin conexiones;
	private final LockTimeoutVinculos lockTimeout;
	private final TransactionTemplate escritura;
	private final ReglasAutoservicioTutores reglas;
	private final Validator validator;

	ResolucionCorreccionService(SolicitudesAdminRepository repositorio, SolicitudesCorreccionesPropiedades propiedades,
			ConexionesResolucionAdmin conexiones, LockTimeoutVinculos lockTimeout, PlatformTransactionManager gestor,
			ReglasAutoservicioTutores reglas, Validator validator) {
		this.reglas = reglas;
		this.validator = validator;
		this.repositorio = repositorio;
		this.propiedades = propiedades;
		this.conexiones = conexiones;
		this.lockTimeout = lockTimeout;
		this.escritura = new TransactionTemplate(gestor);
		this.escritura.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Bandeja listar(UsuarioAutenticado admin, UUID familia, Estado estado, Pageable pagina, Tipo tipo) {
		exigirDisponible(admin);
		return SolicitudesFamiliaService.proteger(() -> repositorio.listar(admin.escuelaId(), familia, estado, pagina, tipo));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Detalle consultar(UsuarioAutenticado admin, UUID id) {
		exigirDisponible(admin);
		return SolicitudesFamiliaService.proteger(() -> {
			var detalle = repositorio.consultarCorreccion(admin.escuelaId(), id)
					.orElseThrow(() -> error("SOLICITUD_NO_ENCONTRADA"));
			if (detalle.identidad() == null) {
				return detalle;
			}
			var propuesta = detalle.identidad().propuesta();
			return detalle.conCoincidencias(repositorio.coincidenciasCorreccion(admin.escuelaId(), detalle.deportistaId(),
					propuesta.dni(), propuesta.cuil()));
		});
	}

	public Resultado resolver(UsuarioAutenticado admin, UUID id, Entrada orden) {
		exigirDisponible(admin);
		exigirCuerpo(orden, "versionDeportistaEsperada", orden.versionDeportistaEsperada());
		if (orden.accion() == Accion.APROBAR) {
			exigirNacimientoValido(admin, id, orden);
		}
		return ResolucionResponsabilidadService.enConexionDedicada(conexiones, escritura,
				repositorio::conexionDeCorreccionesAutorizada, () -> {
					lockTimeout.aplicar();
					var r = repositorio.resolverCorreccion(admin.escuelaId(), admin.id(), id, orden);
					if (!"OK".equals(r.codigo())) {
						throw error(r.codigo());
					}
					return new Resultado(id, r.estado(), Long.toString(r.version()), r.deportistaId(),
							r.versionDeportista() == null ? null : Long.toString(r.versionDeportista()), r.campos(),
							r.documentos());
				});
	}

	/**
	 * A request sent before the rule existed can still hold an impossible date. The proposal only changes along with the request
	 * version, so the one read here is the one approved; any other version is left to the database function, which refuses it.
	 */
	private void exigirNacimientoValido(UsuarioAutenticado admin, UUID id, Entrada orden) {
		boolean invalido = SolicitudesFamiliaService.proteger(() -> repositorio.consultarCorreccion(admin.escuelaId(), id))
				.filter(d -> d.identidad() != null && d.solicitud().estado() == Estado.PENDIENTE
						&& d.solicitud().version().equals(Long.toString(orden.versionEsperada())))
				.map(d -> d.identidad().propuesta().fechaNacimiento())
				.filter(fecha -> !validator.validateValue(IdentidadSolicitada.class, "fechaNacimiento", fecha).isEmpty()).isPresent();
		if (invalido) {
			throw nacimientoInvalido();
		}
	}

	static ExcepcionNegocio nacimientoInvalido() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "FECHA_NACIMIENTO_INVALIDA",
				"La fecha de nacimiento propuesta no es válida: tiene que ser desde 1900 y anterior a hoy.");
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public DetalleAdulto consultarAdulto(UsuarioAutenticado admin, UUID id) {
		exigirDisponible(admin);
		return SolicitudesFamiliaService.proteger(() -> {
			var detalle = repositorio.consultarCorreccionAdulto(admin.escuelaId(), id)
					.orElseThrow(() -> error("SOLICITUD_NO_ENCONTRADA"));
			return detalle.conCoincidencias(coincidencias(admin.escuelaId(), detalle));
		});
	}

	public ResultadoAdulto resolverAdulto(UsuarioAutenticado admin, UUID id, Entrada orden) {
		exigirDisponible(admin);
		exigirCuerpo(orden, "versionTutorEsperada", orden.versionTutorEsperada());
		return ResolucionResponsabilidadService.enConexionDedicada(conexiones, escritura,
				repositorio::conexionDeCorreccionesDeAdultosAutorizada, () -> {
					lockTimeout.aplicar();
					var r = repositorio.resolverCorreccionAdulto(admin.escuelaId(), admin.id(), id, orden);
					if (!"OK".equals(r.codigo())) {
						throw error(r.codigo());
					}
					return new ResultadoAdulto(id, r.estado(), Long.toString(r.version()), r.tutorId(),
							r.versionTutor() == null ? null : Long.toString(r.versionTutor()), r.campos(), r.documentos());
				});
	}

	/**
	 * In the own family, the rule that blocks the approval, applied to the identity that would result; in other families, only
	 * the proposed DNI, which merely informs.
	 */
	private List<CoincidenciaAdulto> coincidencias(UUID escuela, DetalleAdulto detalle) {
		var propuesta = detalle.identidad().propuesta();
		var actual = detalle.identidad().actual();
		UUID familia = detalle.solicitud().familiaId();
		var resultado = new ArrayList<>(reglas
				.parecidosEnLaFamilia(escuela, familia, detalle.tutorId(),
						propuesta.nombre() == null ? actual.nombre() : propuesta.nombre(),
						propuesta.apellido() == null ? actual.apellido() : propuesta.apellido(),
						propuesta.dni() == null ? actual.dni() : propuesta.dni())
				.stream().map(p -> new CoincidenciaAdulto(Alcance.FAMILIA, p.tutorId(), familia,
						detalle.solicitud().familiaNombre(), p.nombre(), p.apellido()))
				.toList());
		resultado.addAll(repositorio.coincidenciasEnOtrasFamilias(escuela, familia, propuesta.dni()));
		return resultado;
	}

	/** Approving and rejecting are confirmed explicitly; only approving carries the corrected record's revision. */
	private static void exigirCuerpo(Entrada orden, String campo, VersionPresente version) {
		boolean aprobar = orden.accion() == Accion.APROBAR;
		var confirmado = orden.confirmado();
		if (orden.accion() == Accion.OBSERVAR) {
			if (confirmado != null) {
				throw invalido("confirmado", "No se admite al observar.");
			}
		} else if (confirmado == null || !Boolean.TRUE.equals(confirmado.valor())) {
			throw invalido("confirmado", "Confirmá la operación.");
		}
		if (aprobar ? version == null || version.valor() == null : version != null) {
			throw invalido(campo,
					aprobar ? "Es obligatoria al aprobar." : "Solo se admite al aprobar.");
		}
	}

	private static ExcepcionNegocio invalido(String campo, String mensaje) {
		return new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos inválidos en la solicitud.",
				List.of(new DetalleError(campo, mensaje)));
	}

	private void exigirDisponible(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new AccessDeniedException("Acceso denegado");
		}
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_CORRECCIONES_DESHABILITADO",
					"Las solicitudes de corrección todavía no están habilitadas.");
		}
	}

	private static ExcepcionNegocio error(String codigo) {
		return switch (codigo) {
			case "DNI_DUPLICADO" -> DeportistaAdminService.dniDuplicado();
			case "DNI_RESERVADO_POR_INACTIVO" -> DeportistaAdminService.dniReservadoPorInactivo();
			case "CUIL_DUPLICADO" -> DeportistaAdminService.cuilDuplicado();
			case "VINCULO_NO_ACTIVO" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"La familia ya no tiene un vínculo activo con ese deportista.");
			case "ADULTO_NO_ELEGIBLE" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"El adulto ya no cumple las condiciones para aprobar la corrección.");
			case "TUTOR_DUPLICADO" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"Otro adulto activo de la familia parece ser la misma persona.");
			case "FAMILIA_INACTIVA" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo, "La familia está inactiva.");
			default -> ResolucionResponsabilidadService.error(codigo);
		};
	}
}
