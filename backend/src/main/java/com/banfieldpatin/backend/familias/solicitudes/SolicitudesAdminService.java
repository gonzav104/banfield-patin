package com.banfieldpatin.backend.familias.solicitudes;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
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

	SolicitudesAdminService(SolicitudesAdminRepository repositorio, SolicitudesFamiliaPropiedades propiedades) {
		this.repositorio = repositorio;
		this.propiedades = propiedades;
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
				base.resultadoDeportistaId(), coincidencia, otras);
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
