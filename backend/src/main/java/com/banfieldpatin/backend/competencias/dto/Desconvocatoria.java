package com.banfieldpatin.backend.competencias.dto;

import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Desconvocar: versión observada de la convocatoria y motivo, obligatorio si la competencia ya está publicada. */
public record Desconvocatoria(
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada, decimal no negativa dentro de BIGINT")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada,
		@Size(max = 500) @Pattern(regexp = TextoCompetencia.PARRAFO) @JsonDeserialize(using = Cadena.class) String motivo) {

	public Desconvocatoria {
		motivo = TextoCompetencia.opcional(motivo);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
