package com.banfieldpatin.backend.inicio;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * ADMIN indicators (RF-24). A {@code null} value means its module is off or there is no active season; the screen hides it.
 */
public record InicioAdmin(long deportistasActivos, TemporadaInicio temporada, Long documentosPorRevisar, Long aptosPendientes,
		Long empadronamientosSinTerminar, Competencias competencias, Long solicitudesFamiliaresPendientes, Long familias,
		EmpadronamientosPorEstado empadronamientosPorEstado) {

	/**
	 * Active athletes of the active season by the state of their enrolment; {@code sinTramite} have none open yet. The same
	 * population as the enrolment panel. {@code null} as a whole when the module is off or there is no active season.
	 */
	public record EmpadronamientosPorEstado(long sinTramite, long pendiente, long listoParaPresentar, long presentado,
			long empadronado, long observado) {

		long sinTerminar() {
			return sinTramite + pendiente + listoParaPresentar + presentado + observado;
		}
	}


	public record TemporadaInicio(UUID id, int anio) {
	}

	/** Present only when the module is on; {@code proxima} is {@code null} when nothing is scheduled. */
	public record Competencias(Proxima proxima) {
	}

	public record Proxima(UUID id, String nombre, LocalDate fecha, long sinResponder, Instant fechaLimiteConfirmacion) {
	}
}
