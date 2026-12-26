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
 * literales, nunca como fórmulas; si no caben, el bloque de deportistas crece y todo lo que sigue se desplaza. Nacional usa la
 * edición selectiva de {@link ListaNacional}; APM sigue acá hasta contar con su plantilla en blanco.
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
		return switch (lista.formato()) {
			case APM -> apm(plantilla, lista, emision);
			case NACIONAL -> ListaNacional.escribir(plantilla.abrir(), plantilla.mapa, lista, emision);
		};
	}

	/** Sobre una plantilla cargada por ADMIN. */
	static byte[] escribir(byte[] plantilla, MapaPlantilla mapa, VistaPreviaLista lista, LocalDate emision) {
		if (!lista.exportable()) {
			throw new IllegalArgumentException("La lista tiene datos faltantes.");
		}
		return switch (lista.formato()) {
			// Su generador depende de la plantilla que trae el sistema.
			case APM -> throw new PlantillaNoCompatibleException("El sistema todavía no completa plantillas APM.");
			case NACIONAL -> ListaNacional.escribir(plantilla, mapa, lista, emision);
		};
	}

	private static byte[] apm(PlantillaAnual plantilla, VistaPreviaLista lista, LocalDate emision) throws IOException {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(plantilla.abrir()));
				var salida = new ByteArrayOutputStream()) {
			apm(libro.getSheet(plantilla.hoja), plantilla, lista, emision);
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

	static String evento(VistaPreviaLista lista) {
		return lista.evento() + " - " + FECHA.format(lista.fechaEvento());
	}

	static String categoria(ParticipanteLista p) {
		return p.categoria().nombre() + " " + p.rama() + " " + p.divisional();
	}

	static ResponsableRespuesta responsable(VistaPreviaLista lista, FuncionResponsable funcion) {
		return lista.responsables().stream().filter(r -> r.funcion() == funcion).findFirst().orElseThrow();
	}
}
