package com.banfieldpatin.backend.competencias.dto;

import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Respuesta de la familia por un deportista, con la versión observada de la convocatoria. Sin texto libre. */
public record RespuestaSolicitud(
		@NotNull @JsonDeserialize(using = LecturaEstricta.Respuesta.class) RespuestaFamilia respuesta,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada, decimal no negativa dentro de BIGINT")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
