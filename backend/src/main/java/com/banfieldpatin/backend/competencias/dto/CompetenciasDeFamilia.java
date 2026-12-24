package com.banfieldpatin.backend.competencias.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/** Página de competencias de la familia; con el módulo apagado, {@code habilitado=false} y ningún dato. */
public record CompetenciasDeFamilia(boolean habilitado, List<CompetenciaDeFamilia> contenido, int pagina, int tamanio,
		long totalElementos,
		@JsonInclude(JsonInclude.Include.NON_NULL) @Schema(description = "Cantidades de todas las competencias visibles, con o sin filtro; ausente con el módulo apagado") ResumenCompetenciasFamilia resumen) {
}
