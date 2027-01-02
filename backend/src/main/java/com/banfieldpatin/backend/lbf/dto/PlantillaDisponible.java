package com.banfieldpatin.backend.lbf.dto;

import java.util.UUID;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

import io.swagger.v3.oas.annotations.media.Schema;

/** Una temporada y un tipo de competencia que tienen al menos una plantilla guardada. */
public record PlantillaDisponible(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID temporadaId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) TipoCompetencia tipo) {
}
