package com.banfieldpatin.backend.ficha;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One-screen summary of an athlete for ADMIN (RF-08). A {@code null} block means its module is off or there is no season, never
 * that something is pending.
 */
public record ResumenDeportista(UUID deportistaId, List<TemporadaResumen> temporadas, UUID temporadaId, int familiasActivas,
		Deportivo deportivo, Documentacion documentacion, String apto, String empadronamiento,
		List<Participacion> participaciones) {

	public record TemporadaResumen(UUID id, int anio, boolean activa) {
	}

	/** {@code null} when the athlete has no data for the season. */
	public record Deportivo(String estado, String categoria) {
	}

	/** Partial checklist: only the athlete's DNI sides, not tied to a season. */
	public record Documentacion(int cumplidos, int total, int enRevision, int observados, int faltantes) {
	}

	public record Participacion(UUID competenciaId, String nombre, LocalDate fecha, String estadoCompetencia, String respuesta,
			boolean desconvocado) {
	}
}
