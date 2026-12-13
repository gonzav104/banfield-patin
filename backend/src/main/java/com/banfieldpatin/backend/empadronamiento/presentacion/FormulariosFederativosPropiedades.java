package com.banfieldpatin.backend.empadronamiento.presentacion;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Reemplaza el formulario del perfil por otro (una copia de prueba). Vacío: el del perfil. Es el único origen del destino
 * que admite la extensión, así que ningún navegador puede redirigir datos a otro formulario.
 */
@ConfigurationProperties("banfield.federacion.formulario")
public record FormulariosFederativosPropiedades(@DefaultValue("") String empadronamientoId,
		@DefaultValue("") String aptoId) {

	public FormulariosFederativosPropiedades {
		empadronamientoId = validado(empadronamientoId);
		aptoId = validado(aptoId);
	}

	String id(TramiteFederativo tramite, String delPerfil) {
		String propio = tramite == TramiteFederativo.EMPADRONAMIENTO ? empadronamientoId : aptoId;
		return propio.isEmpty() ? delPerfil : propio;
	}

	private static String validado(String id) {
		String limpio = id == null ? "" : id.strip();
		if (!limpio.isEmpty() && !limpio.matches("[A-Za-z0-9_-]{20,100}")) {
			throw new IllegalStateException("Identificador de formulario federativo no válido");
		}
		return limpio;
	}
}
