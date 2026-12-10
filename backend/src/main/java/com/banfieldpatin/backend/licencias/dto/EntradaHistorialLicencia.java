package com.banfieldpatin.backend.licencias.dto;

import java.time.Instant;
import java.util.UUID;

/** Un cambio del historial de la licencia: de estado o de situación, quién, cuándo y con qué observación. */
public record EntradaHistorialLicencia(String estadoAnterior, String estadoNuevo, String situacionAnterior,
		String situacionNueva, UUID actorId, Instant ocurridoEn, String observacion) {
}
