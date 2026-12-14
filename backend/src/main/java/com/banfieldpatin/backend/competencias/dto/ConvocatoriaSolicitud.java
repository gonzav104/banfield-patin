package com.banfieldpatin.backend.competencias.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Deportistas a convocar. Los repetidos cuentan una vez. */
public record ConvocatoriaSolicitud(@NotEmpty @Size(max = 500) List<@NotNull UUID> deportistaIds) {

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
