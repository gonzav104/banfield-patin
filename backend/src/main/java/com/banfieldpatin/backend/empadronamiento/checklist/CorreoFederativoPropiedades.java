package com.banfieldpatin.backend.empadronamiento.checklist;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Correo institucional del club para el formulario federativo (banfield.federacion.correo-institucional,
 * {@code FEDERACION_CORREO_INSTITUCIONAL}). Está separado del correo de autenticación ({@code usuario.email}) y del
 * {@code deportista.email_federativo}, que se conserva por compatibilidad. El valor real se configura en el entorno, nunca en el
 * repositorio; sin configurar, el requisito {@code CORREO_FEDERATIVO} del checklist no se cumple. Solo se expone a
 * ADMIN, en la preparación asistida del formulario (U22-8), que lo necesita para cargarlo.
 */
@ConfigurationProperties("banfield.federacion")
public record CorreoFederativoPropiedades(@DefaultValue("") String correoInstitucional) {

	public CorreoFederativoPropiedades {
		correoInstitucional = correoInstitucional == null ? "" : correoInstitucional.strip();
		if (!correoInstitucional.isEmpty()
				&& (correoInstitucional.length() > 254 || !correoInstitucional.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))) {
			throw new IllegalStateException("banfield.federacion.correo-institucional no es un correo válido");
		}
	}

	/** Nunca incluye el correo. */
	@Override
	public String toString() {
		return "CorreoFederativoPropiedades[configurado=" + configurado() + "]";
	}

	boolean configurado() {
		return !correoInstitucional.isEmpty();
	}
}
