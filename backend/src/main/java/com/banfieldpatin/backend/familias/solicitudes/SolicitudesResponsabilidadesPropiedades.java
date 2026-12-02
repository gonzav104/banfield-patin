package com.banfieldpatin.backend.familias.solicitudes;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("banfield.autoservicio.responsabilidades")
public record SolicitudesResponsabilidadesPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("5") int topeAbiertas, @DefaultValue("100") int topeClaves,
		@DefaultValue("30") int proteccionIdempotenteDias) {
	public SolicitudesResponsabilidadesPropiedades {
		if (topeAbiertas < 1 || topeAbiertas > 100 || topeClaves < 1 || topeClaves > 1000
				|| proteccionIdempotenteDias < 1 || proteccionIdempotenteDias > 365) {
			throw new IllegalArgumentException("Límites de solicitudes de responsabilidad inválidos");
		}
	}
}
