package com.banfieldpatin.backend.lbf.dto;

import java.time.LocalDate;

import com.banfieldpatin.backend.lbf.FuncionResponsable;

/** Responsable vigente. {@code version} es la de la fila que indica {@code origen}. */
public record ResponsableRespuesta(FuncionResponsable funcion, Origen origen, String apellido, String nombre, String dni,
		LocalDate fechaNacimiento, String version) {

	public enum Origen {
		CLUB, COMPETENCIA
	}

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "ResponsableRespuesta[funcion=" + funcion + "]";
	}
}
