package com.banfieldpatin.backend.licencias.dto;

import java.time.Instant;

/** Arancel vigente de una temporada y tipo de licencia; el importe con dos decimales. */
public record ArancelDetalle(String tipo, String importe, String version, Instant actualizadoEn) {
}
