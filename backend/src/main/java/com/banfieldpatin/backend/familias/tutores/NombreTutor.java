package com.banfieldpatin.backend.familias.tutores;

import java.util.UUID;

/** Fila de {@link TutorRepository#nombresPorFamilia}: sin ningun otro dato personal. */
public record NombreTutor(UUID familiaId, String nombre, String apellido, boolean activo) {

	@Override
	public String toString() {
		return "NombreTutor[familiaId=" + familiaId + "]";
	}
}
