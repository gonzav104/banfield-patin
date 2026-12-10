package com.banfieldpatin.backend.licencias.dto;

import com.banfieldpatin.backend.licencias.TipoLicencia;

import jakarta.validation.constraints.NotNull;

/** Tipo de licencia que definió el entrenador; ADMIN la registra. */
public record AltaLicencia(@NotNull TipoLicencia tipo) {
}
