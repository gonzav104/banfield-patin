package com.banfieldpatin.backend.lbf.dto;

import java.time.LocalDate;

import com.banfieldpatin.backend.competencias.dto.TextoCompetencia;
import com.banfieldpatin.backend.deportistas.Dni;
import com.banfieldpatin.backend.deportistas.FechaNacimiento;
import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Entrenador o delegado. {@code versionEsperada} 0 es un alta; DNI y nacimiento pueden quedar pendientes. */
public record ResponsableSolicitud(
		@NotBlank @Size(max = 100) @Pattern(regexp = TextoCompetencia.LINEA)
		@JsonDeserialize(using = Cadena.class) String apellido,
		@NotBlank @Size(max = 100) @Pattern(regexp = TextoCompetencia.LINEA)
		@JsonDeserialize(using = Cadena.class) String nombre,
		@Size(max = 20) @Dni @JsonDeserialize(using = Cadena.class) String dni,
		@Past LocalDate fechaNacimiento,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada; 0 si todavía no existe")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	public ResponsableSolicitud {
		apellido = TextoCompetencia.recortar(apellido);
		nombre = TextoCompetencia.recortar(nombre);
		dni = TextoCompetencia.opcional(dni);
		if (fechaNacimiento != null && fechaNacimiento.getYear() < FechaNacimiento.PRIMER_ANIO) {
			throw new IllegalArgumentException("Fecha de nacimiento fuera del rango admitido");
		}
	}

	/** Solo dígitos, como se escribe en la plantilla. */
	public String dniNormalizado() {
		return dni == null ? null : dni.replaceAll("[^0-9]", "");
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "ResponsableSolicitud[versionEsperada=" + versionEsperada + "]";
	}
}
