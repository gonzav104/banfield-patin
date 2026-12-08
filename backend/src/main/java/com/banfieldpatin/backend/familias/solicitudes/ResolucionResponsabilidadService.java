package com.banfieldpatin.backend.familias.solicitudes;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessException;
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
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.familias.perfil.PerfilPropioService;
import com.banfieldpatin.backend.familias.responsables.ResponsablesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.*;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

@Service
public class ResolucionResponsabilidadService {
	private final SolicitudesAdminRepository repositorio;
	private final SolicitudesResponsabilidadesPropiedades c4;
	private final ResponsablesPropiedades alta;
	private final ConexionesResolucionAdmin conexiones;
	private final LockTimeoutVinculos lockTimeout;
	private final TransactionTemplate lectura;
	private final TransactionTemplate escritura;

	ResolucionResponsabilidadService(SolicitudesAdminRepository repositorio, SolicitudesResponsabilidadesPropiedades c4,
			ResponsablesPropiedades alta, ConexionesResolucionAdmin conexiones, LockTimeoutVinculos lockTimeout,
			PlatformTransactionManager gestor) {
		this.repositorio = repositorio;
		this.c4 = c4;
		this.alta = alta;
		this.conexiones = conexiones;
		this.lockTimeout = lockTimeout;
		this.lectura = new TransactionTemplate(gestor);
		this.lectura.setReadOnly(true);
		this.escritura = new TransactionTemplate(gestor);
		this.escritura.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	public Optional<Tipo> tipo(UsuarioAutenticado admin, UUID id) {
		exigirAdmin(admin);
		return SolicitudesFamiliaService.proteger(() -> repositorio.tipo(admin.escuelaId(), id));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Bandeja listar(UsuarioAutenticado admin, UUID familia, Estado estado, Pageable pagina) {
		exigirDisponible(admin);
		return SolicitudesFamiliaService.proteger(
				() -> repositorio.listar(admin.escuelaId(), familia, estado, pagina, Tipo.RESPONSABILIDAD));
	}

	public Detalle consultar(UsuarioAutenticado admin, UUID id) {
		exigirDisponible(admin);
		var detalle = dedicada(lectura, () -> repositorio.consultarResponsabilidad(admin.escuelaId(), admin.id(), id)
				.orElseThrow(() -> error("SOLICITUD_NO_ENCONTRADA")));
		// Outside the dedicated connection on purpose: names need no new privilege there.
		return detalle.conReferencias(SolicitudesFamiliaService.proteger(() -> repositorio
				.referenciasResponsabilidad(admin.escuelaId(), detalle.solicitud().familiaId(), detalle.tutorId(),
						detalle.deportistaId())
				.orElse(null)));
	}

	public Resultado resolver(UsuarioAutenticado admin, UUID id, Entrada orden) {
		exigirDisponible(admin);
		if (orden.accion() == Accion.CONFIRMAR && !alta.altaHabilitada()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "ALTA_RESPONSABLES_DESHABILITADA",
					"El alta de responsables no está habilitada.");
		}
		return dedicada(escritura, () -> {
			lockTimeout.aplicar();
			var r = repositorio.resolverResponsabilidad(admin.escuelaId(), admin.id(), id, orden);
			if (!"OK".equals(r.codigo())) {
				throw error(r.codigo());
			}
			return new Resultado(id, r.estado(), Long.toString(r.version()), r.vigenciaId());
		});
	}

	private <T> T dedicada(TransactionTemplate transaccion, Supplier<T> operacion) {
		return enConexionDedicada(conexiones, transaccion, repositorio::conexionDeResponsabilidadesAutorizada, operacion);
	}

	/** Transacción en la conexión de resolución, verificada antes de operar. La comparten C4 y las correcciones. */
	static <T> T enConexionDedicada(ConexionesResolucionAdmin conexiones, TransactionTemplate transaccion,
			BooleanSupplier autorizada, Supplier<T> operacion) {
		return conexiones.resolver(() -> transaccion.execute(tx -> SolicitudesFamiliaService.proteger(() -> {
			try {
				if (!autorizada.getAsBoolean()) {
					throw ConexionesResolucionAdmin.noDisponible();
				}
				return operacion.get();
			} catch (DataAccessException e) {
				if (e.getMostSpecificCause() instanceof SQLException sql) {
					if ("42501".equals(sql.getSQLState()) || "42883".equals(sql.getSQLState())) {
						throw ConexionesResolucionAdmin.noDisponible();
					}
					if ("40001".equals(sql.getSQLState())) {
						throw error("CONFLICTO_CONCURRENCIA");
					}
				}
				throw e;
			}
		})));
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new AccessDeniedException("Acceso denegado");
		}
	}

	private void exigirDisponible(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		if (!c4.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO",
					"Las solicitudes de responsabilidad todavía no están habilitadas.");
		}
	}

	static ExcepcionNegocio error(String codigo) {
		return switch (codigo) {
			case "EDICION_DESACTUALIZADA" -> PerfilPropioService.edicionDesactualizada();
			case "SOLICITUD_NO_ENCONTRADA" -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, codigo, "No se encontró la solicitud.");
			case "SOLICITUD_INVALIDA" -> new ExcepcionNegocio(HttpStatus.BAD_REQUEST, codigo, "Solicitud inválida.");
			case "ESTADO_INCOMPATIBLE" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo, "La solicitud no está pendiente de resolución.");
			case "RESPONSABILIDAD_NO_ELEGIBLE" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"La solicitud ya no cumple las condiciones de confirmación.");
			case "RESPONSABILIDAD_YA_VIGENTE" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"Ya existe una responsabilidad vigente para ese adulto y deportista.");
			case "CONFLICTO_CONCURRENCIA" -> new ExcepcionNegocio(HttpStatus.CONFLICT, codigo,
					"No se pudo resolver la solicitud por un conflicto de concurrencia.");
			default -> new ExcepcionNegocio(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrió un error inesperado.");
		};
	}
}
