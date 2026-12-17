package com.banfieldpatin.backend.lbf.dto;

import java.util.UUID;

/** Dato que impide exportar. {@code id} es la convocatoria cuando el alcance es un deportista; el campo nunca lleva valores. */
public record Faltante(Alcance alcance, UUID id, String campo) {

	public enum Alcance {
		PLANTILLA, CABECERA, RESPONSABLE, DEPORTISTA
	}
}
