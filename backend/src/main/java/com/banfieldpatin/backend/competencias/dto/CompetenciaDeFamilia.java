package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** Una competencia publicada para una familia: sin observaciones, motivos, autores ni deportistas ajenos. */
public record CompetenciaDeFamilia(UUID id, int temporadaAnio, String nombre, TipoCompetencia tipo, String lugar,
		LocalDate fecha, Instant fechaLimiteConfirmacion, String descripcion, EstadoCompetencia estado,
		List<DeportistaConvocado> deportistas, List<CambioPublicado> cambios) {
}
