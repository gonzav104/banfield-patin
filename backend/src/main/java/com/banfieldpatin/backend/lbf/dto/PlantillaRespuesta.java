package com.banfieldpatin.backend.lbf.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.MapaPlantilla;

import io.swagger.v3.oas.annotations.media.Schema;

/** Una revisión de la plantilla. No expone la referencia de almacenamiento ni el nombre original del archivo. */
public record PlantillaRespuesta(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID temporadaId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) TipoCompetencia tipo,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int revision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long tamanioBytes,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String sha256,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime cargadaEn,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Se generó al menos una prueba de esta revisión") boolean probada,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean vigente,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Dónde se escribe cada dato") MapaPlantilla mapa,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Lo que ADMIN debe mirar antes de activar") List<AvisoPlantilla> avisos) {
}
