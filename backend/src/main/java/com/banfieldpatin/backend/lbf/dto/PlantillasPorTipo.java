package com.banfieldpatin.backend.lbf.dto;

import java.util.List;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

import io.swagger.v3.oas.annotations.media.Schema;

/** Plantillas de una temporada para un tipo de competencia, de la más nueva a la más vieja. */
public record PlantillasPorTipo(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) TipoCompetencia tipo,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED,
				description = "Cambia con cada activación o retiro; se envía como versionEsperada") String version,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlantillaRespuesta> revisiones,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) PlantillaEnUso enUso,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Activaciones y retiros, del último al primero") List<EventoPlantilla> historial) {
}
