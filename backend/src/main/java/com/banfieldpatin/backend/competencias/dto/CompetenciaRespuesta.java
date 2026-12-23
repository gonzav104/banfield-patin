package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/** Una competencia para un ADMIN; sin escuelaId. {@code version} es la que se devuelve como {@code versionEsperada}. */
public record CompetenciaRespuesta(UUID id, UUID temporadaId, int temporadaAnio, String nombre, TipoCompetencia tipo,
		String lugar, LocalDate fecha, Instant fechaLimiteConfirmacion, String descripcion, EstadoCompetencia estado,
		String version,
		@JsonInclude(JsonInclude.Include.NON_NULL) @Schema(description = "Los mismos totales que el consolidado; solo en el listado con incluirConvocatoria") TotalesConvocatoria convocatoria) {

	public CompetenciaRespuesta con(TotalesConvocatoria totales) {
		return new CompetenciaRespuesta(id, temporadaId, temporadaAnio, nombre, tipo, lugar, fecha, fechaLimiteConfirmacion,
				descripcion, estado, version, totales);
	}
}
