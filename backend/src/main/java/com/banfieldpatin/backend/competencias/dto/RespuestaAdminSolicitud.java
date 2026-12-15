package com.banfieldpatin.backend.competencias.dto;

import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Respuesta que ADMIN registra o corrige por un convocado: observación obligatoria y versión observada (S4). */
public record RespuestaAdminSolicitud(
		@NotNull @JsonDeserialize(using = LecturaEstricta.Respuesta.class) RespuestaFamilia respuesta,
		@NotBlank @Size(max = 500) @Pattern(regexp = TextoCompetencia.PARRAFO)
		@JsonDeserialize(using = Cadena.class) String observacion,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada, decimal no negativa dentro de BIGINT")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	public RespuestaAdminSolicitud {
		observacion = TextoCompetencia.recortar(observacion);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
