package com.banfieldpatin.backend.competencias.dto;

import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.compartido.web.Pagina;

/**
 * Consolidado de una competencia para ADMIN (RF-17). Totales y filas salen de la misma foto; {@code totales} no depende del
 * filtro. {@code version} es la de la competencia, la que se envía al cerrar.
 */
public record ConsolidadoRespuesta(UUID competenciaId, EstadoCompetencia estado, String version,
		TotalesConvocatoria totales, Pagina<FilaConsolidado> filas) {
}
