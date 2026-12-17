package com.banfieldpatin.backend.lbf.dto;

import com.banfieldpatin.backend.competencias.dto.TextoCompetencia;
import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Datos de encabezado que no salen de la competencia. Un texto vacío borra el dato. */
public record CabeceraListaSolicitud(
		@Size(max = 150) @Pattern(regexp = TextoCompetencia.LINEA)
		@JsonDeserialize(using = Cadena.class) String organizador,
		@Size(max = 80) @Pattern(regexp = TextoCompetencia.LINEA)
		@JsonDeserialize(using = Cadena.class) String categoriaEncabezado,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada; 0 si todavía no existe")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada) {

	public CabeceraListaSolicitud {
		organizador = TextoCompetencia.opcional(organizador);
		categoriaEncabezado = TextoCompetencia.opcional(categoriaEncabezado);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
