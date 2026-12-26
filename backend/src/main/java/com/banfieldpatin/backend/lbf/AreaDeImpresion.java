package com.banfieldpatin.backend.lbf;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/** Qué parte de una hoja se imprime. Excel no avisa de lo que queda afuera: la lista saldría incompleta sin que nadie lo note. */
final class AreaDeImpresion {

	private static final SpreadsheetVersion EXCEL = SpreadsheetVersion.EXCEL2007;

	private AreaDeImpresion() {
	}

	/** Vacío si no hay ninguna definida: se imprime todo. */
	static List<CellRangeAddress> de(XSSFSheet hoja) {
		var libro = hoja.getWorkbook();
		String area = libro.getPrintArea(libro.getSheetIndex(hoja));
		return area == null ? List.of() : Stream.of(AreaReference.generateContiguous(EXCEL, area)).map(AreaDeImpresion::rango).toList();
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
		if (area.getFirstColumn() > columnas.getMin() || area.getLastColumn() < columnas.getMax()) {
			faltan.add("columnas de la tabla");
		}
		return faltan;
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
