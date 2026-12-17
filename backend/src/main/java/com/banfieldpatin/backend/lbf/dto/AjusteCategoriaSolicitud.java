package com.banfieldpatin.backend.lbf.dto;

import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.banfieldpatin.backend.lbf.CategoriaCompetencia;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Excepción deportiva. {@code categoria} nula vuelve a la calculada. */
public record AjusteCategoriaSolicitud(CategoriaCompetencia categoria,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada; 0 si nunca hubo un ajuste")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
