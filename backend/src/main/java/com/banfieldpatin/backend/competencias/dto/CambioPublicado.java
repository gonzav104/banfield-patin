package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;

/** Un dato que cambió después de publicar (S6), sin autor ni motivo. */
public record CambioPublicado(String campo, String valorAnterior, String valorNuevo, Instant ocurridoEn) {
}
