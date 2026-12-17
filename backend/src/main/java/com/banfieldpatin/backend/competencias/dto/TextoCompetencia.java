package com.banfieldpatin.backend.competencias.dto;

/** Normalización de los textos de una competencia. */
public final class TextoCompetencia {

	/** Sin caracteres de control. */
	public static final String LINEA = "[\\P{Cntrl}]*";
	/** Sin caracteres de control salvo saltos de línea y tabulaciones. */
	static final String PARRAFO = "[\\P{Cntrl}\\r\\n\\t]*";

	private TextoCompetencia() {
	}

	/** Como {@code strip()}, pero también quita los espacios duros: un texto de solo espacios queda vacío. */
	public static String recortar(String valor) {
		if (valor == null) {
			return null;
		}
		int inicio = 0;
		int fin = valor.length();
		while (inicio < fin && espacio(valor.charAt(inicio))) {
			inicio++;
		}
		while (fin > inicio && espacio(valor.charAt(fin - 1))) {
			fin--;
		}
		return valor.substring(inicio, fin);
	}

	public static String opcional(String valor) {
		String recortado = recortar(valor);
		return recortado == null || recortado.isEmpty() ? null : recortado;
	}

	private static boolean espacio(char c) {
		return Character.isWhitespace(c) || Character.isSpaceChar(c);
	}
}
