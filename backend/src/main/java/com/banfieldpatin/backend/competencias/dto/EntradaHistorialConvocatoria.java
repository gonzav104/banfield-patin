package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Un evento de una convocatoria: {@code CONVOCADA}, {@code DESCONVOCADA}, {@code RECONVOCADA} o {@code RESPUESTA}.
 * {@code observacion} es la de ADMIN o el motivo de la desconvocatoria.
 */
public record EntradaHistorialConvocatoria(String evento, EstadoInscripcion estadoAnterior, EstadoInscripcion estadoNuevo,
		UUID actorId, Rol actorRol, String observacion, Instant ocurridoEn) {
}
