package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.lbf.PlantillaAlterada.INSTRUCTIVO;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.INTERMEDIA;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.LIBRO;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.PERSONA;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.TEXTOS;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.cambiar;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.oficial;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.propiedades;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.rechaza;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.texto;
import static com.banfieldpatin.backend.lbf.PlantillaAlterada.unir;
import static com.banfieldpatin.backend.lbf.PlantillaSintetica.celda;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.MapaPlantilla.Columnas;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Hallazgo;
import com.banfieldpatin.backend.lbf.RevisionPlantilla.Motivo;

/** Qué plantillas se admiten y por qué se rechazan las demás, con el archivo completo. Todo el contenido es inventado. */
class ValidadorPlantillaTest {

	private static final PlantillaSintetica CORRIDA = new PlantillaSintetica(2, 1, 5);

	// Admitidas

	@Test
	void admiteLaPlantillaOficialYUbicaCadaDato() throws Exception {
		var revision = nacional(PlantillaAnual.NACIONAL_2026.abrir());
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
		assertThat(revision.admitida()).isTrue();
		assertThat(revision.mapa()).isEqualTo(new MapaPlantilla("LBF_Modelo_Intermedia", "E6", "E7", "E8", "E9", "E11", 12, 13, 8, 21, 22,
				new Columnas("A", "B", "C", "D", "E", "F", "G", "H")));
	}

	/** Las celdas salen de los rótulos, no de posiciones fijas. */
	@Test
	void ubicaLosDatosAunqueLaPlantillaEsteCorrida() {
		var revision = nacional(CORRIDA.bytes());
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
		assertThat(revision.mapa()).isEqualTo(new MapaPlantilla("LBF_Modelo_Intermedia", "F8", "F9", "F10", "F11", "F13", 14, 15, 5, 20, 21,
				new Columnas("B", "C", "D", "E", "F", "G", "H", "I")));
	}

	@Test
	void reconoceLosRotulosSinImportarMayusculasTildesNiEspacios() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "C8").setCellValue(" Fecha  de emisión ");
			celda(hoja, "F14").setCellValue("Apellido y Nombre");
			celda(hoja, "D14").setCellValue("N°");
			celda(hoja, "E20").setCellValue("Técnico/a");
		}));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.mapa().emision()).isEqualTo("F8");
	}

	@Test
	void aceptaLosResponsablesEnElOtroOrden() {
		var mapa = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "E20").setCellValue("DELEGADO/A");
			celda(hoja, "E21").setCellValue("TECNICO/A");
		})).mapa();
		assertThat(mapa.filaTecnico()).isEqualTo(21);
		assertThat(mapa.filaDelegado()).isEqualTo(20);
	}

	/** El modelo original no trae la fórmula en todas las filas; la excepción ya está aprobada. */
	@Test
	void admiteLicenciasSinFormula() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, "C15").setBlank()));
		assertThat(revision.rechazos()).isEmpty();
	}

	/** Lo que Excel agrega al guardar un libro sin datos personales. */
	@Test
	void admiteLoQueEscribeExcelDespuesDeInspeccionarElDocumento() throws Exception {
		var partes = oficial();
		propiedades(partes, "<dc:creator></dc:creator><cp:lastModifiedBy></cp:lastModifiedBy><dcterms:created xsi:type=\"dcterms:W3CDTF\">2026-12-01T00:00:00Z</dcterms:created>",
				"<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><HeadingPairs><vt:vector size=\"2\" baseType=\"variant\"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant>"
						+ "<vt:variant><vt:i4>3</vt:i4></vt:variant></vt:vector></HeadingPairs><TitlesOfParts><vt:vector size=\"2\" baseType=\"lpstr\"><vt:lpstr>INSTRUCTIVO</vt:lpstr>"
						+ "<vt:lpstr>LBF_Modelo_Intermedia!Área_de_impresión</vt:lpstr></vt:vector></TitlesOfParts><Company></Company><AppVersion>16.0300</AppVersion>");
		cambiar(partes, LIBRO, "<workbookPr/>", "<fileVersion appName=\"xl\"/><workbookPr filterPrivacy=\"1\"/>");
		cambiar(partes, LIBRO, "<definedNames/>", "<definedNames><definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">LBF_Modelo_Intermedia!$A$1:$H$33</definedName></definedNames>");
		var revision = revisar(partes);
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
	}

	// Rechazos por estructura

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = {
			"sin una columna|H14|OTRO|Falta la columna «DNI»",
			"columna desconocida|H14|OBRA SOCIAL|tiene columnas que el sistema no conoce en H14",
			"columna repetida|H14|F. NAC.|«F. NAC.» está repetida",
			"sin un dato del encabezado|C9|CLUB|Falta el rótulo «INSTITUCION PARTICIPANTE»",
			"dato del encabezado desconocido|C9|CLUB|tiene rótulos que el sistema no conoce en C9",
			"rótulo repetido|C9|ORGANIZADOR|«ORGANIZADOR» está repetido",
			"sin delegado|E21|OTRO|Falta el rótulo «DELEGADO/A»",
			"técnico repetido|E21|TECNICO/A|«TECNICO/A» está repetido",
			"sin tabla|F14|PERSONA|no tiene la columna «APELLIDO Y NOMBRE»",
			"tabla repetida|F6|APELLIDO Y NOMBRE|«APELLIDO Y NOMBRE» está repetida",
			"sin hoja Intermedia|F7|LISTA DE BUENA FE|No se encontró la hoja Intermedia" })
	void rechazaRotulosQueFaltanSobranOSeRepiten(String caso, String celda, String texto, String mensaje) {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, celda).setCellValue(texto)));
		rechaza(revision, Motivo.ESTRUCTURA, mensaje);
		assertThat(revision.mapa()).isNull();
	}

	/** Sin combinar el rótulo, el dato iría encima de él. */
	@Test
	void rechazaUnRotuloQueNoTerminaDondeEmpiezaSuDato() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			for (int i = hoja.getNumMergedRegions() - 1; i >= 0; i--) {
				if (hoja.getMergedRegion(i).formatAsString().equals("C9:E9")) {
					hoja.removeMergedRegion(i);
				}
			}
		})), Motivo.ESTRUCTURA, "no se puede ubicar el dato de «INSTITUCION PARTICIPANTE»");
	}

	@Test
	void rechazaRotulosSinCombinarQueSiguenSobreElDato() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			for (int i = hoja.getNumMergedRegions() - 1; i >= 0; i--) {
				hoja.removeMergedRegion(i);
			}
		})), Motivo.ESTRUCTURA, "no se puede ubicar el dato de «INSTITUCION PARTICIPANTE»");
	}

	@Test
	void rechazaUnaHojaQueOcultaLasFilasSinAltoPropio() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.getCTWorksheet().getSheetFormatPr().setZeroHeight(true))), Motivo.CONTENIDO_OCULTO, "filas sin alto propio");
	}

	@Test
	void rechazaFilasYColumnasDelEncabezadoOcultas() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.getRow(8).setZeroHeight(true))), Motivo.ESTRUCTURA, "filas que se completan: 9");
	}

	@Test
	void rechazaDosHojasIntermedia() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> celda(libro.getSheetAt(0), "F7").setCellValue("LISTA DE BUENA FE INTERMEDIA")));
		rechaza(revision, Motivo.ESTRUCTURA, "más de una hoja Intermedia");
	}

	@Test
	void rechazaUnaTablaConPocasFilas() {
		rechaza(nacional(new PlantillaSintetica(0, 0, 2).bytes()), Motivo.ESTRUCTURA, "al menos tres filas");
	}

	@Test
	void rechazaUnaNumeracionQueNoEsCorrida() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, "B17").setCellValue(9))), Motivo.ESTRUCTURA, "no están numeradas");
	}

	@Test
	void rechazaResponsablesSeparados() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "E21").setBlank();
			celda(hoja, "E23").setCellValue("DELEGADO/A");
		})), Motivo.ESTRUCTURA, "filas seguidas");
	}

	@Test
	void rechazaUnaLicenciaQueNoCopiaElDocumento() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, "C16").setCellFormula("+H17"))), Motivo.ESTRUCTURA, "celda C16");
	}

	/** El alto de los nombres largos está medido para esa letra y ese ancho. */
	@Test
	void rechazaOtroAnchoUOtraLetraParaLosNombres() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.setColumnWidth(5, 30 * 256))), Motivo.ESTRUCTURA, "otro ancho");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			var letra = libro.createFont();
			letra.setFontName("Arial");
			letra.setFontHeightInPoints((short) 14);
			var estilo = libro.createCellStyle();
			estilo.setFont(letra);
			celda(hoja, "F16").setCellStyle(estilo);
		})), Motivo.ESTRUCTURA, "otra letra");
	}

	/** Sin formato, Excel mostraría la fecha de emisión como un número. */
	@Test
	void rechazaUnaFechaDeEmisionSinFormato() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, "F8").setCellStyle(libro.createCellStyle()))), Motivo.ESTRUCTURA,
				"la celda F8 no tiene formato de fecha");
	}

	@Test
	void rechazaUnaColumnaDeLaTablaOculta() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.setColumnHidden(6, true))), Motivo.ESTRUCTURA, "columnas que se completan: G");
	}

	/** El ensayo completa la plantilla con datos sintéticos: lo que el motor no sabe hacer se descubre al cargar. */
	@Test
	void rechazaLoQueElMotorNoPodriaCompletar() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			hoja.setRepeatingRows(CellRangeAddress.valueOf("14:14"));
		})), Motivo.ESTRUCTURA, "ya repite títulos");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.setRowBreak(18))), Motivo.ESTRUCTURA, "saltos de página");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> hoja.addMergedRegion(CellRangeAddress.valueOf("F16:F17")))), Motivo.ESTRUCTURA, "La prueba con datos sintéticos no salió bien. La celda F17 queda oculta en una combinación.");
	}

	/** Falta el modelo oficial en blanco: no se deducen sus rótulos. */
	@Test
	void apmTodaviaNoAdmitePlantillasNuevas() throws Exception {
		var revision = ValidadorPlantilla.revisar(PlantillaAnual.APM_2026.abrir(), TipoCompetencia.APM);
		assertThat(revision.rechazos()).extracting(Hallazgo::motivo).containsExactly(Motivo.ESTRUCTURA);
		assertThat(revision.rechazos().getFirst().mensaje()).contains("APM");
		assertThat(revision.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("oculta");
	}

	// Datos personales

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "nombre de un deportista,F16", "categoría,I17", "nombre del delegado,F21", "club,F9", "fecha de emisión,F8",
			"al costado de la tabla,L16", "en la columna de función,E15" })
	void rechazaDatosEnLasCeldasQueSeCompletan(String caso, String celda) {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, celda).setCellValue("Persona " + PERSONA)));
		rechaza(revision, Motivo.DATOS_PERSONALES, celda);
	}

	@Test
	void revisaTambienLaHojaQueNoSeCompleta() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(libro.getSheetAt(0), "F16").setCellValue("Persona " + PERSONA))),
				Motivo.DATOS_PERSONALES, "«LBF_Modelo_Federados_»: vaciá F16");
	}

	/** Una letra y dos puntos son una unidad de disco solo si la letra está sola. */
	@Test
	void unRotuloConBarraNoEsUnaCarpeta() {
		for (String texto : new String[] { "Categoría:/", "Institución:\\ " }) {
			assertThat(nacional(CORRIDA.bytes((hoja, libro) -> celda(libro.getSheetAt(2), "C3").setCellValue(texto))).rechazos()).isEmpty();
		}
	}

	/** Sin los rótulos de los responsables no se sabe dónde termina la tabla, pero sus filas siguen siendo datos. */
	@Test
	void revisaLasFilasAunqueFaltenLosResponsables() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			var federados = libro.getSheetAt(0);
			sinResponsables(federados);
			celda(federados, "F16").setCellValue("Persona " + PERSONA);
		}));
		rechaza(revision, Motivo.DATOS_PERSONALES, "«LBF_Modelo_Federados_»: vaciá F16");
	}

	private static void sinResponsables(org.apache.poi.xssf.usermodel.XSSFSheet hoja) {
		hoja.forEach(fila -> fila.forEach(c -> {
			if (c.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING && c.getStringCellValue().matches("(?i).*(t[eé]cnico|delegado).*")) {
				c.setBlank();
			}
		}));
	}

	/** Aunque el documento se borre, Excel guarda el resultado de la fórmula hasta recalcular. */
	@Test
	void rechazaElResultadoGuardadoDeUnaLicencia() throws Exception {
		var partes = oficial();
		cambiar(partes, INTERMEDIA, "<f>+G14</f>", "<f>+G14</f><v>99000001</v>");
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "B14");
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = { "correo|escribir a persona.inventada@example.com", "documento|DNI 99.000.001", "documento pegado a un punto|DNI.99.000.001", "documento sin puntos|99000001",
			"teléfono|11 5555-0000" })
	void rechazaTextosConFormaDeDatoPersonalEnCualquierHoja(String caso, String texto) {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(libro.getSheetAt(2), "C40").setCellValue(texto))), Motivo.DATOS_PERSONALES, "C40");
	}

	@Test
	void rechazaNumerosConFormaDeDocumento() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> celda(hoja, "F30").setCellValue(99000001))), Motivo.DATOS_PERSONALES, "F30");
	}

	/** Un nombre suelto no se distingue de un texto de la asociación: lo decide una persona, sabiendo dónde mirar. */
	@Test
	void avisaDeTextosNumerosYFormulasQueNoConoce() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(libro.getSheetAt(2), "C3").setCellValue("Persona " + PERSONA);
			celda(libro.getSheetAt(2), "C4").setCellValue(2027);
			celda(libro.getSheetAt(2), "C5").setCellFormula("IF(C4>0,\"" + PERSONA + "\",0)");
		}));
		assertThat(revision.admitida()).isTrue();
		assertThat(revision.avisos()).singleElement().satisfies(a -> {
			assertThat(a.motivo()).isEqualTo(Motivo.DATOS_PERSONALES);
			assertThat(a.mensaje()).contains("«INSTRUCTIVO»", "C3, C4, C5").doesNotContain(PERSONA);
		});
	}

	@Test
	void avisaDeEncabezadosDePaginaNombresDeHojaEImagenesQueNoConoce() throws Exception {
		assertThat(nacional(CORRIDA.bytes((hoja, libro) -> hoja.getHeader().setLeft("Club " + PERSONA))).avisos()).extracting(Hallazgo::mensaje)
				.singleElement().asString().contains("encabezado o pie").doesNotContain(PERSONA);
		assertThat(nacional(CORRIDA.bytes((hoja, libro) -> libro.setSheetName(2, "Datos " + PERSONA))).avisos()).extracting(Hallazgo::mensaje)
				.singleElement().asString().contains("nombre de la hoja 3").doesNotContain(PERSONA);
		var partes = oficial();
		partes.put("xl/media/image2.png", new LibroSinteticoImagen().bytes);
		assertThat(revisar(partes).avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("imagen");
	}

	// Contenido oculto

	@Test
	void rechazaCeldasConContenidoQueNoSeVen() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(libro.getSheetAt(2), "C3").setCellValue(PERSONA);
			libro.getSheetAt(2).setColumnHidden(2, true);
		})), Motivo.CONTENIDO_OCULTO, "C3");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(libro.getSheetAt(2), "C3").setCellValue(PERSONA);
			libro.getSheetAt(2).getRow(2).setZeroHeight(true);
		})), Motivo.CONTENIDO_OCULTO, "C3");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(libro.getSheetAt(2), "C3").setCellValue(PERSONA);
			libro.getSheetAt(2).addMergedRegion(CellRangeAddress.valueOf("B3:D3"));
		})), Motivo.CONTENIDO_OCULTO, "C3");
	}

	@Test
	void unaHojaOcultaSeAvisaYUnaQueExcelNoMuestraSeRechaza() {
		var oculta = nacional(CORRIDA.bytes((hoja, libro) -> libro.setSheetHidden(2, true)));
		assertThat(oculta.rechazos()).isEmpty();
		assertThat(oculta.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("«INSTRUCTIVO» está oculta");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> libro.setSheetVisibility(2, org.apache.poi.ss.usermodel.SheetVisibility.VERY_HIDDEN))),
				Motivo.CONTENIDO_OCULTO, "«INSTRUCTIVO»");
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			libro.setActiveSheet(0);
			libro.setSheetHidden(1, true);
		})), Motivo.ESTRUCTURA, "No se encontró la hoja Intermedia");
	}

	/** Excel muestra el resultado guardado aunque la fórmula sea la de siempre. */
	@Test
	void miraElResultadoGuardadoDeLasFormulas() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			var celda = celda(libro.getSheetAt(2), "B13");
			celda.setCellFormula("+G13");
			celda.setCellValue(PERSONA);
		}));
		assertThat(revision.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("B13").doesNotContain(PERSONA);
	}

	@Test
	void miraTodoElEncabezadoDePagina() throws Exception {
		for (String texto : new String[] { "&amp;\"Inventada,Bold\"x", "&amp;C Persona Inventada" }) {
			var partes = oficial();
			cambiar(partes, INTERMEDIA, "<oddHeader>", "<oddHeader>" + texto);
			assertThat(revisar(partes).avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("encabezado o pie").doesNotContain(PERSONA);
		}
		var partes = oficial();
		cambiar(partes, INTERMEDIA, "<oddHeader>", "<oddHeader>&amp;99000001");
		rechaza(revisar(partes), Motivo.DATOS_PERSONALES, "encabezado o pie");
		partes = oficial();
		cambiar(partes, INTERMEDIA, "<oddHeader>", "<oddHeader>Inventada</oddHeader><oddHeader>");
		rechaza(revisar(partes), Motivo.CONTENIDO_OCULTO, "no muestra");
	}

	@Test
	void rechazaComentariosDentroDelZip() throws Exception {
		var salida = new ByteArrayOutputStream();
		try (var zip = new java.util.zip.ZipOutputStream(salida)) {
			for (var parte : oficial().entrySet()) {
				var entrada = new java.util.zip.ZipEntry(parte.getKey());
				entrada.setComment(PERSONA);
				zip.putNextEntry(entrada);
				zip.write(parte.getValue());
			}
		}
		rechaza(nacional(salida.toByteArray()), Motivo.ARCHIVO, "agregados");
	}

	/** El directorio final del ZIP lleva su propia copia de los campos adicionales. */
	@Test
	void rechazaCamposAdicionalesSoloEnElDirectorioDelZip() throws Exception {
		byte[] relleno = { 0x28, (byte) 0xa0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
		byte[] datos = ("(\u00a0\0\0" + PERSONA + "\0\0\0").getBytes(StandardCharsets.ISO_8859_1);
		assertThat(nacional(conCampo(relleno, relleno)).rechazos()).isEmpty();
		rechaza(nacional(conCampo(relleno, datos)), Motivo.ARCHIVO, "agregados");
		rechaza(nacional(conCampo(datos, relleno)), Motivo.ARCHIVO, "agregados");
		byte[] otraFirma = relleno.clone();
		otraFirma[0] = 'J';
		rechaza(nacional(conCampo(otraFirma, otraFirma)), Motivo.ARCHIVO, "agregados");
	}

	/** Una parte suelta ya explica por qué el archivo no se puede abrir: no se suma que está dañado. */
	@Test
	void unaParteSueltaNoSeInformaTambienComoArchivoDaniado() throws Exception {
		var partes = oficial();
		partes.put("xl/extra.bin", PERSONA.getBytes(StandardCharsets.UTF_8));
		assertThat(revisar(partes).rechazos()).extracting(Hallazgo::motivo).containsExactly(Motivo.CONTENIDO_OCULTO);
	}

	/** Las bibliotecas rearman los campos que conocen y pierden lo que sobra: se mira cada byte del ZIP. */
	@Test
	void rechazaBytesEscondidosEntreLasPartesDelZip() throws Exception {
		byte[] oculto = ("Persona " + PERSONA).getBytes(StandardCharsets.UTF_8);
		for (int campo : new int[] { 0x5455, 0x0001, 0xcafe, 0x000a }) {
			byte[] datos = unir(new byte[] { (byte) campo, (byte) (campo >> 8), (byte) (oculto.length + 28), 0 }, new byte[28], oculto);
			byte[] archivo = LibroSintetico.zip(oficial());
			rechaza(nacional(conBytes(archivo, datos)), Motivo.ARCHIVO, "agregados");
		}
		rechaza(nacional(antesDelDirectorio(LibroSintetico.zip(oficial()), oculto)), Motivo.ARCHIVO, "agregados");
		// Lo mismo, pero contado como parte de la última: descomprimirla no lo muestra. La firma hace que un lector secuencial se detenga ahí.
		byte[] conFirma = unir(new byte[] { 'P', 'K', 1, 2 }, oculto);
		byte[] archivo = antesDelDirectorio(LibroSintetico.zip(oficial()), conFirma);
		var b = java.nio.ByteBuffer.wrap(archivo).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		int ultima = 0;
		for (int i = b.getInt(archivo.length - 6); b.getInt(i) == 0x02014b50; i += 46 + b.getShort(i + 28) + b.getShort(i + 30) + b.getShort(i + 32)) {
			ultima = i;
		}
		int descriptor = (b.getShort(ultima + 8) & 8) == 0 ? 0 : 16;
		b.putInt(ultima + 20, b.getInt(ultima + 20) + descriptor + conFirma.length);
		rechaza(nacional(archivo), Motivo.ARCHIVO, "agregados");
	}

	/** Los largos del ZIP no tienen signo: leídos con signo, este nombre haría que el recorrido no avance nunca. */
	@Test
	void respondeEnseguidaAnteUnNombreLarguisimo() throws Exception {
		var salida = new ByteArrayOutputStream();
		try (var zip = new java.util.zip.ZipOutputStream(salida)) {
			for (String nombre : new String[] { "[Content_Types].xml", "a".repeat(65_490) }) {
				var entrada = new java.util.zip.ZipEntry(nombre);
				entrada.setMethod(java.util.zip.ZipEntry.STORED);
				entrada.setSize(0);
				entrada.setCrc(0);
				zip.putNextEntry(entrada);
				zip.closeEntry();
			}
		}
		rechaza(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> nacional(salida.toByteArray())), Motivo.ARCHIVO, "supera el máximo");
	}

	/** Cada campo tiene un largo máximo; repetido muchas veces, volvería a llevar cualquier texto. */
	@Test
	void rechazaCamposRepetidosEnElZip() throws Exception {
		byte[] fecha = { 0x55, 0x54, 5, 0, 1, 0, 0, 0, 0 };
		assertThat(nacional(conBytes(LibroSintetico.zip(oficial()), fecha)).rechazos()).isEmpty();
		rechaza(nacional(conBytes(LibroSintetico.zip(oficial()), unir(fecha, fecha))), Motivo.ARCHIVO, "agregados");
	}

	/** Agrega un campo a la primera parte, junto a su contenido, y corre todo lo que sigue. */
	private static byte[] conBytes(byte[] zip, byte[] campo) {
		int corte = 30 + zip[26];
		byte[] nuevo = unir(Arrays.copyOf(zip, corte), campo, Arrays.copyOfRange(zip, corte, zip.length));
		nuevo[28] = (byte) campo.length;
		return correr(nuevo, campo.length, true);
	}

	private static byte[] antesDelDirectorio(byte[] zip, byte[] oculto) {
		int directorio = java.nio.ByteBuffer.wrap(zip).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(zip.length - 6);
		return correr(unir(Arrays.copyOf(zip, directorio), oculto, Arrays.copyOfRange(zip, directorio, zip.length)), oculto.length, false);
	}

	private static byte[] correr(byte[] zip, int cuanto, boolean tambienLasPartes) {
		var b = java.nio.ByteBuffer.wrap(zip).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		int directorio = b.getInt(zip.length - 6) + cuanto;
		b.putInt(zip.length - 6, directorio);
		for (int i = directorio; tambienLasPartes && b.getInt(i) == 0x02014b50; i += 46 + b.getShort(i + 28) + b.getShort(i + 30) + b.getShort(i + 32)) {
			b.putInt(i + 42, b.getInt(i + 42) == 0 ? 0 : b.getInt(i + 42) + cuanto);
		}
		return zip;
	}

	private static byte[] conCampo(byte[] local, byte[] central) throws Exception {
		var salida = new ByteArrayOutputStream();
		try (var zip = new org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream(salida)) {
			for (var parte : oficial().entrySet()) {
				var entrada = new org.apache.commons.compress.archivers.zip.ZipArchiveEntry(parte.getKey());
				var campo = new org.apache.commons.compress.archivers.zip.UnrecognizedExtraField();
				campo.setHeaderId(new org.apache.commons.compress.archivers.zip.ZipShort(0xa220));
				campo.setLocalFileDataData(local);
				campo.setCentralDirectoryData(central);
				entrada.addExtraField(campo);
				zip.putArchiveEntry(entrada);
				zip.write(parte.getValue());
				zip.closeArchiveEntry();
			}
		}
		return salida.toByteArray();
	}

	// Archivos dañados o de otro tipo

	@Test
	void rechazaLoQueNoEsUnLibro() throws Exception {
		rechaza(nacional(new byte[0]), Motivo.ARCHIVO, "no es un libro de Excel");
		rechaza(nacional(PERSONA.getBytes(StandardCharsets.UTF_8)), Motivo.ARCHIVO, "no es un libro de Excel");
		rechaza(nacional(new byte[PaqueteXlsx.MAXIMO_COMPRIMIDO + 1]), Motivo.ARCHIVO, "5 MB");
		rechaza(nacional(LibroSintetico.zip(Map.of("documento.txt", PERSONA.getBytes(StandardCharsets.UTF_8)))), Motivo.ARCHIVO, "no es un libro de Excel");
		var salida = new ByteArrayOutputStream();
		try (var viejo = new POIFSFileSystem()) {
			viejo.createDocument(new ByteArrayInputStream(new byte[] { 1 }), "Workbook");
			viejo.writeFilesystem(salida);
		}
		rechaza(nacional(salida.toByteArray()), Motivo.ARCHIVO, "contraseña");
	}

	@Test
	void rechazaArchivosCortadosOConAlgoAgregado() {
		byte[] entero = CORRIDA.bytes();
		rechaza(nacional(Arrays.copyOf(entero, entero.length / 2)), Motivo.ARCHIVO, "dañado");
		rechaza(nacional(unir(entero, PERSONA.getBytes(StandardCharsets.UTF_8))), Motivo.ARCHIVO, "dañado");
		rechaza(nacional(unir(PERSONA.getBytes(StandardCharsets.UTF_8), entero)), Motivo.ARCHIVO, "no es un libro de Excel");
	}

	/** Para distinguir un archivo roto de un error propio queda dónde falló, nunca el mensaje: puede repetir contenido. */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void registraDondeFalloSinElContenido(CapturedOutput salida) throws Exception {
		var partes = oficial();
		cambiar(partes, INSTRUCTIVO, "<c r=\"A1\"", "<c r=\"A1\"><v>1</v></c><c r=\"A1\"");
		cambiar(partes, INSTRUCTIVO, "</sheetData>", "<row r=\"2000\"><c r=\"A2000\" t=\"inlineStr\"><is><t>" + PERSONA + "</t></is></c></row></sheetData>");
		rechaza(revisar(partes), Motivo.ARCHIVO, "dañado");
		assertThat(salida.getAll()).contains("Plantilla rechazada por PlantillaNoCompatibleException en ").doesNotContain(PERSONA);
	}

	/** Un error envuelto en otro se registra por su origen. */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void registraElOrigenDeUnErrorEnvuelto(CapturedOutput salida) {
		ValidadorPlantilla.registrar(new PlantillaNoCompatibleException("mensaje " + PERSONA, new IllegalStateException(PERSONA)));
		assertThat(salida.getAll()).contains("Plantilla rechazada por IllegalStateException en ValidadorPlantillaTest.java:").doesNotContain(PERSONA);
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = { "XML cortado|xl/worksheets/sheet3.xml|</worksheet>||dañado",
			"entidad externa|xl/worksheets/sheet3.xml|<worksheet|<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><worksheet|dañado",
			"texto que no existe|xl/worksheets/sheet3.xml|t=\"s\"><v>|t=\"s\"><v>9|dañado",
			"estilo que no existe|xl/worksheets/sheet2.xml|<c r=\"A13\" s=\"15\"|<c r=\"A13\" s=\"4000\"|dañado",
			"valor lógico inválido|xl/worksheets/sheet3.xml|</sheetData>|<row r=\"2000\"><c r=\"A2000\" t=\"b\"><v>7</v></c></row></sheetData>|dañado",
			"error inválido|xl/worksheets/sheet3.xml|</sheetData>|<row r=\"2000\"><c r=\"A2000\" t=\"e\"><v>Inventada</v></c></row></sheetData>|dañado",
			"número inválido|xl/worksheets/sheet3.xml|</sheetData>|<row r=\"2000\"><c r=\"A2000\"><v>Inventada</v></c></row></sheetData>|dañado",
			"celda repetida|xl/worksheets/sheet3.xml|<c r=\"A1\"|<c r=\"A1\"><v>1</v></c><c r=\"A1\"|dañado",
			"hoja sin su parte|xl/_rels/workbook.xml.rels|worksheets/sheet3.xml|worksheets/sheet9.xml|dañado" })
	void rechazaLibrosDaniados(String caso, String parte, String antes, String despues, String mensaje) throws Exception {
		var partes = oficial();
		cambiar(partes, parte, antes, despues == null ? "" : despues);
		rechaza(revisar(partes), Motivo.ARCHIVO, mensaje);
	}

	/** Un valor largo que casi cumple la forma esperada no puede agotar la pila ni el tiempo. */
	@Test
	void respondeEnseguidaAnteValoresEnormes() throws Exception {
		for (int largo : new int[] { 30_000, 1_000_000 }) {
			var numero = oficial();
			cambiar(numero, INSTRUCTIVO, "</sheetData>", "<row r=\"2000\" ht=\"" + "9".repeat(largo) + "x\"><c r=\"A2000\"><v>" + "9".repeat(largo) + "x</v></c></row></sheetData>");
			var area = oficial();
			cambiar(area, LIBRO, "<definedNames/>", "<definedNames><definedName name=\"_xlnm.Print_Area\">'" + "a".repeat(largo) + "'!A1</definedName><definedName name=\"_xlnm.Print_Area\">"
					+ "a".repeat(largo) + "</definedName></definedNames>");
			var parte = oficial();
			parte.put("xl/".repeat(Math.min(largo, 60_000) / 3) + "sheet9.xml", "<a/>".getBytes(StandardCharsets.UTF_8));
			for (var partes : List.of(numero, area, parte)) {
				assertThat(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(partes)).admitida()).isFalse();
			}
		}
	}

	@Test
	void respondeEnseguidaAnteTextosLargosRepetidos() throws Exception {
		for (String signos : new String[] { "a@", "\u0316\u0301", "\u0316\u0316\u0316\u0316\uFF9E" }) {
			// Cuántas celdas y de qué largo: uno solo, muchos medianos, uno enorme.
			for (int[] caso : new int[][] { { 1, 4_000 }, { 24, 4_000 }, { 10_000, 4_000 }, { 1, 30_000 } }) {
				String texto = ("x" + signos.repeat(caso[1])).substring(0, caso[1]);
				var partes = oficial();
				int nuevo = texto(partes, TEXTOS).split("<si>", -1).length - 1;
				partes.put(TEXTOS, texto(partes, TEXTOS).replace("</sst>", "<si><t>" + texto + "</t></si></sst>").getBytes(StandardCharsets.UTF_8));
				filas(partes, caso[0], i -> " t=\"s\"><v>" + nuevo + "</v>");
				var revision = assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(partes));
				if (caso[0] * caso[1] < 100_000 && caso[1] <= 4_000) {
					assertThat(revision.avisos()).extracting(Hallazgo::mensaje).singleElement().asString().contains("A2000");
				}
				else {
					rechaza(revision, Motivo.ARCHIVO, "supera el máximo");
				}
			}
		}
	}

	/** Una fórmula compartida se escribe una vez y se interpreta en cada celda. */
	@Test
	void respondeEnseguidaAnteFormulasLargas() throws Exception {
		for (int largo : new int[] { 60, 2_000 }) {
			for (String copia : new String[] { "/>", "> </f>" }) {
				var partes = oficial();
				filas(partes, 4_000, i -> "><f t=\"shared\" si=\"0\"" + (i == 0 ? " ref=\"A2000:A5999\">" + "A1+".repeat(largo) + "1</f>" : copia));
				rechaza(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(partes)), Motivo.ARCHIVO, "supera el máximo");
			}
		}
	}

	@Test
	void rechazaUnEncabezadoDePaginaDesmedido() throws Exception {
		var partes = oficial();
		partes.put(INSTRUCTIVO, texto(partes, INSTRUCTIVO).replaceFirst("<headerFooter.*?(</headerFooter>|/>)", "").getBytes(StandardCharsets.UTF_8));
		cambiar(partes, INSTRUCTIVO, "<drawing ", "<headerFooter><oddHeader>" + "a".repeat(5_000) + "</oddHeader></headerFooter><drawing ");
		rechaza(revisar(partes), Motivo.ARCHIVO, "supera el máximo");
	}

	@Test
	void respondeEnseguidaAnteUnaNumeracionLarguisima() {
		byte[] larga = CORRIDA.bytes((hoja, libro) -> {
			var federados = libro.getSheetAt(0);
			sinResponsables(federados);
			int titulos = IntStream.rangeClosed(1, 40).filter(i -> "APELLIDO Y NOMBRE".equals(celda(federados, "F" + i).toString())).findFirst().orElseThrow();
			for (int i = 1; i <= 12_000; i++) {
				celda(federados, "A" + (titulos + i)).setCellValue(i);
			}
		});
		assertThat(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> nacional(larga))).isNotNull();
	}

	private static void filas(Map<String, byte[]> partes, int cuantas, java.util.function.IntFunction<String> celda) {
		cambiar(partes, INSTRUCTIVO, "</sheetData>", IntStream.range(0, cuantas).mapToObj(i -> "<row r=\"" + (2_000 + i) + "\"><c r=\"A" + (2_000 + i) + "\"" + celda.apply(i) + "</c></row>")
				.collect(Collectors.joining()) + "</sheetData>");
	}

	/** Archivos chicos que obligarían a recorrer millones de celdas. */
	@Test
	void respondeEnseguidaAnteEstructurasDesmedidas() throws Exception {
		var combinadas = oficial();
		cambiar(combinadas, INSTRUCTIVO, "</sheetData>", "<row r=\"1048576\"><c r=\"A1048576\"><v>1</v></c></row></sheetData><mergeCells>"
				+ "<mergeCell ref=\"B1:B1048575\"/>".repeat(2_000) + "</mergeCells>");
		var columnas = oficial();
		columnas.put(INSTRUCTIVO, texto(columnas, INSTRUCTIVO).replaceFirst("<cols>.*?</cols>", "<cols>" + IntStream.rangeClosed(1, 16_384)
				.mapToObj(i -> "<col min=\"" + i + "\" max=\"" + i + "\" width=\"9\"/>").collect(Collectors.joining()) + "</cols>").getBytes(StandardCharsets.UTF_8));
		for (var partes : List.of(combinadas, columnas)) {
			rechaza(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(partes)), Motivo.ARCHIVO, "supera lo que puede tener una plantilla");
		}
		var titulos = oficial();
		propiedades(titulos, "", "<TitlesOfParts><vt:vector size=\"9\" baseType=\"lpstr\">" + "<vt:lpstr>INSTRUCTIVO</vt:lpstr>".repeat(4_000) + "</vt:vector></TitlesOfParts>");
		assertThat(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(titulos))).isNotNull();
	}

	/** Pase lo que pase con los bytes, la respuesta es una revisión y no un error del sistema. */
	@Test
	void unArchivoAlteradoAlAzarNuncaRompeLaRevision() {
		byte[] entero = CORRIDA.bytes();
		var azar = new Random(20261225);
		for (int i = 0; i < 300; i++) {
			byte[] alterado = entero.clone();
			for (int k = 0; k <= azar.nextInt(4); k++) {
				alterado[azar.nextInt(alterado.length)] = (byte) azar.nextInt();
			}
			assertThat(nacional(alterado)).isNotNull();
		}
	}

	/** Varios problemas se informan juntos, para no descubrirlos de a uno. */
	@Test
	void juntaLosRechazos() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			libro.getProperties().getCoreProperties().setCreator("Persona " + PERSONA);
			celda(hoja, "F16").setCellValue(PERSONA);
			celda(hoja, "H14").setBlank();
		}));
		assertThat(revision.rechazos()).extracting(Hallazgo::motivo).contains(Motivo.DATOS_PERSONALES, Motivo.ESTRUCTURA);
		assertThat(revision.rechazos()).hasSizeGreaterThanOrEqualTo(3);
	}

	private static final class LibroSinteticoImagen {
		private final byte[] bytes;

		LibroSinteticoImagen() throws Exception {
			bytes = LibroSintetico.abrir(new LibroSintetico().bytes()).get("xl/media/image1.png");
		}
	}

	private static RevisionPlantilla nacional(byte[] archivo) {
		return ValidadorPlantilla.revisar(archivo, TipoCompetencia.NACIONAL);
	}

	private static RevisionPlantilla revisar(Map<String, byte[]> partes) {
		return nacional(LibroSintetico.zip(partes));
	}
}
