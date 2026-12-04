package com.banfieldpatin.backend.familias.portal.contacto;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** U21-BIS C5-1: direct family edits of an athlete's contact and address. Off by default. */
@ConfigurationProperties("banfield.autoservicio.contacto")
public record ContactoPropiedades(@DefaultValue("false") boolean habilitado) {
}
