package com.banfieldpatin.backend.empadronamiento.apto.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Presentación federativa del apto de un deportista en una temporada (U22-4), solo ADMIN. {@code documentoId} y la foto del apto
 * ({@code fechaEmision}, {@code medicoNombre}, {@code medicoMatricula}) son los preparados al marcar listo; ausentes en
 * {@code PENDIENTE}. Una presentación los conserva aunque el documento venza o se reemplace después.
 */
public record PresentacionAptoDetalle(UUID id, UUID deportistaId, UUID temporadaId, String estado, String version,
		UUID documentoId, LocalDate fechaEmision, String medicoNombre, String medicoMatricula, String observacion,
		Instant fechaPresentacion, UUID presentadoPor, Instant creadoEn, Instant actualizadoEn,
		List<EntradaHistorialPresentacionApto> historial) {

	public PresentacionAptoDetalle {
		historial = List.copyOf(historial);
	}

	/** Contiene datos de un profesional: nunca en una representación textual ni en un log. */
	@Override
	public String toString() {
		return "PresentacionAptoDetalle";
	}
}
