package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.time.Instant;
import java.util.UUID;

/** Último envío asistido de un trámite; {@code datosCambiados} compara lo que se revisó con los datos actuales. */
public record EnvioFederativo(UUID id, String estado, String version, Instant iniciadoEn, Instant actualizadoEn,
		String observacionInicio, String observacionResolucion, boolean datosCambiados) {
}
