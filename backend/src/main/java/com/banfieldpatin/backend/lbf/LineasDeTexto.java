package com.banfieldpatin.backend.lbf;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Cuántas líneas ocupa un texto cuando Excel lo parte. El alto de la fila va escrito en el libro y el servidor no tiene por
 * qué tener la fuente: usa sus anchos. El cálculo es prudente: puede sobrar una línea, pero no faltar.
 */
final class LineasDeTexto {

	/** Las de las plantillas. Los anchos van en centésimas de píxel, desde el espacio hasta «~»: el mayor entre el publicado y el que dibuja Windows. */
	enum Letra {
		ARIAL_12(new int[] { 445, 500, 600, 900, 900, 1423, 1100, 306, 533, 533, 623, 935, 445, 533, 445, 445, 900, 900, 900, 900,
				900, 900, 900, 900, 900, 900, 445, 445, 935, 935, 935, 900, 1624, 1100, 1100, 1200, 1200, 1100, 1000, 1245, 1156, 445, 800, 1100, 900,
				1333, 1156, 1245, 1100, 1245, 1156, 1100, 978, 1156, 1100, 1511, 1100, 1068, 978, 445, 445, 445, 751, 900, 533, 900, 900, 800, 900,
				900, 445, 900, 890, 400, 356, 800, 356, 1333, 890, 900, 900, 900, 533, 800, 445, 890, 800, 1156, 800, 800, 800, 535, 416, 535, 935 }, 1),
		/** La misma forma que la de 12, en proporción. */
		ARIAL_10(ARIAL_12.anchos, 10.0 / 12),
		CALIBRI_10(new int[] { 302, 435, 535, 665, 700, 954, 910, 300, 405, 405, 665, 665, 333, 409, 337, 515, 700, 700, 700, 700, 700, 700, 700, 700, 700,
				700, 357, 357, 665, 665, 665, 618, 1200, 772, 726, 711, 821, 652, 613, 842, 831, 400, 426, 700, 561, 1140, 861, 900, 700,
				900, 724, 613, 650, 856, 757, 1200, 700, 650, 625, 409, 515, 409, 665, 665, 400, 700, 701, 600, 701, 664, 407, 628, 701,
				400, 400, 607, 400, 1066, 701, 704, 701, 701, 500, 600, 447, 701, 603, 954, 600, 604, 527, 420, 614, 420, 665 }, 1);

		private final int[] anchos;
		private final double escala;
		private final int masAncha;

		Letra(int[] anchos, double escala) {
			this.anchos = anchos;
			this.escala = escala;
			this.masAncha = (int) Math.ceil(Arrays.stream(anchos).max().orElseThrow() * escala);
		}

		private int medir(String texto) {
			return texto.codePoints().map(c -> c >= ' ' && c <= '~' ? (int) Math.ceil(anchos[c - ' '] * escala) : masAncha).sum();
		}
	}

	private static final Pattern TILDES = Pattern.compile("\\p{M}+");
	/** Se parte después de un espacio o de un guion. */
	private static final Pattern CORTES = Pattern.compile("(?<=[ -])");

	private LineasDeTexto() {
	}

	/** Con el ancho útil de la columna en píxeles. */
	static int contar(String texto, int ancho, Letra letra) {
		String sinTildes = TILDES.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
		// Vuelve a componer lo que no son tildes, como las sílabas coreanas.
		return partir(Normalizer.normalize(sinTildes, Normalizer.Form.NFC), ancho * 100, letra);
	}

	private static int partir(String texto, int ancho, Letra letra) {
		int lineas = 1;
		int usado = 0;
		for (String palabra : CORTES.split(texto)) {
			int medida = letra.medir(palabra.stripTrailing());
			if (usado > 0 && usado + medida > ancho) {
				lineas++;
				usado = 0;
			}
			// Una palabra más ancha que la columna se corta en cualquier letra, y cada corte puede desperdiciar hasta una.
			for (int util = ancho - letra.masAncha; medida > ancho; medida -= util) {
				lineas++;
			}
			usado += medida + (palabra.endsWith(" ") ? letra.medir(" ") : 0);
		}
		return lineas;
	}
}
