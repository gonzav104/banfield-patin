package com.banfieldpatin.backend.competencias;

/**
 * Avisos que ADMIN ve sobre un convocado o candidato (S1, R2). Informan; nunca impiden convocar ni responder. Los cuatro
 * últimos son los motivos de {@link MotivoOmision}: lo que hoy impediría convocarlo de nuevo.
 */
public enum AdvertenciaCompetencia {
	SIN_LICENCIA_VIGENTE, SIN_APTO_VIGENTE, DEPORTISTA_INACTIVO, SIN_TEMPORADA, ESTADO_INACTIVO, ESTADO_SUSPENDIDO
}
