package com.banfieldpatin.backend.licencias.transferencias.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Anulación de la marca vigente (U22-7b): CAS por la versión de la marca y motivo obligatorio. */
public record AnulacionTransferencia(@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada,
		@NotBlank @Size(max = 500) String motivo) {

	@Override
	public String toString() {
		return "AnulacionTransferencia[versionEsperada=" + versionEsperada + ", motivo=***]";
	}
}
