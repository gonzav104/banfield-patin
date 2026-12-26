package com.banfieldpatin.backend.lbf.dto;

import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

/** La versión es la que ADMIN observó: si otra persona activó o retiró una plantilla mientras tanto, no se cambia nada. */
public record VigenciaPlantillaSolicitud(
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada; 0 si nunca se activó ninguna")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
