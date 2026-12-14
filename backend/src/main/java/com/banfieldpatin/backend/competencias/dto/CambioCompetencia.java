package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;

/** Un campo cambiado de una competencia; las filas de una misma escritura comparten {@code version}. */
public record CambioCompetencia(String campo, String valorAnterior, String valorNuevo, String motivo, String version,
		Instant ocurridoEn) {
}
