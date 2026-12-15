package com.banfieldpatin.backend.competencias.dto;

/**
 * {@code convocados = participa + noParticipa + sinResponder}: solo convocatorias vigentes. {@code desconvocados} se informa
 * aparte y no integra ningún total.
 */
public record TotalesConvocatoria(long convocados, long participa, long noParticipa, long sinResponder,
		long desconvocados) {
}
