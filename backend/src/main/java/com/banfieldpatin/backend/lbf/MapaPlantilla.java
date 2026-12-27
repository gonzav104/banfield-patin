package com.banfieldpatin.backend.lbf;

/**
 * Dónde va cada dato, obtenido por los rótulos de la plantilla. Las celdas de encabezado llevan su referencia; las columnas, sus letras.
 *
 * @param institucion nulo en APM: va en la columna del club, con cada deportista
 * @param categoria la de toda la lista; nulo en APM, que no la tiene
 * @param titulos fila de los encabezados de columna, la que se repite al imprimir
 * @param capacidad filas de deportistas que trae la plantilla
 */
public record MapaPlantilla(String hoja, String emision, String institucion, String evento, String organizador, String categoria, int titulos,
		int primeraFila, int capacidad, int filaTecnico, int filaDelegado, Columnas columnas) {

	/**
	 * @param funcion en APM, la misma columna que la categoría
	 * @param club nulo en Nacional, y en los mapas guardados antes de que existiera
	 */
	public record Columnas(String orden, String licencia, String numero, String funcion, String nombre, String nacimiento, String documento,
			String categoria, String club) {
	}

	/** Donde entran las filas que falten. */
	int ultimaFila() {
		return primeraFila + capacidad - 1;
	}

	/** Hasta los responsables incluidos. */
	int finDeTabla() {
		return Math.max(filaTecnico, filaDelegado);
	}
}
