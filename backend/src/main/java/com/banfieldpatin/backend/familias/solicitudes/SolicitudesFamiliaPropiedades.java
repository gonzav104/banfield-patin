package com.banfieldpatin.backend.familias.solicitudes;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("banfield.autoservicio.solicitudes")
public record SolicitudesFamiliaPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("5") int topeAbiertas) {
	public SolicitudesFamiliaPropiedades {
		if (topeAbiertas < 1) {
			throw new IllegalArgumentException("El tope de solicitudes abiertas debe ser positivo");
		}
	}
}
