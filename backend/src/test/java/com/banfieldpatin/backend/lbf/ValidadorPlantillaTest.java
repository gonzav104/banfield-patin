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
import org.junit.jupiter.params.provider.ValueSource;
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
				new Columnas("A", "B", "C", "D", "E", "F", "G", "H", null)));
	}

	/** Las celdas salen de los rótulos, no de posiciones fijas. */
	@Test
	void ubicaLosDatosAunqueLaPlantillaEsteCorrida() {
		var revision = nacional(CORRIDA.bytes());
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
		assertThat(revision.mapa()).isEqualTo(new MapaPlantilla("LBF_Modelo_Intermedia", "F8", "F9", "F10", "F11", "F13", 14, 15, 5, 20, 21,
				new Columnas("B", "C", "D", "E", "F", "G", "H", "I", null)));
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

	private static byte[] conArea(String area) {
		return CORRIDA.bytes((hoja, libro) -> libro.setPrintArea(libro.getSheetIndex(hoja), area));
	}

	/** El título está en la fila 7, los deportistas en 15 a 19, los responsables en 20 y 21 y la tabla va de B a I. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"$B$7:$I$18 | las filas de deportistas, los responsables y las firmas",
			"$B$7:$I$19 | los responsables y las firmas",
			"$B$7:$I$20 | los responsables y las firmas",
			"$B$7:$I$21 | las firmas",
			"$B$7:$I$23 | las firmas",
			"$B$7:$H$24 | columnas de la tabla",
			"$D$7:$I$24 | el encabezado y columnas de la tabla",
			"$B$8:$I$24 | el título",
			"$B$14:$I$24 | el título y el encabezado",
			"$B$15:$I$24 | los títulos de las columnas",
			"$B$16:$I$24 | las filas de deportistas",
			"$A$1 | las filas de deportistas" })
	void rechazaUnAreaDeImpresionQueDejaAlgoAfuera(String area, String afuera) {
		var revision = nacional(conArea(area));
		rechaza(revision, Motivo.ESTRUCTURA, "el área de impresión deja afuera");
		assertThat(revision.rechazos()).first().extracting(Hallazgo::mensaje).asString().contains(afuera).contains("Ampliala o quitala");
	}

	@Test
	void rechazaUnAreaDeImpresionQueCortaUnaColumnaCombinada() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			hoja.addMergedRegion(CellRangeAddress.valueOf("I14:J14"));
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		})), Motivo.ESTRUCTURA, "deja afuera columnas de la tabla");
	}

	/** El área guardada para Intermedia puede nombrar otra hoja: no dice qué se imprime de esta. */
	@Test
	void rechazaUnAreaDeImpresionQueSenalaOtraHoja() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
			libro.getName("_xlnm.Print_Area").setRefersToFormula("'" + libro.getSheetName(0) + "'!$B$7:$I$24");
		})), Motivo.ESTRUCTURA, "el área de impresión señala otra hoja");
	}

	/** Cada área se imprime en hojas separadas: los deportistas quedarían sin encabezado y los cortes, mal calculados. */
	@Test
	void rechazaVariasAreasDeImpresion() {
		rechaza(nacional(conArea("$B$7:$I$14,$B$15:$I$24")), Motivo.ESTRUCTURA, "más de un área de impresión");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "$B$7:$I$24", "$A$1:$Z$60", "$B:$I", "$7:$24", "$1:$1048576", "$A$1:$I$1048576" })
	void admiteUnAreaDeImpresionCompleta(String area) {
		var revision = nacional(conArea(area));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).isEmpty();
	}

	/** La lista no vale sin firmas ni certificación. En la oficial, las firmas están en las filas 25 a 30 y la certificación en 32 y 33. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"$A$1:$H$22 | las firmas y la certificación médica",
			"$A$1:$H$24 | las firmas y la certificación médica",
			"$A$1:$H$29 | las firmas y la certificación médica",
			"$A$1:$H$30 | la certificación médica",
			"$A$1:$H$32 | la certificación médica",
			"$A$4:$H$33 | otros textos oficiales" })
	void rechazaUnAreaDeImpresionSinFirmasNiCertificacion(String area, String afuera) throws Exception {
		var partes = oficial();
		cambiar(partes, LIBRO, "<definedNames/>",
				"<definedNames><definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">LBF_Modelo_Intermedia!" + area + "</definedName></definedNames>");
		var revision = revisar(partes);
		rechaza(revision, Motivo.ESTRUCTURA, "el área de impresión deja afuera " + afuera + ". Ampliala o quitala");
		assertThat(revision.avisos()).isEmpty();
	}

	/** Un texto nuevo del pie también es parte del formulario, aunque el sistema no lo conozca. */
	@Test
	void rechazaUnAreaDeImpresionQueCortaElPieDelFormulario() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "C27").setCellValue("Declaración de la institución");
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$25");
		})), Motivo.ESTRUCTURA, "deja afuera otros textos oficiales");
	}

	/** Las firmas de la plantilla están en la fila 24: entre ellas y la 28 hay tres filas en blanco. Con una más ya es una anotación. */
	@ParameterizedTest
	@CsvSource({ "C28, true", "C29, false" })
	void elPieLlegaHastaTresFilasEnBlanco(String referencia, boolean obligatorio) {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, referencia).setCellValue("Declaración de la institución");
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		}));
		if (obligatorio) {
			rechaza(revision, Motivo.ESTRUCTURA, "deja afuera otros textos oficiales");
		}
		else {
			assertThat(revision.rechazos()).isEmpty();
			assertThat(revision.avisos()).extracting(Hallazgo::mensaje).anyMatch(m -> m.contains("no se va a imprimir"));
		}
	}

	/** Al costado también se rechaza: el sistema no distingue una nota de la firma o la certificación, y perderlas invalida la lista. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Pedir el certificado | la certificación médica",
			"Avisar a la secretaria | las firmas" })
	void rechazaUnaAnotacionAlCostadoQueNombraFirmasOCertificadosYDiceComoResolverlo(String nota, String afuera) {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "L9").setCellValue(nota);
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		}));
		assertThat(revision.rechazos()).extracting(Hallazgo::mensaje).containsExactly(
				"Hoja «LBF_Modelo_Intermedia»: el área de impresión deja afuera " + afuera + ". Ampliala o quitala en Diseño de página, Área de impresión. "
						+ "Si es una anotación que no es parte del modelo oficial, borrala.",
				"Hoja «LBF_Modelo_Intermedia»: lo que quedó fuera del área de impresión está en L9.");
	}

	@Test
	void ubicaLosTextosQueFaltanEnElOrdenDeLaHojaYUnaSolaVez() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "L9").setCellValue("Pedir el certificado");
			celda(hoja, "L10").setCellValue("Firma del médico");
			celda(hoja, "L11").setCellValue("Firma");
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		}));
		assertThat(revision.rechazos()).last().extracting(Hallazgo::mensaje).asString().endsWith("está en L9, L10, L11.");
	}

	/** Cuando falta otra cosa, borrar no es una solución. */
	@Test
	void noProponeBorrarLoQueFaltaDeLaTabla() {
		assertThat(nacional(conArea("$B$7:$H$24")).rechazos()).singleElement().extracting(Hallazgo::mensaje).asString()
				.contains("columnas de la tabla").doesNotContain("borrala");
	}

	/** El texto puede salir de una fórmula, con su resultado guardado o sin él. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', value = {
			"\"FIRMA Y SELLO\" | FIRMA Y SELLO | las firmas",
			"\"FIRMA Y SELLO\" | `` | las firmas",
			"L1 | CERTIFICACIÓN MÉDICA | la certificación médica" })
	void rechazaUnAreaDeImpresionQueDejaAfueraUnaFormulaConTextoObligatorio(String formula, String resultado, String afuera) {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			var celda = celda(hoja, "C27");
			celda.setCellFormula(formula);
			celda.setCellValue(resultado);
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$25");
		})), Motivo.ESTRUCTURA, "deja afuera " + afuera + ". Ampliala");
	}

	@ParameterizedTest
	@ValueSource(strings = { "*", "-", "—", "___" })
	void unSignoSueltoFueraDelAreaDeImpresionNoEsUnTextoOficial(String signo) {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "L9").setCellValue(signo);
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		}));
		assertThat(revision.rechazos()).isEmpty();
	}

	/** Una anotación al costado no es parte del formulario: lo decide ADMIN. */
	@Test
	void avisaLoQueQuedaFueraDelAreaDeImpresion() {
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			celda(hoja, "L9").setCellValue("Ver instructivo");
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
		}));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).filteredOn(a -> a.motivo() == Motivo.ESTRUCTURA).singleElement().satisfies(a -> {
			assertThat(a.mensaje()).contains("no se va a imprimir").doesNotContain("L9");
			assertThat(a.detalle()).contains("LBF_Modelo_Intermedia", "L9");
		});
	}

	/** El ancla de una imagen termina en la celda siguiente, con desplazamiento cero, cuando llega justo hasta el borde. */
	@ParameterizedTest
	@CsvSource({ "8, 23, 5000, true", "9, 24, 0, true", "9, 24, 5000, false", "10, 23, 0, false" })
	void avisaDeUnaImagenQueNoSeImprimeEntera(int columna, int fila, int desplazamiento, boolean entera) throws Exception {
		byte[] imagen = new LibroSinteticoImagen().bytes;
		var revision = nacional(CORRIDA.bytes((hoja, libro) -> {
			libro.setPrintArea(libro.getSheetIndex(hoja), "$B$7:$I$24");
			hoja.createDrawingPatriarch().createPicture(new org.apache.poi.xssf.usermodel.XSSFClientAnchor(0, 0, desplazamiento, desplazamiento, 7, 21, columna, fila),
					libro.addPicture(imagen, org.apache.poi.ss.usermodel.Workbook.PICTURE_TYPE_PNG));
		}));
		assertThat(revision.rechazos()).isEmpty();
		assertThat(revision.avisos()).filteredOn(a -> a.motivo() == Motivo.ESTRUCTURA).extracting(Hallazgo::mensaje)
				.allMatch(m -> m.contains("Una imagen no se imprime entera")).hasSize(entera ? 0 : 1);
	}

	/** Excel deja «#REF!» si se borra lo que el área nombraba. */
	@ParameterizedTest
	@ValueSource(strings = { "#REF!", "LBF_Modelo_Intermedia!#REF!" })
	void rechazaUnAreaDeImpresionRota(String area) throws Exception {
		var partes = oficial();
		cambiar(partes, LIBRO, "<definedNames/>", "<definedNames><definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">" + area + "</definedName></definedNames>");
		assertThat(revisar(partes).admitida()).isFalse();
	}

	/** Con más deportistas que filas, ese número quedaría repetido. */
	@Test
	void rechazaResponsablesNumerados() {
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> {
			var tecnico = java.util.stream.StreamSupport.stream(hoja.spliterator(), false).flatMap(f -> java.util.stream.StreamSupport.stream(f.spliterator(), false))
					.filter(c -> c.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING && c.getStringCellValue().equals("TECNICO/A")).findFirst().orElseThrow();
			var orden = tecnico.getRow().getCell(tecnico.getColumnIndex() - 3);
			orden.setCellValue(tecnico.getSheet().getRow(tecnico.getRowIndex() - 1).getCell(orden.getColumnIndex()).getNumericCellValue() + 1);
		})), Motivo.DATOS_PERSONALES, "vaciá");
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
		rechaza(nacional(CORRIDA.bytes((hoja, libro) -> libro.getFontAt(0).setFontName("Calibri"))), Motivo.ESTRUCTURA, "otra letra de base");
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
		assertThat(revision.avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("oculta");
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
			"teléfono|11 5555-0000", "carpeta pegada a una palabra|enC:\\Inventada", "unidad de disco sola|D:\\", "carpeta con guion bajo|C:\\_Inventada" })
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
			assertThat(a.mensaje()).contains("Comprobá que no sean datos de una persona").doesNotContain("C3");
			assertThat(a.detalle()).contains("«INSTRUCTIVO»", "C3, C4, C5").doesNotContain(PERSONA);
		});
	}

	@Test
	void avisaDeEncabezadosDePaginaNombresDeHojaEImagenesQueNoConoce() throws Exception {
		assertThat(nacional(CORRIDA.bytes((hoja, libro) -> hoja.getHeader().setLeft("Club " + PERSONA))).avisos()).extracting(ValidadorPlantillaTest::completo)
				.singleElement().asString().contains("encabezado o pie").doesNotContain(PERSONA);
		assertThat(nacional(CORRIDA.bytes((hoja, libro) -> libro.setSheetName(2, "Datos " + PERSONA))).avisos()).extracting(ValidadorPlantillaTest::completo)
				.singleElement().asString().contains("nombre de la hoja 3").doesNotContain(PERSONA);
		var partes = oficial();
		partes.put("xl/media/image2.png", new LibroSinteticoImagen().bytes);
		assertThat(revisar(partes).avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("imagen");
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
		assertThat(oculta.avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("hoja oculta", "«INSTRUCTIVO»");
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
		assertThat(revision.avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("B13").doesNotContain(PERSONA);
	}

	@Test
	void miraTodoElEncabezadoDePagina() throws Exception {
		for (String texto : new String[] { "&amp;\"Inventada,Bold\"x", "&amp;C Persona Inventada" }) {
			var partes = oficial();
			cambiar(partes, INTERMEDIA, "<oddHeader>", "<oddHeader>" + texto);
			assertThat(revisar(partes).avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("encabezado o pie").doesNotContain(PERSONA);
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

	/** Los datos que siguen a cada parte repiten los del directorio: si alguno difiere, dos programas podrían leer cosas distintas. */
	@Test
	void rechazaUnDescriptorQueContradiceAlDirectorioDelZip() throws Exception {
		var salida = new ByteArrayOutputStream();
		try (var zip = new java.util.zip.ZipOutputStream(salida)) {
			for (var parte : oficial().entrySet()) {
				zip.putNextEntry(new java.util.zip.ZipEntry(parte.getKey()));
				zip.write(parte.getValue());
			}
		}
		assertThat(nacional(salida.toByteArray()).rechazos()).isEmpty();
		int directorio = java.nio.ByteBuffer.wrap(salida.toByteArray()).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(salida.size() - 6);
		// El descriptor de la última parte: firma, CRC, tamaño comprimido y tamaño original.
		for (int campo = 0; campo < 4; campo++) {
			byte[] archivo = salida.toByteArray();
			archivo[directorio - 16 + 4 * campo] ^= 1;
			// Según el campo, lo nota antes una biblioteca o la revisión propia.
			rechaza(nacional(archivo), Motivo.ARCHIVO, "");
		}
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

	/** Excel abre cada parte con el nombre del directorio; la revisión, con el que va junto al contenido. Dos partes cambiadas mostrarían otra cosa. */
	@Test
	void rechazaNombresCambiadosEnElDirectorioDelZip() throws Exception {
		var partes = oficial();
		partes.put("xl/a1.bin", new byte[] { 7 });
		partes.put("xl/a2.bin", new byte[] { 7 });
		byte[] archivo = LibroSintetico.zip(partes);
		PaqueteXlsx.leer(archivo);
		for (int i : directorio(archivo)) {
			String nombre = new String(archivo, i + 46, archivo[i + 28], StandardCharsets.UTF_8);
			if (nombre.matches("xl/a[12]\\.bin")) {
				archivo[i + 46 + 4] = (byte) (nombre.charAt(4) == '1' ? '2' : '1');
			}
		}
		rechaza(nacional(archivo), Motivo.ARCHIVO, "no coincide");
	}

	/** Cada dato repetido entre el encabezado, el directorio y el final tiene que decir lo mismo: si no, ahí entra un texto o cada programa lee otra cosa. */
	@Test
	void rechazaEncabezadosDelZipQueNoCoinciden() throws Exception {
		byte[] original = LibroSintetico.zip(oficial());
		int central = directorio(original).get(1);
		int local = java.nio.ByteBuffer.wrap(original).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(central + 42);
		int fin = original.length - 22;
		// Opciones, método, CRC y tamaños junto a la parte; opciones, método, disco y atributos en el directorio; discos, cantidades y largo en el final.
		for (int[] campo : new int[][] { { local + 6, 2 }, { local + 8, 2 }, { local + 14, 4 }, { local + 18, 4 }, { local + 22, 4 }, { central + 8, 2 }, { central + 10, 2 },
				{ central + 34, 2 }, { central + 36, 2 }, { fin + 4, 2 }, { fin + 6, 2 }, { fin + 8, 2 }, { fin + 10, 2 }, { fin + 12, 4 }, { fin + 20, 2 } }) {
			byte[] archivo = original.clone();
			Arrays.fill(archivo, campo[0], campo[0] + campo[1], (byte) 'Q');
			var revision = nacional(archivo);
			assertThat(revision.admitida()).as("byte %d de %s", campo[0] < fin ? campo[0] - (campo[0] < central ? local : central) : campo[0] - fin,
					campo[0] < central ? "la parte" : campo[0] < fin ? "el directorio" : "el final").isFalse();
		}
	}

	/** Los tamaños de 64 bits repiten los otros: con cualquier otro valor llevarían un texto. */
	@Test
	void rechazaTamaniosDe64BitsInventados() throws Exception {
		byte[] ceros = unir(new byte[] { 1, 0, 16, 0 }, new byte[16]);
		assertThat(nacional(conBytes(LibroSintetico.zip(oficial()), ceros)).rechazos()).isEmpty();
		byte[] texto = unir(new byte[] { 1, 0, 16, 0 }, "Persona Inventad".getBytes(StandardCharsets.UTF_8));
		rechaza(nacional(conBytes(LibroSintetico.zip(oficial()), texto)), Motivo.ARCHIVO, "agregados");
	}

	/**
	 * Algunas bibliotecas buscan antes del final el anuncio de un segundo directorio, de 64 bits, y le creen a ese. Acá va disimulado en los
	 * campos de la última parte y lleva a un directorio guardado dentro de otra: el que se revisa y el que se abre serían distintos.
	 */
	@Test
	void rechazaUnSegundoDirectorioDisimulado() throws Exception {
		int posicion = 0x00080001;
		byte[] anuncio = { 0x55, 0x54, 8, 0, 'P', 'K', 6, 7, 0, 0, 0, 0, 1, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
		byte[] contenido = new byte[posicion + 100];
		byte[] archivo = sinComprimir(contenido);
		PaqueteXlsx.leer(archivo);
		int inicio = java.nio.ByteBuffer.wrap(archivo).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(archivo.length - 6);
		int entradas = directorio(archivo).size();
		int largo = archivo.length - 22 - inicio + anuncio.length;
		java.nio.ByteBuffer.wrap(contenido).order(java.nio.ByteOrder.LITTLE_ENDIAN).position(posicion - 30 - "a.bin".length()).putInt(0x06064b50).putLong(44)
				.putShort((short) 45).putShort((short) 45).putInt(0).putInt(0).putLong(entradas).putLong(entradas).putLong(largo).putLong(inicio);
		archivo = sinComprimir(contenido);
		int fin = archivo.length - 22;
		byte[] conAnuncio = unir(Arrays.copyOf(archivo, fin), anuncio, Arrays.copyOfRange(archivo, fin, archivo.length));
		var b = java.nio.ByteBuffer.wrap(conAnuncio).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		b.putShort(directorio(archivo).getLast() + 30, (short) anuncio.length).putInt(conAnuncio.length - 10, largo);
		rechaza(nacional(conAnuncio), Motivo.ARCHIVO, "no coincide");
	}

	private static byte[] sinComprimir(byte[] primera) throws Exception {
		Map<String, byte[]> partes = new java.util.LinkedHashMap<>();
		partes.put("a.bin", primera);
		partes.putAll(oficial());
		var salida = new ByteArrayOutputStream();
		try (var zip = new java.util.zip.ZipOutputStream(salida)) {
			for (var parte : partes.entrySet()) {
				var crc = new java.util.zip.CRC32();
				crc.update(parte.getValue());
				var entrada = new java.util.zip.ZipEntry(parte.getKey());
				entrada.setMethod(java.util.zip.ZipEntry.STORED);
				entrada.setSize(parte.getValue().length);
				entrada.setCrc(crc.getValue());
				zip.putNextEntry(entrada);
				zip.write(parte.getValue());
			}
		}
		return salida.toByteArray();
	}

	/** Las fechas ocupan un largo fijo según cuántas haya: lo demás no son fechas. */
	@Test
	void rechazaFechasDelZipQueNoLoSon() throws Exception {
		for (byte[] fecha : new byte[][] { { 0x55, 0x54, 4, 0, 1, 0, 0, 0 }, { 0x55, 0x54, 5, 0, 'P', 0, 0, 0, 0 } }) {
			rechaza(nacional(conBytes(LibroSintetico.zip(oficial()), fecha)), Motivo.ARCHIVO, "agregados");
		}
	}

	/** Doscientas entradas del directorio que apuntan a la misma parte la descomprimirían doscientas veces. */
	@Test
	void respondeEnseguidaAnteUnDirectorioRepetido() throws Exception {
		Map<String, byte[]> partes = new java.util.LinkedHashMap<>();
		partes.put("a000", new byte[19 * 1024 * 1024]);
		IntStream.range(1, 200).forEach(i -> partes.put("a%03d".formatted(i), new byte[0]));
		byte[] archivo = LibroSintetico.zip(partes);
		var entradas = directorio(archivo);
		int inicio = entradas.getFirst();
		byte[] primera = Arrays.copyOfRange(archivo, inicio, entradas.get(1));
		for (int i : entradas) {
			System.arraycopy(primera, 0, archivo, i, primera.length);
		}
		long antes = System.nanoTime();
		rechaza(nacional(archivo), Motivo.ARCHIVO, "dañado");
		assertThat(Duration.ofNanos(System.nanoTime() - antes)).isLessThan(Duration.ofSeconds(2));
	}

	private static List<Integer> directorio(byte[] zip) {
		var b = java.nio.ByteBuffer.wrap(zip).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		List<Integer> entradas = new java.util.ArrayList<>();
		for (int i = b.getInt(zip.length - 6); b.getInt(i) == 0x02014b50; i += 46 + b.getShort(i + 28) + b.getShort(i + 30) + b.getShort(i + 32)) {
			entradas.add(i);
		}
		return entradas;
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

	/** POI escribe en el registro el nombre de una hoja que no puede abrir: no tiene que llegar a verla. */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void unaRelacionParecidaNoLlegaALaBiblioteca(CapturedOutput salida) throws Exception {
		var partes = LibroSintetico.abrir(CORRIDA.bytes((hoja, libro) -> libro.setSheetName(2, PERSONA)));
		String relaciones = "xl/_rels/workbook.xml.rels";
		String original = texto(partes, relaciones);
		for (String tipo : new String[] { "x", PlantillaAlterada.R + "/" + PERSONA, PlantillaAlterada.R.toUpperCase(java.util.Locale.ROOT) }) {
			partes.put(relaciones, original.replace("\"" + PlantillaAlterada.R + "/worksheet\"", "\"" + tipo + "/worksheet\"").getBytes(StandardCharsets.UTF_8));
			rechaza(revisar(partes), Motivo.CONTENIDO_NO_ADMITIDO, "que el sistema no reconoce");
		}
		assertThat(salida.getAll()).doesNotContain(PERSONA);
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
					assertThat(revision.avisos()).extracting(ValidadorPlantillaTest::completo).singleElement().asString().contains("A2000");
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

	/** Numerada solo en la última columna que admite Excel: buscarla no puede costar recorrer las 16.384 de cada fila. */
	@Test
	void respondeEnseguidaAnteUnaNumeracionLejana() throws Exception {
		int[] encontrados = new int[1];
		var partes = LibroSintetico.abrir(CORRIDA.bytes((hoja, libro) -> {
			var federados = libro.getSheetAt(0);
			sinResponsables(federados);
			encontrados[0] = IntStream.rangeClosed(1, 40).filter(i -> "APELLIDO Y NOMBRE".equals(celda(federados, "F" + i).toString())).findFirst().orElseThrow();
		}));
		int titulos = encontrados[0];
		String hoja = texto(partes, PlantillaAlterada.FEDERADOS);
		partes.put(PlantillaAlterada.FEDERADOS, (hoja.substring(0, hoja.indexOf("<row r=\"" + (titulos + 1) + "\"")) + IntStream.rangeClosed(1, 18_000)
				.mapToObj(i -> "<row r=\"" + (titulos + i) + "\"><c r=\"XFD" + (titulos + i) + "\"><v>" + i + "</v></c></row>").collect(Collectors.joining())
				+ hoja.substring(hoja.indexOf("</sheetData>"))).getBytes(StandardCharsets.UTF_8));
		assertThat(assertTimeoutPreemptively(Duration.ofSeconds(8), () -> revisar(partes))).isNotNull();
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

	/** La explicación y el lugar. */
	static String completo(Hallazgo hallazgo) {
		return hallazgo.mensaje() + " " + hallazgo.detalle();
	}

	private static RevisionPlantilla nacional(byte[] archivo) {
		return ValidadorPlantilla.revisar(archivo, TipoCompetencia.NACIONAL);
	}

	private static RevisionPlantilla revisar(Map<String, byte[]> partes) {
		return nacional(LibroSintetico.zip(partes));
	}
}
