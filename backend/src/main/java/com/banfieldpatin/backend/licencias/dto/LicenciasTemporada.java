package com.banfieldpatin.backend.licencias.dto;

import java.util.List;
import java.util.UUID;

/** Todas las licencias de un deportista en una temporada (vigente, pendiente de reemplazo y reemplazadas), por alta. */
public record LicenciasTemporada(UUID deportistaId, UUID temporadaId, List<LicenciaDetalle> licencias) {
}
