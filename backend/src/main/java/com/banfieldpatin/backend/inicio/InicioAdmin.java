package com.banfieldpatin.backend.inicio;

import java.time.LocalDate;
import java.util.UUID;

/**
 * ADMIN indicators (RF-24). A {@code null} value means its module is off or there is no active season; the screen hides it.
 */
public record InicioAdmin(long deportistasActivos, TemporadaInicio temporada, Long documentosPorRevisar, Long aptosPendientes,
		Long empadronamientosSinTerminar, Competencias competencias, Long solicitudesFamiliaresPendientes) {

	public record TemporadaInicio(UUID id, int anio) {
	}

	/** Present only when the module is on; {@code proxima} is {@code null} when nothing is scheduled. */
	public record Competencias(Proxima proxima) {
	}

	public record Proxima(UUID id, String nombre, LocalDate fecha, long sinResponder) {
	}
}
