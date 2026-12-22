package com.banfieldpatin.backend.familias.solicitudes;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** The inbox of every enabled request type at once ({@code tipo=TODAS}): one paged query over the school of the session. */
@Service
public class BandejaUnificadaService {

	private final SolicitudesAdminRepository repositorio;
	private final PendientesSolicitudesAdmin pendientes;

	BandejaUnificadaService(SolicitudesAdminRepository repositorio, PendientesSolicitudesAdmin pendientes) {
		this.repositorio = repositorio;
		this.pendientes = pendientes;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Bandeja listar(UsuarioAutenticado admin, UUID familia, Estado estado, Pageable pagina) {
		if (admin.rol() != Rol.ADMIN) {
			throw new AccessDeniedException("Acceso denegado");
		}
		var tipos = pendientes.tiposHabilitados();
		if (tipos.isEmpty()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_SOLICITUDES_DESHABILITADO",
					"El flujo de solicitudes familiares no está habilitado.");
		}
		return SolicitudesFamiliaService.proteger(
				() -> repositorio.listar(admin.escuelaId(), familia, estado, pagina, tipos));
	}
}
