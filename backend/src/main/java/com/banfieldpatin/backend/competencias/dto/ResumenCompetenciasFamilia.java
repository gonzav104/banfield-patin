package com.banfieldpatin.backend.competencias.dto;

/**
 * Todas las competencias visibles de la familia, no solo la página: los cuatro primeros suman el total sin filtro.
 * {@code respuestasPendientes} cuenta deportistas (dos hermanos sin responder la misma competencia son dos).
 */
public record ResumenCompetenciasFamilia(long pendientes, long respondidas, long cerradas, long historial,
		long respuestasPendientes) {
}
