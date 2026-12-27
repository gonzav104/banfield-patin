package com.banfieldpatin.backend.lbf;

import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;

/**
 * La hoja de APM. La oficial no numera las filas ni nombra a los responsables: la tabla son las filas con recuadro que siguen a los títulos,
 * y las tres últimas son las de los responsables. El orden va en la columna sin rótulo que está a la izquierda de las demás.
 */
final class DetectorApm extends DetectorMapa {

	private static final String EVENTO = "EVENTO Y FECHA";

	private static final String LICENCIA = "LIC / SEG";
	private static final String NUMERO = "Nº DEP";
	private static final String CLUB = "CLUB";
	private static final String NACIMIENTO = "FECHA NAC";
	private static final String DOCUMENTO = "NUM DNI";

	/** En el orden en que los escribe {@link ListaApm}. */
	private static final List<String> RESPONSABLES = List.of("DELEG", "SUB DELEG", "TECN");
	/** La oficial deja una fila entre los títulos y la tabla. */
	private static final int SEPARACION = 2;

	private int orden;
	private int primera;
	private int ultima;

	DetectorApm(XSSFSheet hoja) {
		super(hoja, List.of(EMISION, EVENTO, ORGANIZADOR), List.of(LICENCIA, NUMERO, NOMBRE, CATEGORIA, CLUB, NACIMIENTO, DOCUMENTO));
	}

	@Override
	void filas() {
		orden = columnas.values().stream().mapToInt(c -> c).min().orElseThrow() - 1;
		primera = IntStream.rangeClosed(titulos + 1, titulos + 1 + SEPARACION).filter(this::conRecuadro).findFirst().orElse(0);
		if (primera == 0) {
			problemas.add("no se encuentran las filas de la tabla. Tienen que seguir a los títulos y tener recuadro en todas sus celdas");
			return;
		}
		ultima = primera;
		while (conRecuadro(ultima + 1)) {
			ultima++;
		}
		var incompletas = IntStream.concat(IntStream.range(titulos + 1, primera), IntStream.of(ultima + 1)).filter(this::conRecuadroIncompleto).boxed().toList();
		if (IntStream.rangeClosed(ultima + 2, ultima + 2 + SEPARACION).anyMatch(this::conRecuadro)) {
			problemas.add("la tabla se corta en la fila " + (ultima + 1) + ". Tiene que tener el mismo recuadro que las demás");
		}
		else if (!incompletas.isEmpty()) {
			problemas.add("el recuadro de la fila " + incompletas.getFirst() + " está incompleto. Tiene que ser igual al de las demás");
		}
		int capacidad = ultima - primera + 1 - RESPONSABLES.size();
		if (capacidad < MINIMO_DE_FILAS) {
			problemas.add("la tabla tiene que traer al menos tres filas de deportistas, además de las tres de los responsables");
		}
		if (orden < 1) {
			problemas.add("falta una columna sin rótulo a la izquierda de «" + LICENCIA + "» para el número de orden");
			return;
		}
		var tabla = new CellRangeAddress(primera - 1, ultima - 1, orden - 1, columnas.values().stream().mapToInt(c -> c).max().orElseThrow() - 1);
		var enLaTabla = combinadas.stream().filter(tabla::intersects).map(CellRangeAddress::formatAsString).sorted().toList();
		if (!enLaTabla.isEmpty()) {
			problemas.add("la tabla tiene celdas combinadas en " + enLaTabla.getFirst() + ". Separalas");
		}
		if (IntStream.rangeClosed(primera, ultima).anyMatch(this::conRotuloDeOtraFila)) {
			problemas.add("los rótulos " + String.join(", ", RESPONSABLES.subList(0, 2)) + " y " + RESPONSABLES.getLast()
					+ " tienen que ir, en ese orden, en las tres últimas filas de la tabla");
		}
		if (problemas.isEmpty()) {
			mapa = new MapaPlantilla(hoja.getSheetName(), encabezado.get(EMISION), null, encabezado.get(EVENTO), encabezado.get(ORGANIZADOR), null,
					titulos, primera, capacidad, ultima, ultima - 2,
					new Columnas(letras(orden), columna(LICENCIA), columna(NUMERO), columna(CATEGORIA), columna(NOMBRE), columna(NACIMIENTO),
							columna(DOCUMENTO), columna(CATEGORIA), columna(CLUB)));
		}
	}

	@Override
	int buscarFinDeTabla() {
		return Math.max(titulos, ultima);
	}

	/** El orden de los deportistas y los rótulos de los responsables. La oficial no los trae. */
	@Override
	boolean permitida(XSSFCell celda) {
		int fila = celda.getRowIndex() + 1;
		int columna = celda.getColumnIndex() + 1;
		return switch (celda.getCellType()) {
			case NUMERIC -> columna == orden && fila >= primera && rotuloDe(fila) == null && esNumero(celda, fila - primera + 1);
			case STRING -> Integer.valueOf(columna).equals(columnas.get(CATEGORIA)) && rotulo(fila) != null && rotulo(fila).equals(rotuloDe(fila));
			default -> false;
		};
	}

	@Override
	Integer documento() {
		return columnas.get(DOCUMENTO);
	}

	/** El de un responsable que trae escrito una fila, o nulo. */
	private String rotulo(int fila) {
		String texto = textos.containsKey(fila) && columnas.containsKey(CATEGORIA) ? textos.get(fila).get(columnas.get(CATEGORIA)) : null;
		return texto != null && RESPONSABLES.contains(texto) ? texto : null;
	}

	/** El que le corresponde a una fila por su lugar, o nulo si es de un deportista. */
	private String rotuloDe(int fila) {
		int lugar = fila - (ultima - RESPONSABLES.size() + 1);
		return lugar >= 0 && lugar < RESPONSABLES.size() ? RESPONSABLES.get(lugar) : null;
	}

	private boolean conRotuloDeOtraFila(int fila) {
		return rotulo(fila) != null && !rotulo(fila).equals(rotuloDe(fila));
	}

	private boolean conRecuadro(int fila) {
		return columnas.values().stream().allMatch(c -> conRecuadro(fila, c));
	}

	/**
	 * Una fila pegada a la tabla que parece de la tabla: con alguna línea vertical, o con la de su lado de afuera de punta a punta. La de adentro
	 * es también la de la tabla y no dice nada; una suelta puede ser la de una firma.
	 */
	private boolean conRecuadroIncompleto(int fila) {
		int afuera = fila < primera ? fila - 1 : fila;
		return columnas.values().stream().anyMatch(c -> lineaIzquierda(fila, c) || lineaDerecha(fila, c))
				|| afuera > titulos && columnas.values().stream().allMatch(c -> lineaDebajo(afuera, c));
	}

	/** Con sus cuatro líneas. */
	private boolean conRecuadro(int fila, int columna) {
		return lineaDebajo(fila - 1, columna) && lineaDebajo(fila, columna) && lineaIzquierda(fila, columna) && lineaDerecha(fila, columna);
	}

	private boolean lineaDebajo(int fila, int columna) {
		return linea(fila, columna, CellStyle::getBorderBottom) || linea(fila + 1, columna, CellStyle::getBorderTop);
	}

	private boolean lineaIzquierda(int fila, int columna) {
		return linea(fila, columna, CellStyle::getBorderLeft) || linea(fila, columna - 1, CellStyle::getBorderRight);
	}

	private boolean lineaDerecha(int fila, int columna) {
		return linea(fila, columna, CellStyle::getBorderRight) || linea(fila, columna + 1, CellStyle::getBorderLeft);
	}

	/** Entre dos celdas la línea es una sola, y puede haberla guardado cualquiera de las dos. */
	private boolean linea(int fila, int columna, Function<CellStyle, BorderStyle> lado) {
		var celda = columna < 1 ? null : celda(fila, columna);
		return celda != null && lado.apply(celda.getCellStyle()) != BorderStyle.NONE;
	}
}
