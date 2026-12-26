package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.util.Units;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Los altos de una plantilla, en puntos de la hoja, para decidir dónde se cortan sus páginas.
 *
 * @param encabezado hasta los títulos incluidos
 * @param titulos la fila que se repite en cada página
 * @param filas cada fila de la tabla, hasta los dos responsables incluidos
 * @param pie desde la tabla hasta lo último que se imprime
 * @param util lo que entra en una página con la tabla a todo el ancho del papel
 */
record MedidasHoja(double encabezado, double titulos, List<Double> filas, double pie, double util) {

	/** Márgenes laterales en pulgadas: con menos, muchas impresoras no llegan y la letra casi no crece. */
	static final double LATERAL = 0.25;
	private static final double PUNTOS_POR_PULGADA = 72;
	/** Un carácter de ancho de columna con la letra de base de la plantilla, Arial 11, que exige {@link InspectorCeldas}: 8 píxeles. */
	private static final double PUNTOS_POR_CARACTER = 8 * 0.75;
	/** Ancho y alto en puntos de los papeles admitidos. */
	private static final Map<Short, double[]> PAPELES = Map.of(PrintSetup.A4_PAPERSIZE, new double[] { 595.276, 841.89 },
			PrintSetup.LETTER_PAPERSIZE, new double[] { 612, 792 }, PrintSetup.LEGAL_PAPERSIZE, new double[] { 612, 1008 },
			PrintSetup.A3_PAPERSIZE, new double[] { 841.89, 1190.551 }, PrintSetup.A5_PAPERSIZE, new double[] { 419.528, 595.276 });
	private static final int REDONDEO = 10;

	/** @throws PlantillaNoCompatibleException si el papel es otro, o si lo que va arriba o debajo de la tabla no entra en una página */
	static MedidasHoja de(byte[] plantilla, MapaPlantilla mapa) {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(plantilla))) {
			var hoja = libro.getSheet(mapa.hoja());
			if (hoja == null) {
				throw new PlantillaNoCompatibleException("El libro no tiene la hoja esperada.");
			}
			double tabla = hasta(hoja, mapa.finDeTabla());
			var medidas = new MedidasHoja(hasta(hoja, mapa.titulos()), alto(hoja, mapa.titulos()),
					IntStream.rangeClosed(mapa.primeraFila(), mapa.finDeTabla()).mapToObj(f -> alto(hoja, f)).toList(),
					Math.max(0, fin(hoja) - tabla), util(hoja, mapa));
			double masAlta = medidas.filas().stream().mapToDouble(Double::doubleValue).max().orElseThrow();
			if (Math.max(medidas.encabezado(), medidas.titulos() + medidas.pie()) + masAlta > medidas.util()) {
				throw new PlantillaNoCompatibleException("Lo que va arriba o debajo de la tabla no entra en una página.");
			}
			return medidas;
		} catch (IOException e) {
			throw new PlantillaNoCompatibleException("La plantilla no se puede leer.", e);
		}
	}

	/** La suma de los altos desde la primera fila. */
	private static double hasta(XSSFSheet hoja, int fila) {
		return IntStream.rangeClosed(1, fila).mapToDouble(f -> alto(hoja, f)).sum();
	}

	private static double alto(XSSFSheet hoja, int fila) {
		var r = hoja.getRow(fila - 1);
		return r == null ? hoja.getDefaultRowHeightInPoints() : r.getZeroHeight() ? 0 : r.getHeightInPoints();
	}

	/** Dónde termina lo que se imprime: un texto, un recuadro o una imagen. */
	private static double fin(XSSFSheet hoja) {
		int limite = ultimaQueSeImprime(hoja);
		int ultima = 0;
		var combinadas = hoja.getMergedRegions();
		for (var fila : hoja) {
			for (Cell celda : fila) {
				if (seVe(celda)) {
					ultima = Math.max(ultima, combinadas.stream().filter(r -> r.isInRange(celda)).mapToInt(r -> r.getLastRow() + 1)
							.findFirst().orElse(celda.getRowIndex() + 1));
				}
			}
		}
		double fin = hasta(hoja, Math.min(ultima, limite));
		var dibujos = hoja.getDrawingPatriarch();
		if (dibujos != null) {
			for (var dibujo : dibujos.getShapes()) {
				if (dibujo.getAnchor() instanceof XSSFClientAnchor ancla) {
					fin = Math.max(fin, ancla.getRow2() < limite ? hasta(hoja, ancla.getRow2()) + Units.toPoints(ancla.getDy2()) : hasta(hoja, limite));
				}
			}
		}
		return fin;
	}

	/** Sin un área de impresión se imprime todo. */
	private static int ultimaQueSeImprime(XSSFSheet hoja) {
		var libro = hoja.getWorkbook();
		String area = libro.getPrintArea(libro.getSheetIndex(hoja));
		if (area == null) {
			return Integer.MAX_VALUE;
		}
		// Un área por columnas enteras no nombra ninguna fila: POI devuelve -1.
		return Stream.of(AreaReference.generateContiguous(SpreadsheetVersion.EXCEL2007, area)).mapToInt(a -> a.getLastCell().getRow())
				.map(fila -> fila < 0 ? Integer.MAX_VALUE : fila + 1).max().orElseThrow();
	}

	private static boolean seVe(Cell celda) {
		var estilo = celda.getCellStyle();
		return celda.getCellType() != CellType.BLANK
				|| Stream.of(estilo.getBorderTop(), estilo.getBorderBottom(), estilo.getBorderLeft(), estilo.getBorderRight()).anyMatch(b -> b != BorderStyle.NONE);
	}

	/**
	 * La hoja se achica hasta que entra a lo ancho, y nunca se agranda. Se cuenta solo el ancho de la tabla: si algo sobresale, Excel achica
	 * más y sobra lugar. Con la plantilla de 2026, Excel 16 admite cerca de un 3 % más que esta cuenta.
	 */
	private static double util(XSSFSheet hoja, MapaPlantilla mapa) {
		var pagina = hoja.getPrintSetup();
		double[] papel = PAPELES.get(pagina.getPaperSize());
		if (papel == null) {
			throw new PlantillaNoCompatibleException("La hoja usa un tamaño de papel que el sistema no conoce. Elegí A4 en Excel.");
		}
		double ancho = (pagina.getLandscape() ? papel[1] : papel[0]) - 2 * LATERAL * PUNTOS_POR_PULGADA;
		double alto = (pagina.getLandscape() ? papel[0] : papel[1])
				- (hoja.getMargin(PageMargin.TOP) + hoja.getMargin(PageMargin.BOTTOM)) * PUNTOS_POR_PULGADA;
		var c = mapa.columnas();
		var columnas = Stream.of(c.orden(), c.licencia(), c.numero(), c.funcion(), c.nombre(), c.nacimiento(), c.documento(), c.categoria())
				.mapToInt(FormulaXlsx::columna).summaryStatistics();
		double anchoDeTabla = IntStream.rangeClosed(columnas.getMin(), columnas.getMax()).filter(i -> !hoja.isColumnHidden(i - 1))
				.mapToDouble(i -> hoja.getColumnWidth(i - 1) / 256.0 * PUNTOS_POR_CARACTER).sum();
		return Math.floor(alto * Math.max(1, anchoDeTabla / ancho) / REDONDEO) * REDONDEO;
	}
}
