package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/**
 * Escribe una lista exportable sobre una copia de la plantilla oficial de su formato. Los datos entran como valores
 * literales, nunca como fórmulas; si no caben, el bloque de deportistas crece y todo lo que sigue se desplaza.
 */
final class ListaExcel {

	private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private ListaExcel() {
	}

	static byte[] escribir(VistaPreviaLista lista, LocalDate emision) throws IOException {
		if (!lista.exportable()) {
			throw new IllegalArgumentException("La lista tiene datos faltantes.");
		}
		var plantilla = PlantillaAnual.para(lista.temporada(), lista.formato());
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(plantilla.abrir()));
				var salida = new ByteArrayOutputStream()) {
			Sheet hoja = libro.getSheet(plantilla.hoja);
			switch (lista.formato()) {
				case APM -> apm(hoja, plantilla, lista, emision);
				case NACIONAL -> nacional(hoja, plantilla, lista, emision);
			}
			libro.write(salida);
			return salida.toByteArray();
		}
	}

	private static void apm(Sheet hoja, PlantillaAnual plantilla, VistaPreviaLista lista, LocalDate emision) {
		fecha(celda(hoja, 6, 'D'), emision);
		celda(hoja, 7, 'D').setCellValue(evento(lista));
		celda(hoja, 8, 'D').setCellValue(lista.organizador());
		int extra = ampliar(hoja, plantilla, lista.participantes().size());
		int fila = plantilla.primeraFila;
		int orden = 1;
		for (ParticipanteLista p : lista.participantes()) {
			celda(hoja, fila, 'A').setCellValue(orden++);
			numero(celda(hoja, fila, 'C'), p.numeroCorredor());
			celda(hoja, fila, 'D').setCellValue(p.apellido() + " " + p.nombre());
			ajustada(celda(hoja, fila, 'E'), categoria(p));
			celda(hoja, fila, 'F').setCellValue(lista.institucion());
			fecha(celda(hoja, fila, 'G'), p.fechaNacimiento());
			numero(celda(hoja, fila, 'H'), p.dni());
			fila++;
		}
		responsableApm(hoja, 15 + extra, responsable(lista, FuncionResponsable.DELEGADO), "DELEG");
		responsableApm(hoja, 17 + extra, responsable(lista, FuncionResponsable.ENTRENADOR), "TECN");
	}

	/**
	 * Siempre la hoja Intermedia. La columna de licencia es la fórmula de la plantilla (copia el DNI) y no se escribe a mano;
	 * la de función queda vacía para los deportistas.
	 */
	private static void nacional(Sheet hoja, PlantillaAnual plantilla, VistaPreviaLista lista, LocalDate emision) {
		fecha(celda(hoja, 6, 'E'), emision);
		celda(hoja, 7, 'E').setCellValue(lista.institucion());
		celda(hoja, 8, 'E').setCellValue(evento(lista));
		celda(hoja, 9, 'E').setCellValue(lista.organizador());
		if (lista.categoriaEncabezado() != null) {
			celda(hoja, 11, 'E').setCellValue(lista.categoriaEncabezado());
		}
		int primera = plantilla.primeraFila;
		// Entrenador y delegado ocupan las dos filas que siguen al bloque original y también llevan la fórmula.
		int tecnico = primera + plantilla.capacidadInicial;
		for (int fila = primera; fila <= tecnico + 1; fila++) {
			celda(hoja, fila, 'B').removeFormula();
		}
		int extra = ampliar(hoja, plantilla, lista.participantes().size());
		for (int fila = primera; fila <= tecnico + 1 + extra; fila++) {
			celda(hoja, fila, 'B').setCellFormula("+G" + fila);
		}
		int filas = Math.max(plantilla.capacidadInicial, lista.participantes().size());
		for (int i = 0; i < filas; i++) {
			Cell orden = celda(hoja, primera + i, 'A');
			orden.setCellValue(i + 1);
			reducida(orden, orden.getCellStyle().getDataFormat());
		}
		int fila = primera;
		for (ParticipanteLista p : lista.participantes()) {
			numero(celda(hoja, fila, 'C'), p.numeroCorredor());
			celda(hoja, fila, 'E').setCellValue(p.apellido() + " " + p.nombre());
			nacimiento(celda(hoja, fila, 'F'), p.fechaNacimiento());
			numero(celda(hoja, fila, 'G'), p.dni());
			celda(hoja, fila, 'H').setCellValue(categoria(p));
			fila++;
		}
		responsableNacional(hoja, tecnico + extra, responsable(lista, FuncionResponsable.ENTRENADOR));
		responsableNacional(hoja, tecnico + 1 + extra, responsable(lista, FuncionResponsable.DELEGADO));
		hoja.getWorkbook().getCreationHelper().createFormulaEvaluator().evaluateAll();
		var libro = hoja.getWorkbook();
		libro.setActiveSheet(libro.getSheetIndex(hoja));
		libro.setSelectedTab(libro.getSheetIndex(hoja));
	}

	/** La plantilla trae mes/día/año con dos cifras; la lista se presenta día primero y con el año completo, en toda la columna. */
	private static void nacimiento(Cell celda, LocalDate valor) {
		celda.setCellValue(valor);
		reducida(celda, celda.getSheet().getWorkbook().createDataFormat().getFormat("dd/mm/yyyy"));
	}

	/**
	 * Si el número o la fecha no entra en el ancho de la plantilla, Excel muestra ######## en lugar del dato: el texto se reduce
	 * hasta entrar, sin cambiar anchos ni la paginación.
	 */
	private static void reducida(Cell celda, short formato) {
		CellStyle actual = celda.getCellStyle();
		if (actual.getDataFormat() != formato || !actual.getShrinkToFit()) {
			CellStyle estilo = celda.getSheet().getWorkbook().createCellStyle();
			estilo.cloneStyleFrom(actual);
			estilo.setDataFormat(formato);
			estilo.setShrinkToFit(true);
			celda.setCellStyle(estilo);
		}
	}

	private static void responsableNacional(Sheet hoja, int fila, ResponsableRespuesta persona) {
		celda(hoja, fila, 'E').setCellValue(persona.apellido() + " " + persona.nombre());
		nacimiento(celda(hoja, fila, 'F'), persona.fechaNacimiento());
		numero(celda(hoja, fila, 'G'), persona.dni());
	}

	private static void responsableApm(Sheet hoja, int fila, ResponsableRespuesta persona, String funcion) {
		celda(hoja, fila, 'D').setCellValue(persona.apellido() + " " + persona.nombre());
		celda(hoja, fila, 'E').setCellValue(funcion);
		fecha(celda(hoja, fila, 'G'), persona.fechaNacimiento());
		numero(celda(hoja, fila, 'H'), persona.dni());
	}

	/** Abre las filas que falten después del bloque, con el alto y los estilos de su última fila. Devuelve cuántas. */
	private static int ampliar(Sheet hoja, PlantillaAnual plantilla, int cantidad) {
		int extra = Math.max(0, cantidad - plantilla.capacidadInicial);
		if (extra == 0) {
			return 0;
		}
		// Índices desde 0: la última fila del bloque y la primera que hay que correr.
		int ultima = plantilla.primeraFila + plantilla.capacidadInicial - 2;
		hoja.shiftRows(ultima + 1, hoja.getLastRowNum(), extra, true, false);
		// shiftRows deja desactualizado el contador de combinaciones.
		if (hoja instanceof XSSFSheet xssf && xssf.getCTWorksheet().isSetMergeCells()) {
			var combinadas = xssf.getCTWorksheet().getMergeCells();
			combinadas.setCount(combinadas.sizeOfMergeCellArray());
		}
		Row modelo = hoja.getRow(ultima);
		for (int i = 1; i <= extra; i++) {
			Row nueva = hoja.getRow(ultima + i) == null ? hoja.createRow(ultima + i) : hoja.getRow(ultima + i);
			nueva.setHeight(modelo.getHeight());
			for (Cell origen : modelo) {
				nueva.getCell(origen.getColumnIndex(), Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
						.setCellStyle(origen.getCellStyle());
			}
		}
		return extra;
	}

	/**
	 * El texto completo no entra en la columna de la plantilla: se parte en líneas y la fila crece, sin cambiar anchos
	 * ni la paginación.
	 */
	private static void ajustada(Cell celda, String texto) {
		celda.setCellValue(texto);
		Sheet hoja = celda.getSheet();
		if (!celda.getCellStyle().getWrapText()) {
			CellStyle estilo = hoja.getWorkbook().createCellStyle();
			estilo.cloneStyleFrom(celda.getCellStyle());
			estilo.setWrapText(true);
			celda.setCellStyle(estilo);
		}
		// Se estima por caracteres, con margen: entran menos que el ancho nominal en mayúsculas o negrita.
		int porLinea = Math.max(1, hoja.getColumnWidth(celda.getColumnIndex()) / 256 - 2);
		int lineas = 1;
		int usados = 0;
		for (String palabra : texto.split(" ")) {
			if (usados > 0 && usados + 1 + palabra.length() > porLinea) {
				lineas++;
				usados = 0;
			}
			usados += (usados > 0 ? 1 : 0) + palabra.length();
		}
		Row fila = celda.getRow();
		float alto = lineas * hoja.getWorkbook().getFontAt(celda.getCellStyle().getFontIndex()).getFontHeightInPoints() * 1.35f;
		if (alto > fila.getHeightInPoints()) {
			fila.setHeightInPoints(alto);
		}
	}

	/** {@code fila} y {@code columna} como se ven en la planilla. */
	private static Cell celda(Sheet hoja, int fila, char columna) {
		Row r = hoja.getRow(fila - 1) == null ? hoja.createRow(fila - 1) : hoja.getRow(fila - 1);
		return r.getCell(columna - 'A', Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
	}

	/** Conserva el formato de fecha de la plantilla; solo lo agrega donde la celda no tiene uno. */
	private static void fecha(Cell celda, LocalDate valor) {
		celda.setCellValue(valor);
		if (!DateUtil.isCellDateFormatted(celda)) {
			Workbook libro = celda.getSheet().getWorkbook();
			CellStyle estilo = libro.createCellStyle();
			estilo.cloneStyleFrom(celda.getCellStyle());
			DataFormat formato = libro.createDataFormat();
			estilo.setDataFormat(formato.getFormat("dd/mm/yyyy"));
			celda.setCellStyle(estilo);
		}
	}

	/** Número cuando lo es sin perder ceros a la izquierda; si no, texto. */
	private static void numero(Cell celda, String valor) {
		if (valor == null) {
			celda.setBlank();
		} else if (valor.matches("[1-9][0-9]{0,14}")) {
			celda.setCellValue(Long.parseLong(valor));
		} else {
			celda.setCellValue(valor);
		}
	}

	private static String evento(VistaPreviaLista lista) {
		return lista.evento() + " - " + FECHA.format(lista.fechaEvento());
	}

	private static String categoria(ParticipanteLista p) {
		return p.categoria().nombre() + " " + p.rama() + " " + p.divisional();
	}

	private static ResponsableRespuesta responsable(VistaPreviaLista lista, FuncionResponsable funcion) {
		return lista.responsables().stream().filter(r -> r.funcion() == funcion).findFirst().orElseThrow();
	}
}
