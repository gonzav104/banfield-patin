package com.banfieldpatin.backend.licencias.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Cancelar una solicitud de cambio de licencia (U22-3b). {@code versionEsperada} es la versión de la solicitud que ADMIN vio;
 * {@code motivo} es obligatorio y se guarda recortado; {@code confirmacion} debe ser {@code true}: la confirmación explícita.
 */
public record CancelacionCambio(@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada,
		@NotBlank @Size(max = 500) String motivo, @NotNull @AssertTrue Boolean confirmacion) {
}
