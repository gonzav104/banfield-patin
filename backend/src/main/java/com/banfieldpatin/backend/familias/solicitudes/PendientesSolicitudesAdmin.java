package com.banfieldpatin.backend.familias.solicitudes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;

/**
 * Number of family requests waiting for the club: {@code PENDIENTE} only (an observed one waits for the family), and only of
 * the request types whose module is on, so it matches what the inbox can list and resolve.
 */
@Component
public class PendientesSolicitudesAdmin {

	private final SolicitudesAdminRepository repositorio;
	private final SolicitudesFamiliaPropiedades altas;
	private final SolicitudesResponsabilidadesPropiedades responsabilidades;
	private final SolicitudesCorreccionesPropiedades correcciones;

	PendientesSolicitudesAdmin(SolicitudesAdminRepository repositorio, SolicitudesFamiliaPropiedades altas,
			SolicitudesResponsabilidadesPropiedades responsabilidades, SolicitudesCorreccionesPropiedades correcciones) {
		this.repositorio = repositorio;
		this.altas = altas;
		this.responsabilidades = responsabilidades;
		this.correcciones = correcciones;
	}

	/** {@code null} when every request module is off (and then nothing is queried). The caller authorizes and scopes. */
	public Long contar(UUID escuela) {
		var tipos = tiposHabilitados();
		return tipos.isEmpty() ? null : repositorio.contarPendientes(escuela, tipos);
	}

	/** The types of the modules that are on: what both the counter and the unified inbox cover. */
	List<Tipo> tiposHabilitados() {
		List<Tipo> tipos = new ArrayList<>();
		if (altas.habilitado()) {
			tipos.add(Tipo.ALTA_DEPORTISTA);
		}
		if (responsabilidades.habilitado()) {
			tipos.add(Tipo.RESPONSABILIDAD);
		}
		if (correcciones.habilitado()) {
			tipos.addAll(List.of(Tipo.CORRECCION_IDENTIDAD, Tipo.CORRECCION_CONTACTO, Tipo.CORRECCION_IDENTIDAD_ADULTO));
		}
		return tipos;
	}
}
