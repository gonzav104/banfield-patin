package com.banfieldpatin.backend.competencias.dto;

import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoInscripcion;

/**
 * Un deportista propio en una competencia. Con {@code convocado=false} «ya no está convocado»: el motivo es interno y no
 * viaja. {@code puedeResponder} lo calcula el servidor.
 */
public record DeportistaConvocado(UUID deportistaId, String nombre, String apellido, EstadoInscripcion respuesta,
		boolean convocado, boolean puedeResponder, String version) {
}
