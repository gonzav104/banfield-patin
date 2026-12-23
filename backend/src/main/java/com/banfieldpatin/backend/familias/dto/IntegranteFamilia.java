package com.banfieldpatin.backend.familias.dto;

/** Integrante en el listado de familias: solo su nombre. Ni DNI, ni fechas, ni contacto, ni domicilio. */
public record IntegranteFamilia(String nombre, String apellido) {

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "IntegranteFamilia[]";
	}
}
