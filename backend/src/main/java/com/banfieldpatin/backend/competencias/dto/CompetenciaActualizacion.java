package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.revision.RevisionDocumentoSolicitud.Cadena;
import com.banfieldpatin.backend.familias.dto.VersionFamiliaDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Reemplazo completo (PUT) de una competencia en BORRADOR o ABIERTA, con la versión observada ({@code versionEsperada}, cadena
 * decimal). Una descripción ausente queda vacía. El estado no se cambia por acá y
 * {@code motivoCambio} (opcional) solo acompaña a esta escritura en el historial.
 */
public record CompetenciaActualizacion(
		@NotNull UUID temporadaId,
		@NotBlank @Size(max = 180) @Pattern(regexp = TextoCompetencia.LINEA) @JsonDeserialize(using = Cadena.class) String nombre,
		@NotNull @JsonDeserialize(using = LecturaEstricta.Tipo.class) TipoCompetencia tipo,
		@NotBlank @Size(max = 180) @Pattern(regexp = TextoCompetencia.LINEA) @JsonDeserialize(using = Cadena.class) String lugar,
		@NotNull @JsonDeserialize(using = LecturaEstricta.Fecha.class) LocalDate fecha,
		@Schema(type = "string", format = "date-time", description = "Con desplazamiento; su fecha en America/Argentina/Buenos_Aires no puede ser posterior a fecha")
		@NotNull @JsonDeserialize(using = LecturaEstricta.Instante.class) Instant fechaLimiteConfirmacion,
		@Size(max = 2000) @Pattern(regexp = TextoCompetencia.PARRAFO) @JsonDeserialize(using = Cadena.class) String descripcion,
		@Schema(type = "string", pattern = "[0-9]{1,19}", description = "Versión observada, decimal no negativa dentro de BIGINT")
		@NotNull @PositiveOrZero @JsonDeserialize(using = VersionFamiliaDecimal.class) Long versionEsperada,
		@Size(max = 500) @Pattern(regexp = TextoCompetencia.PARRAFO) @JsonDeserialize(using = Cadena.class) String motivoCambio) {

	public CompetenciaActualizacion {
		nombre = TextoCompetencia.recortar(nombre);
		lugar = TextoCompetencia.recortar(lugar);
		descripcion = TextoCompetencia.opcional(descripcion);
		motivoCambio = TextoCompetencia.opcional(motivoCambio);
	}

	@JsonAnySetter
	void rechazarPropiedadDesconocida(String propiedad, Object valor) {
		throw new IllegalArgumentException("Propiedad no admitida");
	}
}
