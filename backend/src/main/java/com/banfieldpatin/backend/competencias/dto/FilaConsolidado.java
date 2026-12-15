package com.banfieldpatin.backend.competencias.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.AdvertenciaCompetencia;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Una convocatoria en el consolidado, solo para ADMIN y sin DNI. {@code respondidoPor} es el rol del autor de la respuesta
 * vigente; {@code version} es la que se devuelve como {@code versionEsperada}.
 */
public record FilaConsolidado(UUID id, UUID deportistaId, String nombre, String apellido, EstadoInscripcion respuesta,
		boolean convocado, Instant convocadoEn, Instant fechaRespuesta, Rol respondidoPor, String observacion,
		Instant desconvocadoEn, String motivoDesconvocatoria, String version,
		List<AdvertenciaCompetencia> advertencias) {
}
