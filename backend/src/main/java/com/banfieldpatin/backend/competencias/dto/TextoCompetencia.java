package com.banfieldpatin.backend.competencias.dto;

/** Normalización de los textos de una competencia. */
final class TextoCompetencia {

	/** Sin caracteres de control. */
	static final String LINEA = "[\\P{Cntrl}]*";
	/** Sin caracteres de control salvo saltos de línea y tabulaciones. */
	static final String PARRAFO = "[\\P{Cntrl}\\r\\n\\t]*";

	private TextoCompetencia() {
	}

	static String recortar(String valor) {
		return valor == null ? null : valor.strip();
	}

	static String opcional(String valor) {
		return valor == null || valor.isBlank() ? null : valor.strip();
	}
}
