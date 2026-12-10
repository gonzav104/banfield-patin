package com.banfieldpatin.backend.licencias.dto;

import java.util.List;
import java.util.UUID;

/** Aranceles configurados de una temporada, ordenados por tipo. */
public record ArancelesTemporada(UUID temporadaId, List<ArancelDetalle> aranceles) {
}
