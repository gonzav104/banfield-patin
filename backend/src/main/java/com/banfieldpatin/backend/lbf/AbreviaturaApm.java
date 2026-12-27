package com.banfieldpatin.backend.lbf;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * La categoría como se escribe en la lista APM: una letra por la categoría, otra por la rama y otra por la divisional, como «CDT». Es una
 * convención de Banfield, no de la asociación. Rama y divisional son texto libre, así que solo se abrevia lo que se reconoce: con la
 * inicial de cualquier texto, «Femenino» o «Iniciación» darían un código equivocado sin que nadie lo note.
 */
final class AbreviaturaApm {

	private static final Map<String, String> RAMAS = Map.ofEntries(
			Map.entry("DAMA", "D"), Map.entry("DAMAS", "D"), Map.entry("FEMENINO", "D"), Map.entry("FEMENINA", "D"),
			Map.entry("FEMENINOS", "D"), Map.entry("FEMENINAS", "D"),
			Map.entry("VARON", "V"), Map.entry("VARONES", "V"), Map.entry("MASCULINO", "V"), Map.entry("MASCULINA", "V"),
			Map.entry("MASCULINOS", "V"), Map.entry("MASCULINAS", "V"), Map.entry("CABALLERO", "V"), Map.entry("CABALLEROS", "V"));
	private static final Map<String, String> DIVISIONALES = Map.ofEntries(
			Map.entry("ESCUELA", "E"), Map.entry("ESCUELAS", "E"), Map.entry("TRANSICION", "T"),
			Map.entry("INTERMEDIA", "I"), Map.entry("INTERMEDIAS", "I"), Map.entry("INTERMEDIO", "I"), Map.entry("INTERMEDIOS", "I"),
			Map.entry("FEDERADO", "F"), Map.entry("FEDERADOS", "F"), Map.entry("FEDERADA", "F"), Map.entry("FEDERADAS", "F"));

	private AbreviaturaApm() {
	}

	/** @throws IllegalArgumentException si no se reconoce la rama o la divisional: la vista previa no deja llegar hasta acá */
	static String codigo(CategoriaCompetencia categoria, String rama, String divisional) {
		return letra(categoria) + rama(rama).orElseThrow(() -> new IllegalArgumentException("La rama no tiene abreviatura."))
				+ divisional(divisional).orElseThrow(() -> new IllegalArgumentException("La divisional no tiene abreviatura."));
	}

	static Optional<String> rama(String rama) {
		return Optional.ofNullable(RAMAS.get(normalizar(rama)));
	}

	static Optional<String> divisional(String divisional) {
		return Optional.ofNullable(DIVISIONALES.get(normalizar(divisional)));
	}

	private static String letra(CategoriaCompetencia categoria) {
		return switch (categoria) {
			case MAYOR -> "M";
			case JUVENIL -> "J";
			case CUARTA -> "C";
			case QUINTA -> "Q";
			case SEXTA -> "S";
			case PROMOCIONAL -> "P";
		};
	}

	private static String normalizar(String texto) {
		return Normalizer.normalize(texto.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT);
	}
}
