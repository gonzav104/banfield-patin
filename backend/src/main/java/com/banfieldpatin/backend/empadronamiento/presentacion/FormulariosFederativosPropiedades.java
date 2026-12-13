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
		return reemplazado(tramite) ? propio(tramite) : delPerfil;
	}

	/** Hay un formulario de prueba configurado en lugar del oficial: se muestra y queda auditado. */
	boolean reemplazado(TramiteFederativo tramite) {
		return !propio(tramite).isEmpty();
	}

	static String enlace(String id) {
		return "https://docs.google.com/forms/d/e/" + id + "/viewform";
	}

	private String propio(TramiteFederativo tramite) {
		return tramite == TramiteFederativo.EMPADRONAMIENTO ? empadronamientoId : aptoId;
	}

	private static String validado(String id) {
		String limpio = id == null ? "" : id.strip();
		if (!limpio.isEmpty() && !limpio.matches("[A-Za-z0-9_-]{20,100}")) {
			throw new IllegalStateException("Identificador de formulario federativo no válido");
		}
		return limpio;
	}
}
