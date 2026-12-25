package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.List;

/**
 * Dónde cortar las páginas de una lista. Excel corta donde se acaba el papel y puede dejar el pie solo en la última: acá la última página
 * lleva el pie junto con las filas finales.
 */
final class Paginas {

	private Paginas() {
	}

	/**
	 * El índice de la fila con la que empieza cada página después de la primera. Todos los altos en puntos de la hoja.
	 *
	 * @param util lo que entra en una página
	 * @param encabezado lo que va arriba de las filas en la primera página
	 * @param titulos lo que se repite arriba de cada una de las siguientes
	 * @param pie lo que va después de la última fila y no se separa
	 * @param minimo cuántas filas acompañan al pie en la última página, si entran
	 */
	static List<Integer> cortes(double util, double encabezado, double titulos, List<Double> filas, double pie, int minimo) {
		List<Integer> cortes = new ArrayList<>();
		double usado = encabezado;
		for (int i = 0; i < filas.size(); i++) {
			if (usado + filas.get(i) > util) {
				cortes.add(i);
				usado = titulos;
			}
			usado += filas.get(i);
		}
		if (usado + pie > util) {
			cortes.add(filas.size());
		}
		if (cortes.isEmpty()) {
			return cortes;
		}
		int ultima = cortes.removeLast();
		int previa = cortes.isEmpty() ? 0 : cortes.getLast();
		double alto = titulos + pie + filas.subList(ultima, filas.size()).stream().mapToDouble(Double::doubleValue).sum();
		while (filas.size() - ultima < minimo && ultima - 1 > previa && alto + filas.get(ultima - 1) <= util) {
			ultima--;
			alto += filas.get(ultima);
		}
		cortes.add(ultima);
		return cortes;
	}
}
