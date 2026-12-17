package com.banfieldpatin.backend.lbf;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Optional;

/** Categorías en el orden obligatorio de la lista, con la edad mínima cumplida al 31 de diciembre. */
public enum CategoriaCompetencia {
	MAYOR("Mayor", 18), JUVENIL("Juvenil", 15), CUARTA("Cuarta", 13), QUINTA("Quinta", 11), SEXTA("Sexta", 9),
	PROMOCIONAL("Promocional", 7);

	private final String nombre;
	private final int edadMinima;

	CategoriaCompetencia(String nombre, int edadMinima) {
		this.nombre = nombre;
		this.edadMinima = edadMinima;
	}

	/** Como se escribe en la planilla. */
	public String nombre() {
		return nombre;
	}

	/** Vacío si falta el nacimiento o la edad no tiene categoría: ADMIN lo resuelve con un ajuste. */
	public static Optional<CategoriaCompetencia> para(int temporada, LocalDate nacimiento) {
		if (nacimiento == null) {
			return Optional.empty();
		}
		int edad = temporada - nacimiento.getYear();
		return Arrays.stream(values()).filter(c -> edad >= c.edadMinima).findFirst();
	}
}
