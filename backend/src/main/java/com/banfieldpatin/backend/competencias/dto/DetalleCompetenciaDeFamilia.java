package com.banfieldpatin.backend.competencias.dto;

/** Detalle para la familia; con el módulo apagado, {@code habilitado=false} y {@code competencia} nula. */
public record DetalleCompetenciaDeFamilia(boolean habilitado, CompetenciaDeFamilia competencia) {
}
