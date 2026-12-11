package com.banfieldpatin.backend.empadronamiento.panel.dto;

import java.util.Map;
import java.util.UUID;

import com.banfieldpatin.backend.compartido.web.Pagina;

/**
 * Panel de empadronamiento de una temporada: los conteos por estado del trámite (siempre los cinco estados y
 * {@code SIN_TRAMITE}, con la búsqueda aplicada pero sin el filtro de estado) y la página de deportistas filtrada.
 */
public record PanelEmpadronamiento(UUID temporadaId, Map<String, Long> conteos, Pagina<FilaPanelEmpadronamiento> deportistas) {
}
