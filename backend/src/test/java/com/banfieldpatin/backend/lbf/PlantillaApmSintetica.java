package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.stream.IntStream;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Plantilla APM inventada, con los rótulos oficiales en otra posición: {@code filas} más abajo, {@code columnas} más a la derecha y con lugar
 * para {@code capacidad} deportistas. Como la oficial, no numera las filas ni nombra a los responsables: la tabla se reconoce por sus
 * recuadros. Sin datos de personas. Las filas y columnas de los métodos se cuentan desde 1, como en la planilla.
 */
final class PlantillaApmSintetica {

	static final String HOJA = "LBF APM 2026";
	private static final String[] ENCABEZADO = { "FECHA DE EMISION", "EVENTO Y FECHA ", "ORGANIZADOR" };
	private static final String[] COLUMNAS = { " LIC / SEG", "Nº DEP", "APELLIDO Y NOMBRE", "CATEGORIA", "CLUB", "FECHA NAC", "NUM DNI" };
	private static final double[] ANCHOS = { 2.75, 11, 8.25, 38.63, 11.13, 14, 12.25, 12.13 };
	private static final int TITULOS = 9;
	private static final int PRIMERA = 11;
	private static final int RESPONSABLES = 3;
	private static final byte[] LOGO = logo();

	private final int filas;
	private final int columnas;
	private final int capacidad;

	PlantillaApmSintetica(int filas, int columnas, int capacidad) {
		this.filas = filas;
		this.columnas = columnas;
		this.capacidad = capacidad;
	}

	byte[] bytes() {
		return bytes((hoja, libro) -> { });
	}

	/** {@code cambio} recibe la hoja de carga ya armada. */
	byte[] bytes(PlantillaSintetica.Cambio cambio) {
		return bytes(true, cambio);
	}

	/** Como la deja el inspector de documentos de Excel si se le permite quitar las hojas ocultas. */
	byte[] sinHojaOculta() {
		return bytes(false, (hoja, libro) -> { });
	}

	private byte[] bytes(boolean conHojaOculta, PlantillaSintetica.Cambio cambio) {
		try (var libro = new XSSFWorkbook(); var salida = new ByteArrayOutputStream()) {
			libro.getFontAt(0).setFontName("Arial");
			libro.getFontAt(0).setFontHeightInPoints((short) 10);
			var hoja = libro.createSheet(HOJA);
			armar(libro, hoja);
			if (conHojaOculta) {
				var auxiliar = libro.createSheet("Hoja1");
				PlantillaSintetica.celda(auxiliar, "A3").setCellValue("Deportista");
				PlantillaSintetica.celda(auxiliar, "C3").setCellValue(1);
				PlantillaSintetica.celda(auxiliar, "C4").setCellFormula("C3+1");
				libro.setSheetVisibility(1, SheetVisibility.HIDDEN);
			}
			libro.getProperties().getCoreProperties().setCreator(null);
			cambio.aplicar(hoja, libro);
			libro.write(salida);
			return salida.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** La oficial, abierta y vuelta a guardar con un cambio. */
	static byte[] oficial(PlantillaSintetica.Cambio cambio) throws IOException {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(PlantillaAnual.APM_2026.abrir())); var salida = new ByteArrayOutputStream()) {
			libro.getProperties().getCoreProperties().setCreator(null);
			cambio.aplicar(libro.getSheet(HOJA), libro);
			libro.write(salida);
			return salida.toByteArray();
		}
	}

	private void armar(XSSFWorkbook libro, XSSFSheet hoja) {
		var arial = estilo(libro, "Arial");
		var recuadro = estilo(libro, "Calibri");
		for (var borde : List.<java.util.function.Consumer<BorderStyle>>of(recuadro::setBorderTop, recuadro::setBorderBottom, recuadro::setBorderLeft, recuadro::setBorderRight)) {
			borde.accept(BorderStyle.THIN);
		}
		texto(hoja, arial, 5, 4, "LISTA DE BUENA FE  ESCUELA-TRANSICION-INTERMEDIA-FEDERADOS");
		for (int i = 0; i < ENCABEZADO.length; i++) {
			texto(hoja, arial, 6 + i, 2, ENCABEZADO[i]);
			combinar(hoja, 6 + i, 2, 3);
			combinar(hoja, 6 + i, 4, 8);
		}
		var fecha = estilo(libro, "Arial");
		fecha.setDataFormat(libro.createDataFormat().getFormat("d/m/yyyy"));
		hoja.getRow(5 + filas).createCell(3 + columnas).setCellStyle(fecha);
		for (int i = 0; i < COLUMNAS.length; i++) {
			texto(hoja, recuadro, TITULOS, 2 + i, COLUMNAS[i]);
		}
		int fin = PRIMERA + capacidad + RESPONSABLES - 1;
		IntStream.rangeClosed(PRIMERA, fin).forEach(fila -> IntStream.rangeClosed(1, 8).forEach(columna -> texto(hoja, columna == 1 ? arial : recuadro, fila, columna, null)));
		texto(hoja, arial, fin + 2, 3, "FIRMA");
		texto(hoja, arial, fin + 3, 3, "SECRETARIO/A CLUB");
		texto(hoja, arial, fin + 5, 2, "PSIQUICAMENTE, PARA LA PRACTICA ACTIVA DE ESTE DEPORTE Y CUENTAN CON SEGURO CON POLIZA VIGENTE.");
		IntStream.range(0, ANCHOS.length).forEach(i -> hoja.setColumnWidth(i + columnas, (int) Math.round(ANCHOS[i] * 256)));
		hoja.getPrintSetup().setLandscape(true);
		hoja.createDrawingPatriarch().createPicture(new XSSFClientAnchor(0, 0, 0, 0, 1, 0, 2, 2), libro.addPicture(LOGO, Workbook.PICTURE_TYPE_JPEG));
	}

	private static CellStyle estilo(XSSFWorkbook libro, String letra) {
		XSSFFont fuente = libro.createFont();
		fuente.setFontName(letra);
		fuente.setFontHeightInPoints((short) 10);
		var estilo = libro.createCellStyle();
		estilo.setFont(fuente);
		return estilo;
	}

	private void texto(XSSFSheet hoja, CellStyle estilo, int fila, int columna, String texto) {
		var f = hoja.getRow(fila + filas - 1) == null ? hoja.createRow(fila + filas - 1) : hoja.getRow(fila + filas - 1);
		var celda = f.createCell(columna + columnas - 1);
		celda.setCellStyle(estilo);
		if (texto != null) {
			celda.setCellValue(texto);
		}
	}

	private void combinar(XSSFSheet hoja, int fila, int desde, int hasta) {
		hoja.addMergedRegion(new CellRangeAddress(fila + filas - 1, fila + filas - 1, desde + columnas - 1, hasta + columnas - 1));
	}

	private static byte[] logo() {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(PlantillaAnual.APM_2026.abrir()))) {
			return libro.getAllPictures().getFirst().getData();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
