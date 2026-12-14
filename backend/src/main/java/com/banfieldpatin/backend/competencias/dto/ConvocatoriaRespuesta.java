package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoInscripcion;

/** Una convocatoria vigente; {@code version} es la que se devuelve como {@code versionEsperada}. Sin DNI. */
public record ConvocatoriaRespuesta(UUID id, UUID deportistaId, String nombre, String apellido, EstadoInscripcion estado,
		Instant convocadoEn, Instant fechaRespuesta, String version) {
}
