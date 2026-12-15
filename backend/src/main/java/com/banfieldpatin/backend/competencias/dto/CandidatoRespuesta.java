package com.banfieldpatin.backend.competencias.dto;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.AdvertenciaCompetencia;
import com.banfieldpatin.backend.competencias.MotivoOmision;

/** Un deportista de la escuela frente a una competencia: si se puede convocar y por qué no. Sin DNI. */
public record CandidatoRespuesta(UUID deportistaId, String nombre, String apellido, String categoria, String divisional,
		boolean elegible, MotivoOmision motivo, boolean convocado, List<AdvertenciaCompetencia> advertencias) {
}
