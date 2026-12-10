package com.banfieldpatin.backend.licencias.dto;

import com.banfieldpatin.backend.licencias.AccionLicencia;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Pedido de transición de estado. {@code versionEsperada} es la versión decimal (cadena) que ADMIN vio; {@code observacion}
 * es opcional salvo en {@code OBSERVAR} y se guarda recortada, sin caracteres de control.
 */
public record TransicionLicencia(@NotNull AccionLicencia accion,
		@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada, @Size(max = 500) String observacion) {
}
