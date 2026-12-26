package com.banfieldpatin.backend.lbf;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Plantillas de la lista de buena fe (banfield.lista-buena-fe.plantillas.*).
 *
 * <p>{@code habilitado}: con {@code false} (valor por defecto) toda la API de plantillas, también las lecturas, responde 503
 * {@code PLANTILLAS_DESHABILITADAS} antes de tocar la base o leer el archivo. No se habilita sin V46 y {@code autorizar-runtime-u10bis.sql}
 * aplicados, ni sin la carga documental, que aporta el antivirus.
 */
@ConfigurationProperties("banfield.lista-buena-fe.plantillas")
public record PlantillasPropiedades(@DefaultValue("false") boolean habilitado) {
}
