package com.banfieldpatin.backend.lbf;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Cuántas líneas ocupa un texto en Arial 12 cuando Excel lo parte. El alto de la fila va escrito en el libro y el servidor no tiene por
 * qué tener la fuente: usa sus anchos. El cálculo es prudente: puede sobrar una línea, pero no faltar.
 */
final class LineasDeTexto {

	/** En centésimas de píxel, desde el espacio hasta «~»: el mayor entre el ancho publicado de la fuente y el que dibuja Windows. */
	private static final int[] ANCHOS = { 445, 500, 600, 900, 900, 1423, 1100, 306, 533, 533, 623, 935, 445, 533, 445, 445, 900, 900, 900, 900,
			900, 900, 900, 900, 900, 900, 445, 445, 935, 935, 935, 900, 1624, 1100, 1100, 1200, 1200, 1100, 1000, 1245, 1156, 445, 800, 1100, 900,
			1333, 1156, 1245, 1100, 1245, 1156, 1100, 978, 1156, 1100, 1511, 1100, 1068, 978, 445, 445, 445, 751, 900, 533, 900, 900, 800, 900,
			900, 445, 900, 890, 400, 356, 800, 356, 1333, 890, 900, 900, 900, 533, 800, 445, 890, 800, 1156, 800, 800, 800, 535, 416, 535, 935 };
	private static final int MAS_ANCHA = 1624;
	private static final Pattern TILDES = Pattern.compile("\\p{M}+");
	/** Se parte después de un espacio o de un guion. */
	private static final Pattern CORTES = Pattern.compile("(?<=[ -])");

	private LineasDeTexto() {
	}

	/** Con el ancho útil de la columna en píxeles. */
	static int contar(String texto, int ancho) {
		String sinTildes = TILDES.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
		// Vuelve a componer lo que no son tildes, como las sílabas coreanas.
		return partir(Normalizer.normalize(sinTildes, Normalizer.Form.NFC), ancho * 100);
	}

	private static int partir(String texto, int ancho) {
		int lineas = 1;
		int usado = 0;
		for (String palabra : CORTES.split(texto)) {
			int medida = medir(palabra.stripTrailing());
			if (usado > 0 && usado + medida > ancho) {
				lineas++;
				usado = 0;
			}
			// Una palabra más ancha que la columna se corta en cualquier letra, y cada corte puede desperdiciar hasta una.
			for (int util = ancho - MAS_ANCHA; medida > ancho; medida -= util) {
				lineas++;
			}
			usado += medida + (palabra.endsWith(" ") ? medir(" ") : 0);
		}
		return lineas;
	}

	private static int medir(String texto) {
		return texto.codePoints().map(c -> c >= ' ' && c <= '~' ? ANCHOS[c - ' '] : MAS_ANCHA).sum();
	}
}
