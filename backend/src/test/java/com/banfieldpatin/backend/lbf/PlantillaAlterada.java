package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/** La plantilla oficial con cambios hechos directamente en sus partes, para armar lo que ninguna biblioteca escribiría. Todo es inventado. */
final class PlantillaAlterada {

	static final String FEDERADOS = "xl/worksheets/sheet1.xml";
	static final String INTERMEDIA = "xl/worksheets/sheet2.xml";
	static final String INSTRUCTIVO = "xl/worksheets/sheet3.xml";
	static final String LIBRO = "xl/workbook.xml";
	static final String TEXTOS = "xl/sharedStrings.xml";
	static final String DIBUJO = "xl/drawings/drawing2.xml";
	static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
	/** Se busca en cada mensaje: nada de lo que trae el archivo se repite. */
	static final String PERSONA = "Inventada";

	private PlantillaAlterada() {
	}

	static void rechaza(RevisionPlantilla revision, Motivo motivo, String mensaje) {
		assertThat(revision.admitida()).isFalse();
		assertThat(revision.rechazos()).anySatisfy(h -> {
			assertThat(h.motivo()).isEqualTo(motivo);
			assertThat(h.mensaje()).contains(mensaje);
		});
		assertThat(revision.toString().toLowerCase(java.util.Locale.ROOT)).doesNotContain(PERSONA.toLowerCase(java.util.Locale.ROOT)).doesNotContain("99000001");
	}

	static Map<String, byte[]> oficial() throws Exception {
		return LibroSintetico.abrir(PlantillaAnual.NACIONAL_2026.abrir());
	}

	static String texto(Map<String, byte[]> partes, String parte) {
		return new String(partes.get(parte), StandardCharsets.UTF_8);
	}

	/** Solo la primera vez que aparece, que tiene que existir. */
	static void cambiar(Map<String, byte[]> partes, String parte, String antes, String despues) {
		String contenido = texto(partes, parte);
		assertThat(contenido).as(parte).contains(antes);
		partes.put(parte, contenido.replaceFirst(Pattern.quote(antes), java.util.regex.Matcher.quoteReplacement(despues)).getBytes(StandardCharsets.UTF_8));
	}

	static void propiedades(Map<String, byte[]> partes, String nucleo, String extendidas) {
		partes.put("docProps/core.xml", ("<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" "
				+ "xmlns:dcterms=\"http://purl.org/dc/terms/\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">" + nucleo + "</cp:coreProperties>").getBytes(StandardCharsets.UTF_8));
		partes.put("docProps/app.xml", ("<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\" "
				+ "xmlns:vt=\"http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes\">" + extendidas + "</Properties>").getBytes(StandardCharsets.UTF_8));
		cambiar(partes, "[Content_Types].xml", "</Types>", "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
				+ "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/></Types>");
		cambiar(partes, "_rels/.rels", "</Relationships>", "<Relationship Id=\"rId98\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
				+ "<Relationship Id=\"rId99\" Type=\"" + R + "/extended-properties\" Target=\"docProps/app.xml\"/></Relationships>");
	}

	static void conImpresora(Map<String, byte[]> partes, String nombre) {
		partes.put("xl/printerSettings/printerSettings1.bin", nombre.getBytes(StandardCharsets.UTF_16LE));
		cambiar(partes, "[Content_Types].xml", "</Types>", "<Default Extension=\"bin\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.printerSettings\"/></Types>");
		cambiar(partes, "xl/worksheets/_rels/sheet2.xml.rels", "</Relationships>", "<Relationship Id=\"rId99\" Type=\"" + R + "/printerSettings\" Target=\"../printerSettings/printerSettings1.bin\"/></Relationships>");
	}

	static byte[] unir(byte[]... tramos) {
		var salida = new ByteArrayOutputStream();
		for (byte[] tramo : tramos) {
			salida.writeBytes(tramo);
		}
		return salida.toByteArray();
	}
}
