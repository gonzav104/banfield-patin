package com.banfieldpatin.backend.empadronamiento.dto;

import com.banfieldpatin.backend.empadronamiento.AccionEmpadronamiento;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Pedido de transición. {@code versionEsperada} es la versión decimal (cadena) que ADMIN vio; {@code observacion} es
 * opcional salvo en {@code REGISTRAR_OBSERVACION} y se guarda recortada, sin caracteres de control.
 */
public record TransicionEmpadronamiento(@NotNull AccionEmpadronamiento accion,
		@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada,
		@Size(max = 500) String observacion) {
}
