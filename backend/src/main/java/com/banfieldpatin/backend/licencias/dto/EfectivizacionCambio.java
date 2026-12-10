package com.banfieldpatin.backend.licencias.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Hacer efectivo el cambio: {@code versionEsperada} es la versión de la licencia nueva que ADMIN vio. */
public record EfectivizacionCambio(@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada) {
}
