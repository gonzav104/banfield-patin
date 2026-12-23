package com.banfieldpatin.backend.compartido.web;

import java.text.Normalizer;
import java.util.Locale;

/** Normalizacion del texto de busqueda de los listados administrativos. */
public final class Busqueda {

	public static final int LONGITUD_MAXIMA = 100;

	private Busqueda() {
	}

	/**
	 * Recorta, acota a {@link #LONGITUD_MAXIMA} y escapa los comodines de LIKE con '!' para que la busqueda sea siempre
	 * "contiene" literal (las consultas usan {@code escape '!'}). Null o en blanco = "" (sin filtro).
	 */
	public static String patronLike(String busqueda) {
		if (busqueda == null) {
			return "";
		}
		String limpio = busqueda.strip();
		if (limpio.length() > LONGITUD_MAXIMA) {
			limpio = limpio.substring(0, LONGITUD_MAXIMA);
		}
		return limpio.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	/**
	 * {@link #patronLike} en minusculas, sin acentos ni otros signos diacriticos y con un solo espacio entre palabras. La
	 * consulta tiene que quitarlos tambien de lo que compara (ver {@code FamiliaRepository.SIN_ACENTOS}).
	 */
	public static String patronLikeSinAcentos(String busqueda) {
		return Normalizer.normalize(patronLike(busqueda), Normalizer.Form.NFD).replaceAll("[\\u0300-\\u036f]", "")
				.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
	}

	/**
	 * Si la busqueda, sin puntos ni espacios, son solo digitos, devuelve esos digitos (para buscar por prefijo de DNI);
	 * en cualquier otro caso "".
	 */
	public static String digitos(String busqueda) {
		if (busqueda == null) {
			return "";
		}
		String sinSeparadores = busqueda.replace(".", "").replaceAll("\\s", "");
		return sinSeparadores.matches("\\d+") ? sinSeparadores : "";
	}
}
