package com.banfieldpatin.backend.lbf.dto;

import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Una activación o un retiro. El autor queda en la auditoría. */
public record EventoPlantilla(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Tipo evento,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int revision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime ocurridoEn) {

	public enum Tipo {
		ACTIVADA, RETIRADA
	}
}
