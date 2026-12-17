package com.banfieldpatin.backend.lbf.dto;

import java.time.OffsetDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/** Versión definitiva de una lista. No expone referencias de almacenamiento ni datos de los participantes. */
public record VersionLista(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int numero,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String revision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int participantes,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime confirmadaEn) {
}
