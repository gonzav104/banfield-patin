package com.banfieldpatin.backend.familias.solicitudes;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** U21-BIS C5-2: family requests to correct an athlete's identity or contact. Off by default, with its own budget. */
@ConfigurationProperties("banfield.autoservicio.correcciones")
public record SolicitudesCorreccionesPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("5") int topeAbiertas, @DefaultValue("100") int topeClaves,
		@DefaultValue("30") int proteccionIdempotenteDias) {
	public SolicitudesCorreccionesPropiedades {
		if (topeAbiertas < 1 || topeAbiertas > 100 || topeClaves < 1 || topeClaves > 1000
				|| proteccionIdempotenteDias < 1 || proteccionIdempotenteDias > 365) {
			throw new IllegalArgumentException("Límites de solicitudes de corrección inválidos");
		}
	}
}
