package com.banfieldpatin.backend.lbf.dto;

import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

/** La revisión es la de la vista previa que ADMIN miró: si cambió algún dato, no se confirma. */
public record ConfirmarListaSolicitud(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Pattern(regexp = "[0-9a-f]{64}")
		@JsonDeserialize(using = Cadena.class) String revision) {

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
