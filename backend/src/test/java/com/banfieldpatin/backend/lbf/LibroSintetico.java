package com.banfieldpatin.backend.lbf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Libro escrito a mano, parte por parte: ningún dato corresponde a una persona. La hoja «Lista» tiene encabezado, un bloque de
 * deportistas (filas 5 a 8), dos responsables (9 y 10) y una firma (12); «Otra» no debe cambiar nunca.
 */
final class LibroSintetico {

	static final String HOJA = "Lista de prueba";
	static final String PARTE_HOJA = "xl/worksheets/sheet2.xml";
	static final String PARTE_LIBRO = "xl/workbook.xml";
	static final String PARTE_DIBUJO = "xl/drawings/drawing1.xml";
	static final String PARTE_CALCULO = "xl/calcChain.xml";

	private static final String CABECERA = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
	private static final String PRINCIPAL = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
	private static final String RELACION = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
	private static final String PAQUETE = "http://schemas.openxmlformats.org/package/2006/";
	private static final String TIPO = "application/vnd.openxmlformats-officedocument.";

	private final Map<String, byte[]> partes = new LinkedHashMap<>();

	LibroSintetico() {
		parte("[Content_Types].xml", "<Types xmlns=\"" + PAQUETE + "content-types\">"
				+ "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
				+ "<Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/>"
				+ tipo(PARTE_LIBRO, "spreadsheetml.sheet.main+xml") + tipo("xl/worksheets/sheet1.xml", "spreadsheetml.worksheet+xml")
				+ tipo(PARTE_HOJA, "spreadsheetml.worksheet+xml") + tipo("xl/styles.xml", "spreadsheetml.styles+xml")
				+ tipo("xl/sharedStrings.xml", "spreadsheetml.sharedStrings+xml") + tipo(PARTE_CALCULO, "spreadsheetml.calcChain+xml")
				+ tipo(PARTE_DIBUJO, "drawing+xml") + "</Types>");
		parte("_rels/.rels", relaciones(relacion("rId1", "officeDocument", PARTE_LIBRO)));
		parte(PARTE_LIBRO, "<workbook xmlns=\"" + PRINCIPAL + "\" xmlns:r=\"" + RELACION + "\"><workbookPr/>"
				+ "<bookViews><workbookView activeTab=\"0\"/></bookViews><sheets><sheet name=\"Otra\" sheetId=\"7\" r:id=\"rId1\"/>"
				+ "<sheet name=\"" + HOJA + "\" sheetId=\"3\" r:id=\"rId2\"/></sheets><definedNames>"
				+ "<definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">'" + HOJA + "'!$A$1:$F$12</definedName>"
				+ "<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"1\">'" + HOJA + "'!$A:$B,'" + HOJA + "'!$4:$4</definedName>"
				+ "<definedName name=\"Ajeno\">Otra!$A$9</definedName></definedNames></workbook>");
		parte("xl/_rels/workbook.xml.rels", relaciones(relacion("rId1", "worksheet", "worksheets/sheet1.xml")
				+ relacion("rId2", "worksheet", "/" + PARTE_HOJA) + relacion("rId3", "styles", "styles.xml")
				+ relacion("rId4", "sharedStrings", "sharedStrings.xml") + relacion("rId5", "calcChain", "calcChain.xml")));
		parte("xl/worksheets/sheet1.xml", hoja("<sheetData><row r=\"9\"><c r=\"A9\"><v>1</v></c><c r=\"B9\"><f>A9+1</f><v>2</v></c></row></sheetData>"));
		parte(PARTE_HOJA, hoja("<dimension ref=\"A1:F12\"/><sheetViews><sheetView workbookViewId=\"0\"/></sheetViews>"
				+ "<cols><col min=\"1\" max=\"5\" width=\"12\" customWidth=\"1\"/><col min=\"6\" max=\"6\" width=\"9\" style=\"2\" customWidth=\"1\"/></cols>"
				+ "<sheetData><row r=\"2\"><c r=\"B2\" s=\"1\" t=\"s\"><v>0</v></c></row>"
				+ "<row r=\"4\"><c r=\"A4\" t=\"s\"><v>1</v></c><c r=\"F4\"><f>SUM(A5:A8)+COUNTA(C5:C8)</f><v>0</v></c></row>"
				+ fila(5, "<f t=\"shared\" ref=\"B5:B8\" si=\"0\">+D5*$F$4+A$10</f>", 1)
				+ fila(6, "<f t=\"shared\" si=\"0\"/>", 2) + fila(7, "<f t=\"shared\" si=\"0\"/>", 2)
				+ fila(8, "<f t=\"shared\" si=\"0\"/>", 3) + fila(9, "<f>+D9</f>", 1)
				+ "<row r=\"10\" ht=\"20\" customHeight=\"1\" s=\"1\" customFormat=\"1\"><c r=\"A10\" s=\"1\"/><c r=\"D10\" s=\"1\"/></row>"
				+ "<row r=\"12\"><c r=\"A12\" t=\"s\"><v>1</v></c><c r=\"F12\"><f>IF(F4&gt;0,\"A8: \"&amp;A8,'Otra'!B9)</f></c></row></sheetData>"
				+ "<mergeCells count=\"4\"><mergeCell ref=\"B2:F2\"/><mergeCell ref=\"E7:F7\"/><mergeCell ref=\"E8:F8\"/><mergeCell ref=\"A12:C12\"/></mergeCells>"
				+ "<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>"
				+ "<pageSetup orientation=\"landscape\"/><rowBreaks count=\"1\" manualBreakCount=\"1\"><brk id=\"10\" max=\"16383\" man=\"1\"/></rowBreaks>"
				+ "<drawing r:id=\"rId1\"/>"));
		parte("xl/worksheets/_rels/sheet2.xml.rels", relaciones(relacion("rId1", "drawing", "../drawings/drawing1.xml")));
		parte(PARTE_DIBUJO, "<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"" + RELACION + "\">"
				+ "<xdr:oneCellAnchor>" + ancla("from", 0) + "<xdr:ext cx=\"9525\" cy=\"9525\"/>" + imagen(1) + "</xdr:oneCellAnchor>"
				+ "<xdr:twoCellAnchor>" + ancla("from", 5) + ancla("to", 10) + imagen(2) + "</xdr:twoCellAnchor>"
				+ "<xdr:twoCellAnchor editAs=\"oneCell\">" + ancla("from", 5) + ancla("to", 10) + imagen(3) + "</xdr:twoCellAnchor>"
				+ "<xdr:twoCellAnchor editAs=\"oneCell\">" + ancla("from", 10) + ancla("to", 11) + imagen(4) + "</xdr:twoCellAnchor>"
				+ "<xdr:twoCellAnchor editAs=\"absolute\">" + ancla("from", 10) + ancla("to", 11) + imagen(5) + "</xdr:twoCellAnchor></xdr:wsDr>");
		parte("xl/drawings/_rels/drawing1.xml.rels", relaciones(relacion("rId1", "image", "../media/image1.png")));
		partes.put("xl/media/image1.png", java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="));
		parte("xl/styles.xml", "<styleSheet xmlns=\"" + PRINCIPAL + "\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
				+ "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
				+ "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"4\"><xf/>"
				+ "<xf applyAlignment=\"1\"><alignment horizontal=\"center\"/></xf><xf numFmtId=\"14\" applyNumberFormat=\"1\"/>"
				+ "<xf applyAlignment=\"1\"><alignment horizontal=\"right\"/></xf></cellXfs></styleSheet>");
		parte("xl/sharedStrings.xml", "<sst xmlns=\"" + PRINCIPAL + "\" count=\"3\" uniqueCount=\"2\"><si><t>Título</t></si><si><t>Rótulo</t></si></sst>");
		parte(PARTE_CALCULO, "<calcChain xmlns=\"" + PRINCIPAL + "\"><c r=\"B9\" i=\"7\"/><c r=\"F12\" i=\"3\"/><c r=\"B9\"/><c r=\"B5\"/><c r=\"F4\"/></calcChain>");
	}

	/** Reemplaza un texto que debe existir: una prueba no puede quedar probando otra cosa por un error de escritura. */
	LibroSintetico cambiar(String parte, String antes, String despues) {
		String contenido = new String(partes.get(parte), StandardCharsets.UTF_8);
		if (!contenido.contains(antes)) {
			throw new IllegalArgumentException("No está en " + parte + ": " + antes);
		}
		partes.put(parte, contenido.replace(antes, despues).getBytes(StandardCharsets.UTF_8));
		return this;
	}

	LibroSintetico agregar(String nombre, byte[] contenido) {
		partes.put(nombre, contenido);
		return this;
	}

	byte[] bytes() {
		return zip(partes);
	}

	static byte[] zip(Map<String, byte[]> partes) {
		var salida = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(salida)) {
			for (var parte : partes.entrySet()) {
				zip.putNextEntry(new ZipEntry(parte.getKey()));
				zip.write(parte.getValue());
				zip.closeEntry();
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return salida.toByteArray();
	}

	static Map<String, byte[]> abrir(byte[] libro) throws IOException {
		Map<String, byte[]> partes = new LinkedHashMap<>();
		try (var zip = new ZipInputStream(new ByteArrayInputStream(libro))) {
			for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
				partes.put(entrada.getName(), zip.readAllBytes());
			}
		}
		return partes;
	}

	private void parte(String nombre, String xml) {
		partes.put(nombre, (CABECERA + xml).getBytes(StandardCharsets.UTF_8));
	}

	private static String hoja(String contenido) {
		return "<worksheet xmlns=\"" + PRINCIPAL + "\" xmlns:r=\"" + RELACION + "\" xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\""
				+ " mc:Ignorable=\"x14ac\" xmlns:x14ac=\"http://schemas.microsoft.com/office/spreadsheetml/2009/9/ac\">" + contenido + "</worksheet>";
	}

	/** Orden, licencia (fórmula), nombre, documento, nacimiento y una columna combinada en las filas 7 y 8. */
	private static String fila(int n, String formula, int estilo) {
		return "<row r=\"" + n + "\" spans=\"1:5\" ht=\"" + (20 + n) + "\" customHeight=\"1\" x14ac:dyDescent=\"0.25\"><c r=\"A" + n + "\" s=\"" + estilo + "\"><v>"
				+ (n - 4) + "</v></c><c r=\"B" + n + "\" s=\"" + estilo + "\">" + formula + "<v>0</v></c><c r=\"C" + n + "\" s=\"" + estilo
				+ "\"/><c r=\"D" + n + "\" s=\"" + estilo + "\"/><c r=\"E" + n + "\" s=\"2\"/></row>";
	}

	private static String tipo(String parte, String tipo) {
		return "<Override PartName=\"/" + parte + "\" ContentType=\"" + TIPO + tipo + "\"/>";
	}

	private static String relaciones(String contenido) {
		return "<Relationships xmlns=\"" + PAQUETE + "relationships\">" + contenido + "</Relationships>";
	}

	private static String relacion(String id, String tipo, String destino) {
		return "<Relationship Id=\"" + id + "\" Type=\"" + RELACION + "/" + tipo + "\" Target=\"" + destino + "\"/>";
	}

	/** {@code fila} desde 0, como en el dibujo. */
	private static String ancla(String extremo, int fila) {
		return "<xdr:" + extremo + "><xdr:col>1</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>" + fila + "</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:" + extremo + ">";
	}

	private static String imagen(int id) {
		return "<xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"" + id + "\" name=\"Imagen " + id + "\"/><xdr:cNvPicPr/></xdr:nvPicPr><xdr:blipFill><a:blip r:embed=\"rId1\"/>"
				+ "<a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/>";
	}
}
