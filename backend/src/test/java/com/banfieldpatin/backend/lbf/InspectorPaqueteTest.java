package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.lbf.PlantillaAlterada.DIBUJO;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.INSTRUCTIVO;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.INTERMEDIA;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.LIBRO;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.PERSONA;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.R;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.TEXTOS;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.cambiar;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.conImpresora;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.oficial;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.propiedades;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.rechaza;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.texto;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.unir;
import static com.banfieldpatin.backend.lbf.PlantillaSintetica.celda;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/** Qué se rechaza y qué se avisa mirando solo las partes del archivo, antes de abrirlo como libro. */
class InspectorPaqueteTest {

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = { "autor|<dc:creator>Persona Inventada</dc:creator>|", "último usuario|<cp:lastModifiedBy>Persona Inventada</cp:lastModifiedBy>|",
			"título|<dc:title>Lista de Inventada</dc:title>|", "empresa|<dc:creator/>|<Company>Club Inventada</Company>",
			"responsable|<dc:creator/>|<Manager>Persona Inventada</Manager>",
			"títulos viejos|<dc:creator/>|<TitlesOfParts><vt:vector size=\"1\" baseType=\"lpstr\"><vt:lpstr>Inventada</vt:lpstr></vt:vector></TitlesOfParts>" })
	void rechazaPropiedadesConNombres(String caso, String nucleo, String extendidas) throws Exception {
		var partes = oficial();
		propiedades(partes, nucleo, extendidas == null ? "" : extendidas);
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "Inspeccionar documento");
	}

	/** Excel anota la carpeta donde se guardó, que suele llevar el nombre de la persona. */
	@Test
	void rechazaLaRutaDeLaCarpetaYElUsuarioQueReservoElArchivo() throws Exception {
		var partes = oficial();
		cambiar(partes, LIBRO, "<workbookPr/>", "<workbookPr/><mc:AlternateContent><mc:Choice Requires=\"x15\"><x15ac:absPath url=\"C:\\Users\\Inventada\\\" "
				+ "xmlns:x15ac=\"http://schemas.microsoft.com/office/spreadsheetml/2010/11/ac\"/></mc:Choice></mc:AlternateContent>");
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "carpeta");
		partes = oficial();
		cambiar(partes, LIBRO, "<workbookPr/>", "<fileSharing userName=\"Inventada\"/><workbookPr/>");
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "usuario");
	}

	/** Vaciar una lista usada no alcanza: los textos borrados pueden seguir en la tabla compartida. */
	@Test
	void rechazaTextosQueYaNoUsaNingunaCelda() throws Exception {
		var partes = oficial();
		partes.put(TEXTOS, texto(partes, TEXTOS).replace("</sst>", "<si><t>Persona Inventada</t></si><si><t>Otra Inventada</t></si></sst>").getBytes(StandardCharsets.UTF_8));
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "2 textos");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"comentario en el XML|xl/worksheets/sheet3.xml|<sheetData>|<!-- Inventada --><sheetData>",
			"instrucción en el XML|xl/worksheets/sheet3.xml|<sheetData>|<?dato Inventada?><sheetData>",
			"texto entre elementos|xl/worksheets/sheet3.xml|<sheetData>|<sheetData>Inventada",
			"guía fonética|xl/sharedStrings.xml|<si><t>FIRMA</t></si>|<si><t>FIRMA</t><rPh sb=\"0\" eb=\"1\"><t>Inventada</t></rPh></si>",
			"segundo valor en una celda|xl/worksheets/sheet2.xml|<c r=\"A13\" s=\"15\"><v>1.0</v>|<c r=\"A13\" s=\"15\"><v>1.0</v><is><t>Inventada</t></is>" })
	void rechazaTextosQueExcelNoMuestra(String caso, String parte, String antes, String despues) throws Exception {
		var partes = oficial();
		cambiar(partes, parte, antes, despues);
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
	}

	/** Lugares del archivo que Excel ignora, repara o guarda sin mostrar. Ninguna plantilla los necesita. */
	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"atributo de otro espacio|xl/worksheets/sheet3.xml|<sheetData>|<sheetData xmlns:z=\"urn:z\" z:persona=\"Inventada\">",
			"atributo desconocido|xl/worksheets/sheet3.xml|<sheetData>|<sheetData persona=\"Inventada\">",
			"valor que no es un número|xl/worksheets/sheet3.xml|<pageMargins |<pageMargins otro=\"Inventada\" ",
			"texto en una fila|xl/worksheets/sheet2.xml|</sheetData>|<row r=\"2000\">Inventada</row></sheetData>",
			"segundo bloque de celdas|xl/worksheets/sheet3.xml|</sheetData>|</sheetData><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>Inventada</t></is></c></row></sheetData>",
			"celda en la hoja|xl/worksheets/sheet3.xml|</sheetData>|</sheetData><z:c xmlns:z=\"urn:z\">Inventada</z:c>",
			"textos sin celda|xl/sharedStrings.xml|<si><t>FIRMA</t></si>|<si><t>FIRMA</t><t>Inventada</t></si>",
			"texto y tramos|xl/sharedStrings.xml|<si><t>FIRMA</t></si>|<si><t>Inventada</t><r><t>FIRMA</t></r></si>",
			"texto en el tema|xl/theme/theme1.xml|<a:themeElements>|<a:themeElements>Inventada",
			"texto en los estilos|xl/styles.xml|</styleSheet>|<extLst><ext uri=\"{9260A510-F301-46a8-8635-F512D64BE5F5}\">Inventada</ext></extLst></styleSheet>",
			"atributo en el cálculo|xl/workbook.xml|<calcPr|<calcPr persona=\"Inventada\"",
			"atributo en una relación|xl/_rels/workbook.xml.rels|<Relationship Id|<Relationship persona=\"Inventada\" Id",
			"destino con agregado|xl/_rels/workbook.xml.rels|sharedStrings.xml|sharedStrings.xml?Inventada",
			"atributo en los tipos|[Content_Types].xml|<Default |<Default persona=\"Inventada\"",
			"tipo de una parte que no está|[Content_Types].xml|</Types>|<Override PartName=\"/xl/Inventada.xml\" ContentType=\"application/xml\"/></Types>",
			"espacio de nombres|xl/worksheets/sheet3.xml|<worksheet |<worksheet xmlns:z=\"urn:Inventada\" ",
			"fórmula compartida|xl/worksheets/sheet3.xml|</sheetData>|<row r=\"2000\"><c r=\"A2000\"><f t=\"shared\" si=\"0\">\"Inventada\"</f></c></row></sheetData>" })
	void rechazaLoQueNoEstaEnLaGramatica(String caso, String parte, String antes, String despues) throws Exception {
		var partes = oficial();
		cambiar(partes, parte, antes, despues);
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
	}

	@Test
	void rechazaPartesConNombrePropioYRelacionesDeUnaImagen() throws Exception {
		var partes = oficial();
		partes.put("xl/media/Inventada1.png", partes.remove("xl/media/image2.png"));
		for (int i = 1; i <= 3; i++) {
			String relaciones = "xl/drawings/_rels/drawing" + i + ".xml.rels";
			if (!partes.containsKey(relaciones)) {
				continue;
			}
			partes.put(relaciones, texto(partes, relaciones).replace("image2.png", "Inventada1.png").getBytes(StandardCharsets.UTF_8));
		}
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
		partes = oficial();
		partes.put("xl/media/_rels/image1.jpg.rels", "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">Inventada</Relationships>".getBytes(StandardCharsets.UTF_8));
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
	}

	/** Fuentes, estilos y temas llevan un nombre: el de Excel pasa, uno nuevo se avisa y uno con datos se rechaza. */
	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = { "tema|xl/theme/theme1.xml|name=\"Sheets\"|name=\"@\"|un tema", "estilo|xl/styles.xml|<cellStyle |<cellStyle iLevel=\"0\" @|un estilo",
			"formato|xl/styles.xml|formatCode=\"#,###\"|formatCode=\"&quot;@&quot;#,###\"|un formato", "fuente|xl/styles.xml|<name val=\"Verdana\"|<name val=\"@\"|una fuente" })
	void avisaDeLosNombresInternosQueNoConoce(String caso, String parte, String antes, String despues, String mensaje) throws Exception {
		for (String nombre : new String[] { "Persona Inventada", "Inventada 99.000.001" }) {
			var partes = oficial();
			if (caso.equals("estilo")) {
				cambiar(partes, parte, "name=\"Normal\"", "name=\"" + nombre + "\"");
			}
			else {
				cambiar(partes, parte, antes, despues.replace("@", nombre));
			}
			var revision = revisar(partes);
			if (nombre.contains("99")) {
				rechaza(revision, Motivo.DATOS_PERSONALES, mensaje);
			}
			else {
				assertThat(revision.rechazos()).isEmpty();
				assertThat(revision.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains(mensaje).doesNotContain(PERSONA);
			}
		}
	}

	@Test
	void rechazaUnTextoSueltoAunqueLoUseUnaCeldaFueraDeLugar() throws Exception {
		var partes = oficial();
		cambiar(partes, INSTRUCTIVO, "</sheetData>", "</sheetData><c r=\"A1\" t=\"s\"><v>0</v></c>");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "no reconoce");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = { "programa||<Application>Inventada</Application>", "autor con otro elemento|<dc:creator><x/>Inventada</dc:creator>|",
			"atributo del autor|<dc:creator persona=\"Inventada\"/>|", "título de una parte||<TitlesOfParts><vt:vector size=\"1\" baseType=\"lpstr\"><vt:lpstr>INSTRUCTIVO!Inventada</vt:lpstr></vt:vector></TitlesOfParts>",
			"fecha que no lo es|<dcterms:created>Inventada</dcterms:created>|",
			"cantidad que no lo es||<HeadingPairs><vt:vector size=\"1\" baseType=\"variant\"><vt:variant><vt:i4>3.99000001</vt:i4></vt:variant></vt:vector></HeadingPairs>",
			"comentario||<Company><!--Inventada--></Company>", "tipo de lista||<HeadingPairs><vt:vector size=\"1\" baseType=\"Inventada\"/></HeadingPairs>" })
	void rechazaPropiedadesConOtroContenido(String caso, String nucleo, String extendidas) throws Exception {
		var partes = oficial();
		propiedades(partes, nucleo == null ? "" : nucleo, extendidas == null ? "" : extendidas);
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "Inspeccionar documento");
	}

	@Test
	void rechazaDatosEnLaRaizDeLasPropiedades() throws Exception {
		for (String[] cambio : new String[][] { { "<Properties ", "<Properties persona=\"Inventada\" " }, { "<Properties ", "<!--Inventada--><Properties " } }) {
			var partes = oficial();
			propiedades(partes, "", "");
			cambiar(partes, "docProps/app.xml", cambio[0], cambio[1]);
			rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "Inspeccionar documento");
		}
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"tipo de relación|xl/_rels/workbook.xml.rels|relationships/theme\"|relationships/Inventada/theme\"",
			"tipo de contenido|[Content_Types].xml|</Types>|<Default Extension=\"gif\" ContentType=\"application/vnd.ms-Inventada\"/></Types>",
			"número de formato|xl/workbook.xml|<calcPr|<calcPr calcId=\"99000001\"",
			"clave de protección|xl/worksheets/sheet3.xml|</sheetData>|</sheetData><sheetProtection hashValue=\"PersonaInventada30123456\"/>" })
	void rechazaDatosDondeVaUnValorConocido(String caso, String parte, String antes, String despues) throws Exception {
		var partes = oficial();
		cambiar(partes, parte, antes, despues);
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
	}

	/** El tema de versiones anteriores de Office trae valores para dibujar formas, aunque el libro no tenga ninguna. */
	@Test
	void admiteUnTemaConValoresParaFormas() throws Exception {
		var partes = oficial();
		cambiar(partes, "xl/theme/theme1.xml", "</a:themeElements>", "</a:themeElements><a:objectDefaults><a:spDef><a:spPr/><a:bodyPr/><a:lstStyle/><a:style><a:lnRef idx=\"1\">"
				+ "<a:schemeClr val=\"accent1\"/></a:lnRef><a:fontRef idx=\"minor\"><a:schemeClr val=\"lt1\"/></a:fontRef></a:style></a:spDef></a:objectDefaults>");
		var revision = revisar(partes);
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
	}

	@Test
	void rechazaUnAreaDeImpresionQueNoApuntaAUnaHoja() throws Exception {
		for (String valor : new String[] { "\"Inventada\"", "Inventada!$A$1", "INSTRUCTIVO!$A$1 Inventada" }) {
			var partes = oficial();
			cambiar(partes, LIBRO, "<definedNames/>", "<definedNames><definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">" + valor + "</definedName></definedNames>");
			rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "nombres definidos");
		}
	}

	@Test
	void rechazaParteSuelta() throws Exception {
		var partes = oficial();
		partes.put("xl/Inventada.xml", "<a/>".getBytes(StandardCharsets.UTF_8));
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "sueltas");
	}

	@Test
	void rechazaBytesDespuesDelFinalDeLasImagenes() throws Exception {
		for (String imagen : new String[] { "xl/media/image1.jpg", "xl/media/image2.png" }) {
			var partes = oficial();
			byte[] original = partes.get(imagen);
			byte[] larga = Arrays.copyOf(original, original.length + 40);
			partes.put(imagen, larga);
			rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "después de su final");
		}
	}

	/** Cámaras y editores guardan autor, fecha y lugar dentro de la imagen. */
	@Test
	void rechazaMetadatosDeLasImagenes() throws Exception {
		var partes = oficial();
		byte[] jpg = partes.get("xl/media/image1.jpg");
		byte[] exif = "Exif\0\0Persona Inventada".getBytes(StandardCharsets.ISO_8859_1);
		partes.put("xl/media/image1.jpg", unir(Arrays.copyOf(jpg, 2), new byte[] { (byte) 0xff, (byte) 0xe1, 0, (byte) (exif.length + 2) }, exif, Arrays.copyOfRange(jpg, 2, jpg.length)));
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "imagen");
		partes = oficial();
		byte[] png = partes.get("xl/media/image2.png");
		byte[] texto = "Author\0Inventada".getBytes(StandardCharsets.ISO_8859_1);
		partes.put("xl/media/image2.png", unir(Arrays.copyOf(png, 33), new byte[] { 0, 0, 0, (byte) texto.length }, "tEXt".getBytes(StandardCharsets.ISO_8859_1),
				texto, new byte[4], Arrays.copyOfRange(png, 33, png.length)));
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "imagen");
	}

	/** Solo se admite el tramo de Adobe, que tiene un largo fijo y ningún texto. */
	@Test
	void rechazaTramosDeUnJpgQueNoSonDeLaImagen() throws Exception {
		byte[] texto = ("Persona " + PERSONA).getBytes(StandardCharsets.ISO_8859_1);
		for (int marca : new int[] { 0xee, 0xf0, 0xfd }) {
			var partes = conTramo(marca, texto);
			rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "imagen");
		}
		assertThat(revisar(conTramo(0xee, "Adobe\0d\0\0\0\0\1".getBytes(StandardCharsets.ISO_8859_1))).rechazos()).isEmpty();
	}

	private static Map<String, byte[]> conTramo(int marca, byte[] contenido) throws Exception {
		var partes = oficial();
		byte[] jpg = partes.get("xl/media/image1.jpg");
		partes.put("xl/media/image1.jpg", unir(Arrays.copyOf(jpg, 2), new byte[] { (byte) 0xff, (byte) marca, 0, (byte) (contenido.length + 2) }, contenido,
				Arrays.copyOfRange(jpg, 2, jpg.length)));
		return partes;
	}

	@Test
	void rechazaUnPngConUnLargoImposible() throws Exception {
		var partes = oficial();
		byte[] png = partes.get("xl/media/image2.png");
		partes.put("xl/media/image2.png", unir(Arrays.copyOf(png, 8), new byte[] { 0x7f, (byte) 0xff, (byte) 0xff, (byte) 0xff }, Arrays.copyOfRange(png, 12, png.length)));
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "imagen");
	}

	/** Una imagen que quedó suelta no es un XML dañado: se nombra solo el problema real y se sigue mirando el resto. */
	@Test
	void unaImagenSueltaNoSeInformaComoArchivoDaniado() throws Exception {
		var partes = oficial();
		partes.put("xl/media/image9.png", partes.get("xl/media/image2.png"));
		cambiar(partes, INSTRUCTIVO, "</sheetData>", "</sheetData><autoFilter ref=\"A1:B2\"/>");
		var revision = revisar(partes);
		rechaza(revision, Motivo.CONTENIDO_OCULTO, "sueltas");
		rechaza(revision, Motivo.CONTENIDO_NO_ADMITIDO, "filtros");
		assertThat(revision.rechazos()).extracting(Hallazgo::motivo).doesNotContain(Motivo.ARCHIVO);
	}

	@Test
	void rechazaUnaImagenQueNoLoEs() throws Exception {
		var partes = oficial();
		partes.put("xl/media/image2.png", ("PK" + PERSONA).getBytes(StandardCharsets.UTF_8));
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "imagen");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "macros,vbaProject,macros", "vínculo a otro libro,externalLink,vínculos a otros archivos", "conexión de datos,connections,conexiones de datos",
			"comentarios,comments,comentarios", "objeto incrustado,oleObject,objetos incrustados", "control,ctrlProp,controles", "gráfico,chart,gráficos",
			"tabla dinámica,pivotTable,tablas dinámicas", "propiedades propias,custom-properties,propiedades personalizadas", "datos adjuntos,customXml,datos XML adjuntos", "miniatura,thumbnail,vista previa",
			"etiqueta,classificationlabels,etiqueta de confidencialidad", "imagen del encabezado,vmlDrawing,encabezado o pie",
			"resto de Google,workbookmetadata,Google", "desconocida,otraCosa,no reconoce" })
	void rechazaPartesFueraDeLaListaCerrada(String caso, String tipo, String mensaje) throws Exception {
		var partes = oficial();
		partes.put("xl/extra.bin", PERSONA.getBytes(StandardCharsets.UTF_8));
		cambiar(partes, "xl/_rels/workbook.xml.rels", "</Relationships>", "<Relationship Id=\"rId99\" Type=\"" + R + "/" + tipo + "\" Target=\"extra.bin\"/></Relationships>");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, mensaje);
	}

	@Test
	void rechazaDestinosExternosYLibrosConMacros() throws Exception {
		var partes = oficial();
		cambiar(partes, "xl/drawings/_rels/drawing2.xml.rels", "</Relationships>", "<Relationship Id=\"rId99\" Type=\"" + R + "/image\" Target=\"https://example.com/inventada.png\" TargetMode=\"External\"/></Relationships>");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "vínculos a otros archivos");
		partes = oficial();
		cambiar(partes, "[Content_Types].xml", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml", "application/vnd.ms-excel.sheet.macroEnabled.main+xml");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "macros");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"hipervínculos|<drawing |<hyperlinks><hyperlink ref=\"A1\" location=\"A2\"/></hyperlinks><drawing |hipervínculos",
			"validaciones|<printOptions|<dataValidations count=\"1\"><dataValidation type=\"list\" sqref=\"A1\"><formula1>\"Inventada\"</formula1></dataValidation></dataValidations><printOptions|listas o validaciones",
			"formato condicional|<printOptions|<conditionalFormatting sqref=\"A1\"/><printOptions|formato condicional",
			"avisos omitidos|<drawing |<ignoredErrors><ignoredError sqref=\"A1\" numberStoredAsText=\"1\"/></ignoredErrors><drawing |Restablecer errores omitidos",
			"objetos|<drawing |<oleObjects/><drawing |objetos incrustados",
			"otro elemento|<drawing |<inventada/><drawing |un elemento que el sistema no reconoce" })
	void rechazaElementosDeHojaFueraDeLaListaCerrada(String caso, String antes, String despues, String mensaje) throws Exception {
		var partes = oficial();
		cambiar(partes, INSTRUCTIVO, antes, despues);
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, mensaje);
	}

	@Test
	void rechazaCuadrosDeTexto() throws Exception {
		var partes = oficial();
		cambiar(partes, DIBUJO, "<xdr:clientData", "<xdr:sp><xdr:txBody><a:p><a:r><a:t>Inventada</a:t></a:r></a:p></xdr:txBody></xdr:sp><xdr:clientData");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "cuadros de texto");
	}

	@Test
	void rechazaNombresDefinidosPropios() throws Exception {
		var partes = oficial();
		cambiar(partes, LIBRO, "<definedNames/>", "<definedNames><definedName name=\"Inventada\" hidden=\"1\">\"Persona Inventada\"</definedName></definedNames>");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "nombres definidos");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = { "WEBSERVICE(\"https://example.com\")", "HYPERLINK(\"https://example.com\",\"x\")", "INDIRECT(\"A1\")", "[1]Hoja1!A1",
			"cmd|'/c calc'!A0", "'C:\\[otro.xls]Hoja'!A1", "_xlfn.IMAGE(A1)", "Inventada" })
	void rechazaFormulasQueSalenDelLibro(String formula) throws Exception {
		var partes = oficial();
		cambiar(partes, INTERMEDIA, "<f>+G14</f>", "<f>" + formula + "</f>");
		rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "B14");
	}

	@Test
	void avisaDeLosDatosDeLaImpresora() throws Exception {
		var partes = oficial();
		conImpresora(partes, "Impresora sin nombre propio");
		var revision = revisar(partes);
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("impresora");
		partes = oficial();
		conImpresora(partes, "\\\\SERVIDOR\\Impresora");
		assertThat(revisar(partes).rechazos()).isEmpty();
		partes = oficial();
		conImpresora(partes, "C:\\Users\\Inventada");
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "impresora");
	}

	/** Un solo mensaje por problema: lo que cuelga de un elemento rechazado no suma otros. */
	@Test
	void noRepiteElMismoRechazo() throws Exception {
		var partes = oficial();
		cambiar(partes, INSTRUCTIVO, "<printOptions", "<dataValidations><dataValidation sqref=\"A1\"><formula1>\"Inventada\"</formula1></dataValidation></dataValidations><printOptions");
		cambiar(partes, DIBUJO, "<xdr:clientData", "<xdr:sp><xdr:nvSpPr><xdr:cNvPr id=\"9\" name=\"Cuadro Inventada\"/></xdr:nvSpPr><xdr:spPr><a:solidFill><a:prstClr/></a:solidFill></xdr:spPr><xdr:txBody><a:p><a:t>Inventada</a:t></a:p></xdr:txBody></xdr:sp><xdr:clientData");
		assertThat(revisar(partes).rechazos()).hasSize(2);
		assertThat(revisar(partes).avisos()).isEmpty();
	}

	@Test
	void rechazaXmlQueAgotariaLaMemoria() throws Exception {
		var partes = oficial();
		cambiar(partes, INSTRUCTIVO, "<sheetData>", "<sheetData>" + "<row>".repeat(50_000) + "</row>".repeat(50_000));
		rechaza(revisar(partes), Motivo.ARCHIVO, "dañado");
		partes = oficial();
		cambiar(partes, INSTRUCTIVO, "<sheetData>", "<sheetData>" + " ".repeat(9 * 1024 * 1024));
		rechaza(revisar(partes), Motivo.ARCHIVO, "supera");
	}

	/** Anidado de otras formas: leer su texto agotaría la pila antes de llegar a medirlo. */
	@Test
	void rechazaTextosYFormulasAnidados() throws Exception {
		for (String etiqueta : new String[] { "t", "f" }) {
			var partes = oficial();
			String anidado = ("<" + etiqueta + ">").repeat(50_000) + ("</" + etiqueta + ">").repeat(50_000);
			if (etiqueta.equals("t")) {
				cambiar(partes, TEXTOS, "<si>", "<si>" + anidado + "</si><si>");
			}
			else {
				cambiar(partes, INSTRUCTIVO, "<sheetData>", "<sheetData><row r=\"1\"><c r=\"A1\">" + anidado + "</c></row>");
			}
			rechaza(revisar(partes), Motivo.ARCHIVO, "dañado");
		}
	}

	private static RevisionPlantilla revisar(Map<String, byte[]> partes) {
		var resultado = InspectorPaquete.revisar(PaqueteXlsx.leer(LibroSintetico.zip(partes)));
		return new RevisionPlantilla(null, List.copyOf(resultado.rechazos()), List.copyOf(resultado.avisos()));
	}
}
