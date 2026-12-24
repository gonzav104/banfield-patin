package com.banfieldpatin.backend.familias.solicitudes;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.bd.ConexionesResolucionAdmin;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.familias.vinculos.VinculoAdminService;
import com.banfieldpatin.backend.familias.vinculos.dto.VinculoRespuesta;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resolucion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resultado;
import jakarta.validation.Validator;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Coincidencia;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Detalle;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.SolicitudAfin;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

@Service
public class SolicitudesAdminService {
	private final SolicitudesAdminRepository repositorio;
	private final SolicitudesFamiliaPropiedades propiedades;
	private final DeportistaAdminService deportistas;
	private final VinculoAdminService vinculos;
	private final LockTimeoutVinculos lockTimeout;
	private final ConexionesResolucionAdmin conexiones;
	private final TransactionTemplate transaccion;
	private final Validator validator;

	SolicitudesAdminService(SolicitudesAdminRepository repositorio, SolicitudesFamiliaPropiedades propiedades,
			DeportistaAdminService deportistas, VinculoAdminService vinculos, LockTimeoutVinculos lockTimeout,
			ConexionesResolucionAdmin conexiones, PlatformTransactionManager gestor, Validator validator) {
		this.repositorio = repositorio;
		this.propiedades = propiedades;
		this.deportistas = deportistas;
		this.vinculos = vinculos;
		this.lockTimeout = lockTimeout;
		this.conexiones = conexiones;
		this.transaccion = new TransactionTemplate(gestor);
		this.transaccion.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
		this.validator = validator;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Bandeja listar(UsuarioAutenticado admin, UUID familia, Estado estado, Pageable pagina) {
		exigirDisponible(admin);
		return repositorio.listar(admin.escuelaId(), familia, estado, pagina);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Detalle consultar(UsuarioAutenticado admin, UUID id) {
		exigirDisponible(admin);
		var escuela = admin.escuelaId();
		var base = repositorio.detalle(escuela, id).orElseThrow(SolicitudesAdminService::noEncontrada);
		Coincidencia coincidencia = null;
		List<SolicitudAfin> otras = List.of();
		if (base.datos() != null) {
			UUID familia = base.resumen().familiaId();
			String dni = base.datos().dni();
			coincidencia = repositorio.coincidencia(escuela, familia, dni)
					.map(c -> new Coincidencia(c.id(), c.activo(), c.datos(), c.estadoVinculo(),
							repositorio.otrasFamiliasVinculadas(escuela, familia, c.id()))).orElse(null);
			otras = repositorio.otrasSolicitudesAbiertas(escuela, familia, dni);
		}
		return new Detalle(base.resumen(), base.solicitanteId(), base.datos(), base.relacion(), base.motivoCodigo(),
				base.resultadoDeportistaId(), base.resultadoVinculoId(), coincidencia, otras);
	}

	public Resultado resolver(UsuarioAutenticado admin, UUID id, Resolucion orden, DatosSolicitud origen) {
		exigirDisponible(admin);
		return conexiones.resolver(() -> transaccion.execute(estado ->
				SolicitudesFamiliaService.proteger(() -> resolverEnConexionAutorizada(admin, id, orden, origen))));
	}

	private Resultado resolverEnConexionAutorizada(UsuarioAutenticado admin, UUID id, Resolucion orden,
			DatosSolicitud origen) {
		try {
			if (!repositorio.conexionDeResolucionAutorizada()) {
				throw ConexionesResolucionAdmin.noDisponible();
			}
			return resolverBajoBloqueo(admin, id, orden, origen);
		} catch (DataAccessException e) {
			if (e.getMostSpecificCause() instanceof SQLException sql && "42501".equals(sql.getSQLState())) {
				throw ConexionesResolucionAdmin.noDisponible();
			}
			throw e;
		}
	}

	private Resultado resolverBajoBloqueo(UsuarioAutenticado admin, UUID id, Resolucion orden, DatosSolicitud origen) {
		lockTimeout.aplicar();
		UUID escuela = admin.escuelaId();
		if (!repositorio.bloquearParaResolver(escuela, admin.id(), id)) {
			throw noEncontrada();
		}
		var solicitud = repositorio.detalle(escuela, id).orElseThrow(SolicitudesAdminService::noEncontrada);
		long version = orden.versionEsperada();
		if (!solicitud.resumen().version().equals(Long.toString(version))) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		if (solicitud.resumen().estado() != Estado.PENDIENTE || solicitud.datos() == null) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "ESTADO_INCOMPATIBLE", "La solicitud no está pendiente de resolución.");
		}

		UUID familia = solicitud.resumen().familiaId();
		VinculoRespuesta vinculo = switch (orden.accion()) {
			case CREAR_Y_VINCULAR -> {
				if (!validator.validateProperty(solicitud.datos(), "fechaNacimiento").isEmpty()) {
					throw ResolucionCorreccionService.nacimientoInvalido();
				}
				if (!validator.validate(solicitud.datos()).isEmpty()) {
					throw new ExcepcionNegocio(HttpStatus.CONFLICT, "DATOS_INCOMPLETOS", "Revise los datos de la solicitud.");
				}
				var nuevo = deportistas.crear(admin, solicitud.datos(), origen);
				yield vinculos.vincularDesdeSolicitud(admin, familia, nuevo.id(), solicitud.datos().dni(), origen);
			}
			case VINCULAR_EXISTENTE -> vinculos.vincularDesdeSolicitud(admin, familia, orden.deportistaId(),
					solicitud.datos().dni(), origen);
			case OBSERVAR, RECHAZAR -> null;
		};
		Estado estado = switch (orden.accion()) {
			case CREAR_Y_VINCULAR, VINCULAR_EXISTENTE -> Estado.APROBADA;
			case OBSERVAR -> Estado.OBSERVADA;
			case RECHAZAR -> Estado.RECHAZADA;
		};
		UUID vinculoId = vinculo == null ? null : vinculo.vinculoId();
		UUID deportistaId = vinculo == null ? null : vinculo.deportistaId();
		String codigo = orden.motivoCodigo() == null ? null : orden.motivoCodigo().name();
		String detalle = orden.motivoDetalle() == null ? null : orden.motivoDetalle().strip();
		if (!repositorio.resolver(escuela, admin.id(), id, version, estado, codigo, detalle, vinculoId)) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "RESOLUCION_NO_DISPONIBLE", "Revise la solicitud antes de reintentar.");
		}
		return new Resultado(id, estado, Long.toString(version + 1), deportistaId, vinculoId);
	}

	private void exigirDisponible(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new AccessDeniedException("Acceso denegado");
		}
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_SOLICITUDES_DESHABILITADO",
					"El flujo de solicitudes familiares no está habilitado.");
		}
	}

	private static ExcepcionNegocio noEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "SOLICITUD_NO_ENCONTRADA", "No se encontró la solicitud.");
	}
}
