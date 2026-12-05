package com.banfieldpatin.backend.familias.portal.contacto;

import com.banfieldpatin.backend.deportistas.dto.DatosDeportista;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Full replacement of the contact and address of an own athlete: a blank or omitted field is cleared. Closed body: any
 * other property (identity, federation email, family) is rejected.
 */
public record ContactoActualizacion(
		@Size(max = 180) @Pattern(regexp = SIN_CONTROL) String domicilio,
		@Size(max = 250) @Pattern(regexp = SIN_CONTROL) String otrosDatosDomicilio,
		@Size(max = 100) @Pattern(regexp = SIN_CONTROL) String localidad,
		@Size(max = 100) @Pattern(regexp = SIN_CONTROL) String partido,
		@Size(max = 15) @Pattern(regexp = SIN_CONTROL) String codigoPostal,
		@Size(max = 40) @Pattern(regexp = SIN_CONTROL) String telefonoContacto,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Observed athlete revision, non-negative decimal within BIGINT")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	/** Shared with the correction requests (C5-2), which propose the same contact data. */
	public static final String SIN_CONTROL = "[^\\p{Cc}]*";

	public ContactoActualizacion {
		domicilio = DatosDeportista.opcional(domicilio);
		otrosDatosDomicilio = DatosDeportista.opcional(otrosDatosDomicilio);
		localidad = DatosDeportista.opcional(localidad);
		partido = DatosDeportista.opcional(partido);
		codigoPostal = DatosDeportista.opcional(codigoPostal);
		telefonoContacto = DatosDeportista.opcional(telefonoContacto);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String nombre, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}

	@Override
	public String toString() {
		return "ContactoActualizacion[***]";
	}
}
