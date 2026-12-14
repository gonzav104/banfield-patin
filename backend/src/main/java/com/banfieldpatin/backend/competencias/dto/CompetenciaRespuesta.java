package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** Una competencia para un ADMIN; sin escuelaId. {@code version} es la que se devuelve como {@code versionEsperada}. */
public record CompetenciaRespuesta(UUID id, UUID temporadaId, int temporadaAnio, String nombre, TipoCompetencia tipo,
		String lugar, LocalDate fecha, Instant fechaLimiteConfirmacion, String descripcion, EstadoCompetencia estado,
		String version) {
}
