package com.banfieldpatin.backend.empadronamiento.dto;

import java.time.Instant;
import java.util.UUID;

/** Una transición del historial: quién, cuándo, de qué estado a cuál y con qué observación. */
public record EntradaHistorialEmpadronamiento(String estadoAnterior, String estadoNuevo, UUID actorId, Instant ocurridoEn,
		String observacion) {
}
