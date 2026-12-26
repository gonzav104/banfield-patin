package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Plantilla Nacional inventada, con los rótulos oficiales en otra posición: {@code filas} más abajo, {@code columnas} más a la derecha y
 * con otra capacidad. Sin datos de personas. Las filas y columnas de los métodos se cuentan desde 1, como en la planilla.
 */
final class PlantillaSintetica {

	static final String HOJA = "LBF_Modelo_Intermedia";
	private static final String[] ENCABEZADO = { "FECHA DE EMISION", "INSTITUCION PARTICIPANTE", "EVENTO Y FECHA REALIZACION", "ORGANIZADOR",
			"DISCIPLINA", "CATEGORIA" };
	private static final String[] COLUMNAS = { "LICENCIA Nº", "Nº", "FUNCION", "APELLIDO Y NOMBRE", "F. NAC.", "DNI", "CATEGORIA" };

	interface Cambio {
		void aplicar(XSSFSheet hoja, XSSFWorkbook libro);
	}

	private final int filas;
	private final int columnas;
	private final int capacidad;

	PlantillaSintetica(int filas, int columnas, int capacidad) {
		this.filas = filas;
		this.columnas = columnas;
		this.capacidad = capacidad;
	}

	/** {@code cambio} recibe la hoja Intermedia ya armada. */
	byte[] bytes(Cambio cambio) {
		try (var libro = new XSSFWorkbook(); var salida = new ByteArrayOutputStream()) {
			libro.getFontAt(0).setFontName("Arial");
			libro.getFontAt(0).setFontHeightInPoints((short) 11);
			armar(libro, libro.createSheet("LBF_Modelo_Federados_"), "LISTA  DE  BUENA  FE – FEDERADOS");
			var hoja = libro.createSheet(HOJA);
			armar(libro, hoja, "LISTA  DE  BUENA  FE - INTERMEDIA");
			libro.createSheet("INSTRUCTIVO").createRow(0).createCell(0).setCellValue("INSTRUCTIVO");
			libro.getProperties().getCoreProperties().setCreator(null);
			cambio.aplicar(hoja, libro);
			libro.write(salida);
			return salida.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	byte[] bytes() {
		return bytes((hoja, libro) -> { });
	}

	static XSSFCell celda(XSSFSheet hoja, String referencia) {
		var r = new org.apache.poi.ss.util.CellReference(referencia);
		var fila = hoja.getRow(r.getRow()) == null ? hoja.createRow(r.getRow()) : hoja.getRow(r.getRow());
		return fila.getCell(r.getCol()) == null ? fila.createCell(r.getCol()) : fila.getCell(r.getCol());
	}

	private void armar(XSSFWorkbook libro, XSSFSheet hoja, String titulo) {
		var letra = libro.createFont();
		letra.setFontName("Arial");
		letra.setFontHeightInPoints((short) 12);
		var estilo = libro.createCellStyle();
		estilo.setFont(letra);
		// Licencia en la columna 2 y el orden, sin rótulo, a su izquierda.
		texto(hoja, estilo, 5, 5, titulo);
		for (int i = 0; i < ENCABEZADO.length; i++) {
			texto(hoja, estilo, 6 + i, 2, ENCABEZADO[i]);
			combinar(hoja, 6 + i, 2, 4);
			combinar(hoja, 6 + i, 5, 8);
		}
		var fecha = libro.createCellStyle();
		fecha.setFont(letra);
		fecha.setDataFormat(libro.createDataFormat().getFormat("d/m/yyyy"));
		celda(hoja, fecha, 6, 5);
		texto(hoja, estilo, 10, 5, "PATIN   CARRERA");
		for (int i = 0; i < COLUMNAS.length; i++) {
			texto(hoja, estilo, 12, 2 + i, COLUMNAS[i]);
		}
		for (int i = 0; i < capacidad + 2; i++) {
			for (int c = 1; c <= 8; c++) {
				celda(hoja, estilo, 13 + i, c);
			}
			if (i < capacidad) {
				celda(hoja, estilo, 13 + i, 1).setCellValue(i + 1);
			}
			celda(hoja, estilo, 13 + i, 2).setCellFormula("+" + celda(hoja, estilo, 13 + i, 7).getReference());
		}
		texto(hoja, estilo, 13 + capacidad, 4, "TECNICO/A");
		texto(hoja, estilo, 14 + capacidad, 4, "DELEGADO/A");
		texto(hoja, estilo, 17 + capacidad, 4, "FIRMA");
		hoja.setColumnWidth(5 + columnas - 1, (int) Math.round(37.38 * 256));
		hoja.getPrintSetup().setPaperSize(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE);
	}

	private void texto(XSSFSheet hoja, CellStyle estilo, int fila, int columna, String texto) {
		celda(hoja, estilo, fila, columna).setCellValue(texto);
	}

	private void combinar(XSSFSheet hoja, int fila, int desde, int hasta) {
		hoja.addMergedRegion(new CellRangeAddress(fila + filas - 1, fila + filas - 1, desde + columnas - 1, hasta + columnas - 1));
	}

	private XSSFCell celda(XSSFSheet hoja, CellStyle estilo, int fila, int columna) {
		var referencia = new org.apache.poi.ss.util.CellReference(fila + filas - 1, columna + columnas - 1).formatAsString();
		var celda = celda(hoja, referencia);
		celda.setCellStyle(estilo);
		return celda;
	}
}
