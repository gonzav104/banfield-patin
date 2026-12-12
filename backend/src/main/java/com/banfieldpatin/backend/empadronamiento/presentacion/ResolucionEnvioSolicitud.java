package com.banfieldpatin.backend.empadronamiento.presentacion;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cómo terminó un envío, según lo que ADMIN vio en el formulario o verificó después. */
public record ResolucionEnvioSolicitud(@NotNull Resultado resultado,
		@NotNull @Pattern(regexp = "[0-9]{1,18}") String versionEsperada, @Size(max = 500) String observacion) {

	public enum Resultado {
		CONFIRMADO, INCIERTO, ANULADO
	}
}
