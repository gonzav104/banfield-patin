package com.banfieldpatin.backend.lbf;

import java.io.IOException;

/** Plantillas distintas y sin datos de personas, para las pruebas de otros paquetes. */
public final class PlantillasDePrueba {

	private PlantillasDePrueba() {
	}

	public static byte[] oficial() throws IOException {
		return PlantillaAnual.NACIONAL_2026.abrir();
	}

	/** Los mismos rótulos en otro lugar y con {@code capacidad} filas: cada capacidad da un archivo distinto. */
	public static byte[] sintetica(int capacidad) {
		return new PlantillaSintetica(2, 1, capacidad).bytes();
	}

	public static byte[] apmOficial() throws IOException {
		return PlantillaAnual.APM_2026.abrir();
	}

	/** Como {@link #sintetica}, para APM. */
	public static byte[] apm(int capacidad) {
		return new PlantillaApmSintetica(2, 1, capacidad).bytes();
	}

	/** Una anotación al costado, fuera del área de impresión ({@code completa}), o un área que además corta la firma. */
	public static byte[] conAnotacion(boolean completa) {
		return new PlantillaSintetica(0, 0, 8).bytes((hoja, libro) -> {
			PlantillaSintetica.celda(hoja, "K9").setCellValue("Ver instructivo");
			libro.setPrintArea(libro.getSheetIndex(hoja), completa ? "$A$1:$H$25" : "$A$1:$H$22");
		});
	}

	/** Con el nombre de una persona inventada donde va un deportista. */
	public static byte[] conDatos() {
		return new PlantillaSintetica(0, 0, 8).bytes((hoja, libro) -> PlantillaSintetica.celda(hoja, "E13").setCellValue("Inventada Persona"));
	}
}
