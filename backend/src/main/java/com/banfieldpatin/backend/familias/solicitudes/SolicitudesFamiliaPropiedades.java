package com.banfieldpatin.backend.familias.solicitudes;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("banfield.autoservicio.solicitudes")
public record SolicitudesFamiliaPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("5") int topeAbiertas,
		@DefaultValue("100") int topeClavesProtegidas, @DefaultValue("30") int proteccionIdempotenteDias) {
	public SolicitudesFamiliaPropiedades {
		if (topeAbiertas < 1) {
			throw new IllegalArgumentException("El tope de solicitudes abiertas debe ser positivo");
		}
		if (topeClavesProtegidas < 1 || proteccionIdempotenteDias < 1) {
			throw new IllegalArgumentException("El tope de claves y los días de protección deben ser positivos");
		}
	}
}
