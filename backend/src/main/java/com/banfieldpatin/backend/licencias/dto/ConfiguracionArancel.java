package com.banfieldpatin.backend.licencias.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Importe de un arancel (U22-7a), en pesos con hasta dos decimales, mayor que cero. {@code versionEsperada} es {@code null}
 * para configurarlo por primera vez y la versión que ADMIN vio para cambiarlo.
 */
public record ConfiguracionArancel(
		@NotNull @Pattern(regexp = "(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?") String importe,
		@Pattern(regexp = "0|[1-9][0-9]{0,17}") String versionEsperada) {
}
