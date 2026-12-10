package com.banfieldpatin.backend.empadronamiento.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Trámite de un deportista en una temporada con su historial completo, del más antiguo al más reciente. */
public record EmpadronamientoDetalle(UUID id, UUID deportistaId, UUID temporadaId, String estado, String version,
		String observacion, Instant fechaPresentacion, Instant fechaConfirmacion, Instant creadoEn, Instant actualizadoEn,
		List<EntradaHistorialEmpadronamiento> historial) {
}
