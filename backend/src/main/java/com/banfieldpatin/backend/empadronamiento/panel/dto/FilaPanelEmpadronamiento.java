package com.banfieldpatin.backend.empadronamiento.panel.dto;

import java.util.UUID;

/**
 * Un deportista del padrón interno de la temporada con el estado de su trámite federativo ({@code SIN_TRAMITE} si todavía no
 * se abrió) y su licencia vigente, si la tiene. {@code cambioDeLicenciaEnCurso} indica una licencia en reemplazo pendiente.
 * El DNI viaja enmascarado.
 */
public record FilaPanelEmpadronamiento(UUID deportistaId, String nombre, String apellido, String dniEnmascarado,
		String categoria, String estadoTramite, String licenciaTipo, String licenciaSituacion,
		boolean cambioDeLicenciaEnCurso) {
}
