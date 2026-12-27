package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/** Qué parte de una hoja se imprime. Excel no avisa de lo que queda afuera: la lista saldría incompleta sin que nadie lo note. */
final class AreaDeImpresion {

	private static final SpreadsheetVersion EXCEL = SpreadsheetVersion.EXCEL2007;
	/** Filas en blanco que puede haber entre dos partes del pie. En la de 2026 son dos. */
	private static final int SEPARACION = 3;
	private static final Pattern ENTRE_COMILLAS = Pattern.compile("\"([^\"]*)\"");
	private static final Pattern FIRMA = Pattern.compile("\\b(FIRMAS?|SECRETARI[OA]|PRESIDENT[EA])\\b");
	private static final Pattern CERTIFICACION = Pattern.compile("\\b(CERTIFIC\\p{L}+|MEDIC[OA]S?|POLIZA)\\b");

	private AreaDeImpresion() {
	}

	/** Vacío si no hay ninguna definida: se imprime todo. */
	static List<CellRangeAddress> de(XSSFSheet hoja) {
		return referencias(hoja).map(AreaDeImpresion::rango).toList();
	}

	/** Si nombra otra hoja, no dice qué se imprime de esta. */
	static boolean esDeOtraHoja(XSSFSheet hoja) {
		return referencias(hoja).map(area -> area.getFirstCell().getSheetName()).anyMatch(nombre -> nombre != null && !nombre.equalsIgnoreCase(hoja.getSheetName()));
	}

	private static Stream<AreaReference> referencias(XSSFSheet hoja) {
		var libro = hoja.getWorkbook();
		String area = libro.getPrintArea(libro.getSheetIndex(hoja));
		return area == null ? Stream.empty() : Stream.of(AreaReference.generateContiguous(EXCEL, area));
	}

	/** Un área por columnas o por filas enteras no nombra sus extremos: POI devuelve -1. */
	private static CellRangeAddress rango(AreaReference area) {
		var desde = area.getFirstCell();
		var hasta = area.getLastCell();
		return new CellRangeAddress(Math.max(desde.getRow(), 0), hasta.getRow() < 0 ? EXCEL.getLastRowIndex() : hasta.getRow(),
				Math.max(desde.getCol(), 0), hasta.getCol() < 0 ? EXCEL.getLastColumnIndex() : hasta.getCol());
	}

	/** Lo que la lista no puede perder y esta área deja afuera, para nombrarlo en el mensaje. */
	static List<String> faltantes(CellRangeAddress area, XSSFSheet hoja, MapaPlantilla mapa) {
		var c = mapa.columnas();
		var columnas = Stream.of(c.orden(), c.licencia(), c.numero(), c.funcion(), c.nombre(), c.nacimiento(), c.documento(), c.categoria())
				.mapToInt(columna -> FormulaXlsx.columna(columna) - 1).summaryStatistics();
		List<String> faltan = new ArrayList<>();
		if (!DetectorMapa.titulo(hoja).stream().allMatch(celda -> contiene(area, entera(hoja, celda.getRow(), celda.getColumn())))) {
			faltan.add("el título");
		}
		boolean encabezado = Stream.of(mapa.emision(), mapa.institucion(), mapa.evento(), mapa.organizador(), mapa.categoria()).map(CellReference::new)
				// El rótulo termina justo a la izquierda de su dato.
				.allMatch(dato -> IntStream.rangeClosed(dato.getCol() - 1, dato.getCol()).allMatch(columna -> contiene(area, entera(hoja, dato.getRow(), columna))));
		if (!encabezado) {
			faltan.add("el encabezado");
		}
		if (!filas(area, mapa.titulos(), mapa.titulos())) {
			faltan.add("los títulos de las columnas");
		}
		if (!filas(area, mapa.primeraFila(), mapa.ultimaFila())) {
			faltan.add("las filas de deportistas");
		}
		if (!filas(area, mapa.ultimaFila() + 1, mapa.finDeTabla())) {
			faltan.add("los responsables");
		}
		boolean combinadaCortada = hoja.getMergedRegions().stream()
				.filter(r -> r.intersects(new CellRangeAddress(mapa.titulos() - 1, mapa.finDeTabla() - 1, columnas.getMin(), columnas.getMax())))
				.anyMatch(r -> area.getFirstColumn() > r.getFirstColumn() || area.getLastColumn() < r.getLastColumn());
		if (combinadaCortada || area.getFirstColumn() > columnas.getMin() || area.getLastColumn() < columnas.getMax()) {
			faltan.add("columnas de la tabla");
		}
		var afuera = textosAfuera(area, hoja);
		if (afuera.stream().anyMatch(celda -> dice(celda, FIRMA))) {
			faltan.add("las firmas");
		}
		if (afuera.stream().anyMatch(celda -> dice(celda, CERTIFICACION))) {
			faltan.add("la certificación médica");
		}
		// Con lo anterior ya alcanza para corregirla: nombrar también cada rótulo solo agregaría ruido.
		int pie = finDelPie(hoja, mapa.finDeTabla(), columnas.getMin(), columnas.getMax());
		if (faltan.isEmpty() && afuera.stream().anyMatch(celda -> oficial(celda)
				|| celda.getRowIndex() >= mapa.finDeTabla() && celda.getRowIndex() < pie && celda.getColumnIndex() >= columnas.getMin()
						&& celda.getColumnIndex() <= columnas.getMax())) {
			faltan.add("otros textos oficiales");
		}
		return faltan;
	}

	/** El pie son los textos que siguen a la tabla, aunque el sistema no los conozca. Una anotación más abajo no es parte del formulario. */
	private static int finDelPie(XSSFSheet hoja, int finDeTabla, int desde, int hasta) {
		int fin = finDeTabla;
		for (int fila = finDeTabla; fila <= hoja.getLastRowNum() && fila - fin <= SEPARACION; fila++) {
			var actual = hoja.getRow(fila);
			if (actual != null && IntStream.rangeClosed(desde, hasta).mapToObj(actual::getCell).anyMatch(AreaDeImpresion::conTexto)) {
				fin = fila + 1;
			}
		}
		return fin;
	}

	private static boolean conTexto(Cell celda) {
		return celda != null && !textos(celda).isEmpty();
	}

	private static List<Cell> textosAfuera(CellRangeAddress area, XSSFSheet hoja) {
		List<Cell> textos = new ArrayList<>();
		hoja.forEach(fila -> fila.forEach(celda -> {
			if (conTexto(celda) && !contiene(area, entera(hoja, celda.getRowIndex(), celda.getColumnIndex()))) {
				textos.add(celda);
			}
		}));
		return textos;
	}

	private static boolean dice(Cell celda, Pattern palabras) {
		return textos(celda).stream().anyMatch(texto -> palabras.matcher(Conocido.normalizar(texto)).find());
	}

	/** Un signo suelto no dice nada: no es un texto del formulario. */
	private static boolean oficial(Cell celda) {
		return textos(celda).stream().anyMatch(texto -> !Conocido.normalizar(texto).isEmpty() && Conocido.texto(texto));
	}

	/** Lo que muestra una celda. De una fórmula, su resultado guardado y lo que escribe entre comillas: el resultado puede faltar o ser viejo. */
	private static List<String> textos(Cell celda) {
		boolean formula = celda.getCellType() == CellType.FORMULA;
		var mostrado = (formula ? celda.getCachedFormulaResultType() : celda.getCellType()) == CellType.STRING ? Stream.of(celda.getStringCellValue()) : Stream.<String>empty();
		var escrito = formula ? ENTRE_COMILLAS.matcher(celda.getCellFormula()).results().map(m -> m.group(1)) : Stream.<String>empty();
		return Stream.concat(mostrado, escrito).filter(texto -> !texto.isBlank()).toList();
	}

	/** Una imagen que llega justo al borde de una celda termina, con desplazamiento cero, en la siguiente. */
	static boolean contiene(CellRangeAddress area, XSSFClientAnchor imagen) {
		int fila = imagen.getDy2() == 0 ? Math.max(imagen.getRow1(), imagen.getRow2() - 1) : imagen.getRow2();
		int columna = imagen.getDx2() == 0 ? Math.max(imagen.getCol1(), imagen.getCol2() - 1) : imagen.getCol2();
		return area.isInRange(imagen.getRow1(), imagen.getCol1()) && area.isInRange(fila, columna);
	}

	private static boolean filas(CellRangeAddress area, int primera, int ultima) {
		return area.containsRow(primera - 1) && area.containsRow(ultima - 1);
	}

	private static boolean contiene(CellRangeAddress area, CellRangeAddress parte) {
		return area.isInRange(parte.getFirstRow(), parte.getFirstColumn()) && area.isInRange(parte.getLastRow(), parte.getLastColumn());
	}

	/** Con toda su combinación: a medias, el texto saldría cortado. */
	private static CellRangeAddress entera(XSSFSheet hoja, int fila, int columna) {
		return hoja.getMergedRegions().stream().filter(r -> r.isInRange(fila, columna)).findFirst().orElse(new CellRangeAddress(fila, fila, columna, columna));
	}
}
