package com.banfieldpatin.backend.lbf;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Corre las referencias de una fórmula sin interpretarla. Reconoce cada tramo (textos, errores, números, nombres, referencias) para
 * no confundir una referencia con algo que se le parece, y se niega ante lo que no sabe correr con certeza.
 */
final class FormulaXlsx {

	static final int ULTIMA_FILA = 1_048_576;
	static final int ULTIMA_COLUMNA = 16_384;

	private static final String CELDA = "\\$?[A-Za-z]{1,3}\\$?[0-9]{1,7}";
	private static final String FILA = "\\$?[0-9]{1,7}";
	private static final String COLUMNA = "\\$?[A-Za-z]{1,3}";
	private static final String NOMBRE = "[\\p{L}_\\\\][\\p{L}\\p{N}_.\\\\]*";
	private static final String ENTRE_COMILLAS = "'(?:[^']++|'')*+'";

	private static final Pattern TRAMO = Pattern.compile("\"(?:[^\"]++|\"\")*+\"" // texto
			+ "|#[A-Za-z0-9/]+[!?]?" // error
			+ "|(?:(?<hoja>" + ENTRE_COMILLAS + "|" + NOMBRE + ")!)?(?<referencia>" + CELDA + "(?::" + CELDA + ")?|" + FILA + ":" + FILA + "|"
			+ COLUMNA + ":" + COLUMNA + ")(?![\\p{L}\\p{N}_.(!$\\\\])" // referencia, con o sin hoja
			+ "|" + ENTRE_COMILLAS // hoja de un nombre definido
			+ "|(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)(?:[Ee][+-]?[0-9]+)?" // número
			+ "|" + NOMBRE // función o nombre
			+ "|(?<desconocido>[\"'\\[])"); // comilla sin cerrar, otro libro o tabla

	/** Cuentas y textos sobre celdas del propio libro. Ninguna lee archivos, direcciones ni celdas armadas con un texto. */
	private static final Set<String> FUNCIONES = Set.of("SUM", "COUNT", "COUNTA", "COUNTIF", "MAX", "MIN", "IF", "AND", "OR", "NOT", "ROUND", "YEAR",
			"MONTH", "DAY", "DATE", "TODAY", "TEXT", "CONCATENATE", "TRIM", "UPPER");
	private static final Pattern OPERADORES = Pattern.compile("[-+*/^&=<>%(),;: \\r\\n{}]*");

	private static final Pattern EXTREMO = Pattern.compile("(\\$?)([A-Za-z]*)(\\$?)([0-9]*)");

	private interface Movimiento {

		boolean alcanza(String hoja);

		int fila(int fila, boolean fija);

		int columna(int columna, boolean fija);
	}

	private FormulaXlsx() {
	}

	/**
	 * La fórmula después de insertar {@code cantidad} filas antes de {@code fila} en {@code hoja}. {@code propia} indica si está
	 * escrita en esa hoja, y entonces también le pertenecen las referencias sin nombre de hoja.
	 */
	static String insertar(String formula, String hoja, boolean propia, int fila, int cantidad) {
		return mover(formula, new Movimiento() {
			@Override
			public boolean alcanza(String nombrada) {
				return nombrada == null ? propia : nombrada.equalsIgnoreCase(hoja);
			}

			@Override
			public int fila(int f, boolean fija) {
				return f >= fila ? f + cantidad : f;
			}

			@Override
			public int columna(int c, boolean fija) {
				return c;
			}
		});
	}

	/** La fórmula copiada a otra celda: solo se corren las referencias relativas. */
	static String copiar(String formula, int filas, int columnas) {
		return mover(formula, new Movimiento() {
			@Override
			public boolean alcanza(String nombrada) {
				return true;
			}

			@Override
			public int fila(int f, boolean fija) {
				return fija ? f : f + filas;
			}

			@Override
			public int columna(int c, boolean fija) {
				return fija ? c : c + columnas;
			}
		});
	}

	private static String mover(String formula, Movimiento movimiento) {
		var resultado = new StringBuilder();
		Matcher tramo = TRAMO.matcher(formula);
		while (tramo.find()) {
			String hoja = tramo.group("hoja");
			// «Uno:Tres!A1» y «[1]Hoja!A1» abarcan otras hojas u otro libro.
			if (tramo.group("desconocido") != null
					|| hoja != null && (hoja.indexOf(':') >= 0 || hoja.indexOf('[') >= 0 || tramo.start() > 0 && formula.charAt(tramo.start() - 1) == ':')) {
				throw new PlantillaNoCompatibleException("Una fórmula tiene referencias que no se pueden correr.");
			}
			String nuevo = tramo.group();
			String referencia = tramo.group("referencia");
			if (referencia != null && movimiento.alcanza(nombre(hoja))) {
				nuevo = (hoja == null ? "" : hoja + "!") + referencia(referencia, movimiento);
			}
			tramo.appendReplacement(resultado, Matcher.quoteReplacement(nuevo));
		}
		return tramo.appendTail(resultado).toString();
	}

	private static String nombre(String hoja) {
		return hoja == null || !hoja.startsWith("'") ? hoja : hoja.substring(1, hoja.length() - 1).replace("''", "'");
	}

	private static String referencia(String referencia, Movimiento movimiento) {
		String[] extremos = referencia.split(":");
		for (int i = 0; i < extremos.length; i++) {
			Matcher m = EXTREMO.matcher(extremos[i]);
			if (!m.matches()) {
				throw new IllegalStateException();
			}
			// En «$8» el signo queda en el primer grupo.
			boolean soloFila = m.group(2).isEmpty();
			int columna = columna(m.group(2));
			int fila = m.group(4).isEmpty() ? 1 : Integer.parseInt(m.group(4));
			if (columna > ULTIMA_COLUMNA || fila < 1 || fila > ULTIMA_FILA) {
				// Tiene forma de celda pero no existe en Excel: es un nombre.
				return referencia;
			}
			int nuevaColumna = soloFila ? 0 : movimiento.columna(columna, !m.group(1).isEmpty());
			boolean filaFija = !(soloFila ? m.group(1) : m.group(3)).isEmpty();
			int nuevaFila = m.group(4).isEmpty() ? 1 : movimiento.fila(fila, filaFija);
			if (i == 1 && fila == ULTIMA_FILA && filaFija) {
				// «$A$1:$H$1048576» ya llega al final de la hoja: al agregar filas sigue ahí, como en Excel.
				nuevaFila = fila;
			}
			if (!soloFila && nuevaColumna < 1 || nuevaColumna > ULTIMA_COLUMNA || nuevaFila < 1 || nuevaFila > ULTIMA_FILA) {
				throw new PlantillaNoCompatibleException("Una fórmula quedaría fuera de la hoja.");
			}
			extremos[i] = m.group(1) + (nuevaColumna == columna ? m.group(2) : letras(nuevaColumna)) + m.group(3)
					+ (m.group(4).isEmpty() ? "" : nuevaFila);
		}
		return String.join(":", extremos);
	}

	/** Si solo usa celdas del libro, operadores y funciones de la lista cerrada. */
	static boolean admitida(String formula) {
		Matcher tramo = TRAMO.matcher(formula);
		int fin = 0;
		while (tramo.find()) {
			String hoja = tramo.group("hoja");
			char inicial = tramo.group().charAt(0);
			boolean nombre = tramo.group("referencia") == null && (Character.isLetter(inicial) || inicial == '_' || inicial == '\\');
			boolean funcion = formula.startsWith("(", tramo.end()) && FUNCIONES.contains(tramo.group().toUpperCase(Locale.ROOT));
			if (!OPERADORES.matcher(formula.substring(fin, tramo.start())).matches() || tramo.group("desconocido") != null
					|| hoja != null && (hoja.indexOf(':') >= 0 || hoja.indexOf('[') >= 0) || hoja == null && inicial == '\'' || nombre && !funcion) {
				return false;
			}
			fin = tramo.end();
		}
		return OPERADORES.matcher(formula.substring(fin)).matches();
	}

	/** «A» es 1; sin letras, 0. */
	static int columna(String letras) {
		int columna = 0;
		for (char c : letras.toCharArray()) {
			columna = columna * 26 + Character.toUpperCase(c) - 'A' + 1;
		}
		return columna;
	}

	static String letras(int columna) {
		var letras = new StringBuilder();
		for (int resto = columna; resto > 0; resto = (resto - 1) / 26) {
			letras.insert(0, (char) ('A' + (resto - 1) % 26));
		}
		return letras.toString();
	}
}
