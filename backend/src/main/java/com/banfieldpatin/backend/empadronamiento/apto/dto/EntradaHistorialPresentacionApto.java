package com.banfieldpatin.backend.empadronamiento.apto.dto;

import java.time.Instant;
import java.util.UUID;

/** Una transición de la presentación: quién, cuándo, de qué estado a cuál, con qué documento y qué observación. */
public record EntradaHistorialPresentacionApto(String estadoAnterior, String estadoNuevo, UUID documentoId, UUID actorId,
		Instant ocurridoEn, String observacion) {
}
