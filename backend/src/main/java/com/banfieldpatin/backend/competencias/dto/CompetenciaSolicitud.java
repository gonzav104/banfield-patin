package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Alta de una competencia. Nace en BORRADOR; la escuela y el autor salen del JWT: cualquier otra propiedad (escuelaId,
 * estado, ...) se rechaza con 400 SOLICITUD_INVALIDA sin eco del valor.
 */
public record CompetenciaSolicitud(
		@NotNull UUID temporadaId,
		@NotBlank @Size(max = 180) @Pattern(regexp = TextoCompetencia.LINEA) @JsonDeserialize(using = Cadena.class) String nombre,
		@NotNull @JsonDeserialize(using = LecturaEstricta.Tipo.class) TipoCompetencia tipo,
		@NotBlank @Size(max = 180) @Pattern(regexp = TextoCompetencia.LINEA) @JsonDeserialize(using = Cadena.class) String lugar,
		@NotNull @JsonDeserialize(using = LecturaEstricta.Fecha.class) LocalDate fecha,
		@Schema(type = "string", format = "date-time", description = "Con desplazamiento; su fecha en America/Argentina/Buenos_Aires no puede ser posterior a fecha")
		@NotNull @JsonDeserialize(using = LecturaEstricta.Instante.class) Instant fechaLimiteConfirmacion,
		@Size(max = 2000) @Pattern(regexp = TextoCompetencia.PARRAFO) @JsonDeserialize(using = Cadena.class) String descripcion) {

	public CompetenciaSolicitud {
		nombre = TextoCompetencia.recortar(nombre);
		lugar = TextoCompetencia.recortar(lugar);
		descripcion = TextoCompetencia.opcional(descripcion);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
