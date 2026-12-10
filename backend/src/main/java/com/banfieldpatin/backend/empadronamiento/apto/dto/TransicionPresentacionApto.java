package com.banfieldpatin.backend.empadronamiento.apto.dto;

import com.banfieldpatin.backend.empadronamiento.apto.AccionPresentacionApto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Pedido de transición: {@code versionEsperada} decimal (cadena) que ADMIN vio; {@code observacion} opcional. */
public record TransicionPresentacionApto(@NotNull AccionPresentacionApto accion,
		@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada,
		@Size(max = 500) String observacion) {
}
