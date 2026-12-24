package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Edición selectiva sobre un libro sintético, leída después con Apache POI, que no participa en la escritura. */
class HojaXlsxTest {

	private static final int PRIMERA = 5;
	private static final int ULTIMA = 8;

	@Test
	void escribeValoresYSoloCambiaLaHojaDestino() throws Exception {
		byte[] original = new LibroSintetico().bytes();
		byte[] editado = editar(new LibroSintetico(), hoja -> {
			hoja.texto("C5", "Apellido Uno");
			hoja.numero("D5", 40000001);
			hoja.fecha("E5", LocalDate.of(2013, 1, 2));
			hoja.vaciar("A6");
		});
		var antes = LibroSintetico.abrir(original);
		var despues = LibroSintetico.abrir(editado);
		assertThat(despues.keySet()).containsExactlyElementsOf(antes.keySet());
		antes.forEach((nombre, contenido) -> {
			if (!nombre.equals(LibroSintetico.PARTE_HOJA)) {
				assertThat(despues.get(nombre)).as(nombre).isEqualTo(contenido);
			}
		});
		leer(editado, hoja -> {
			assertThat(celda(hoja, "C5").getStringCellValue()).isEqualTo("Apellido Uno");
			assertThat(celda(hoja, "D5").getNumericCellValue()).isEqualTo(40000001);
			assertThat(celda(hoja, "E5").getLocalDateTimeCellValue()).isEqualTo(LocalDate.of(2013, 1, 2).atStartOfDay());
			assertThat(celda(hoja, "A6").getCellType()).isEqualTo(CellType.BLANK);
			assertThat(List.of(estilo(hoja, "C5"), estilo(hoja, "D5"), estilo(hoja, "E5"), estilo(hoja, "A6"))).containsExactly(1, 1, 2, 2);
			assertThat(celda(hoja, "B6").getCellFormula()).isEqualTo("+D6*$F$4+A$10");
			assertThat(celda(hoja, "B2").getStringCellValue()).isEqualTo("Título");
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "=1+1", "+D5", "@SUM(A1)", "O'Higgins & <Ñandú>", "«Zoë» \"José\" 𝒜", "  con espacios  ", "dos\nlíneas\ty\rretorno", "_x0041_", "\u0001 control",
			"suelto \uD835", "\uFFFF" })
	void losTextosNuncaSonFormulasNiRompenElXml(String texto) throws Exception {
		leer(editar(new LibroSintetico(), hoja -> hoja.texto("C5", texto)), hoja -> {
			assertThat(celda(hoja, "C5").getCellType()).isEqualTo(CellType.STRING);
			assertThat(celda(hoja, "C5").getStringCellValue()).isEqualTo(texto);
		});
	}

	/** Una celda ausente se crea en su lugar y con el aspecto que ya mostraba: el de su fila o el de su columna. */
	@Test
	void creaLasCeldasAusentesEnOrden() throws Exception {
		leer(editar(new LibroSintetico(), hoja -> {
			hoja.numero("F5", 7);
			hoja.texto("B10", "Función");
			hoja.numero("C3", 3);
			hoja.numero("A15", 15);
		}), hoja -> {
			assertThat(estilo(hoja, "F5")).as("columna").isEqualTo(2);
			assertThat(estilo(hoja, "B10")).as("fila").isEqualTo(1);
			assertThat(celda(hoja, "C3").getNumericCellValue()).isEqualTo(3);
			assertThat(celda(hoja, "A15").getNumericCellValue()).isEqualTo(15);
			enOrden(hoja);
		});
	}

	@Test
	void noPisaUnaFormulaNiEscribeDondeNoSeVe() {
		noEdita(hoja -> hoja.numero("B5", 1), "B5");
		noEdita(hoja -> hoja.vaciar("B9"), "B9");
		noEdita(hoja -> hoja.texto("C2", "oculto"), "C2");
		noEdita(hoja -> hoja.texto("C5", "x".repeat(32768)), "C5");
		noEdita(hoja -> hoja.fecha("E5", LocalDate.of(1900, 2, 28)), "E5");
	}

	@Test
	void guardaElResultadoDeUnaFormulaSinCambiarla() throws Exception {
		leer(editar(new LibroSintetico(), hoja -> hoja.resultado("B9", 20000001)), hoja -> {
			assertThat(celda(hoja, "B9").getCellFormula()).isEqualTo("+D9");
			assertThat(celda(hoja, "B9").getNumericCellValue()).isEqualTo(20000001);
		});
		noEdita(hoja -> hoja.resultado("C5", 1), "C5");
	}

	@Test
	void agregaUnaFormulaEnUnaCeldaVacia() throws Exception {
		leer(editar(new LibroSintetico(), hoja -> hoja.formula("C9", "+D9", 5)), hoja -> {
			assertThat(celda(hoja, "C9").getCellFormula()).isEqualTo("+D9");
			assertThat(celda(hoja, "C9").getNumericCellValue()).isEqualTo(5);
		});
		noEdita(hoja -> hoja.formula("B9", "+D10", 5), "B9");
	}

	@Test
	void respetaElCalendarioDe1904() throws Exception {
		var libro = new LibroSintetico().cambiar(LibroSintetico.PARTE_LIBRO, "<workbookPr/>", "<workbookPr date1904=\"1\"/>");
		leer(editar(libro, hoja -> hoja.fecha("E5", LocalDate.of(2013, 1, 2))),
				hoja -> assertThat(celda(hoja, "E5").getLocalDateTimeCellValue()).isEqualTo(LocalDate.of(2013, 1, 2).atStartOfDay()));
	}

	/** El dato que no entra se achica; fuente, bordes, alineación y todos los estilos de la plantilla quedan como estaban. */
	@Test
	void reduceUnaCeldaConUnEstiloAgregadoAlFinal() throws Exception {
		byte[] libro = editar(new LibroSintetico(), hoja -> {
			hoja.fecha("E5", LocalDate.of(2013, 1, 2));
			hoja.reducir("E5", "dd/mm/yyyy");
			hoja.reducir("E6", "dd/mm/yyyy");
			hoja.reducir("A8", null);
		});
		leer(libro, hoja -> {
			assertThat(celda(hoja, "E5").getCellStyle().getDataFormatString()).isEqualTo("dd/mm/yyyy");
			assertThat(celda(hoja, "E5").getCellStyle().getShrinkToFit()).isTrue();
			assertThat(estilo(hoja, "E6")).as("mismo estilo, una sola vez").isEqualTo(estilo(hoja, "E5"));
			assertThat(celda(hoja, "A8").getCellStyle().getShrinkToFit()).isTrue();
			assertThat(celda(hoja, "A8").getCellStyle().getAlignment()).isEqualTo(HorizontalAlignment.RIGHT);
			assertThat(celda(hoja, "A8").getCellStyle().getDataFormat()).isZero();
			assertThat(List.of(estilo(hoja, "E7"), estilo(hoja, "A5"))).containsExactly(2, 1);
			assertThat(hoja.getWorkbook().getNumCellStyles()).isEqualTo(6);
		});
	}

	@Test
	void parteElTextoEnLineasYAgrandaSoloSuFila() throws Exception {
		byte[] libro = editar(new LibroSintetico(), hoja -> hoja.partir("A8", 46.5));
		leer(libro, hoja -> {
			assertThat(celda(hoja, "A8").getCellStyle().getWrapText()).isTrue();
			assertThat(celda(hoja, "A8").getCellStyle().getShrinkToFit()).isFalse();
			assertThat(celda(hoja, "A8").getCellStyle().getAlignment()).isEqualTo(HorizontalAlignment.RIGHT);
			assertThat(hoja.getRow(7).getHeightInPoints()).isEqualTo(46.5f);
			assertThat(hoja.getRow(7).getCTRow().getCustomHeight()).isTrue();
			assertThat(hoja.getRow(6).getHeightInPoints()).isEqualTo(27f);
		});
	}

	@Test
	void ajustaLaImpresionAUnaPaginaDeAnchoConservandoLoDemas() throws Exception {
		var libro = new LibroSintetico().cambiar(LibroSintetico.PARTE_HOJA, "<pageSetup orientation", "<pageSetup scale=\"70\" orientation");
		leer(editar(libro, HojaXlsx::ajustarAlAncho), hoja -> {
			assertThat(hoja.getFitToPage()).isTrue();
			assertThat(hoja.getPrintSetup().getFitWidth()).isEqualTo((short) 1);
			assertThat(hoja.getPrintSetup().getFitHeight()).isZero();
			assertThat(hoja.getPrintSetup().getLandscape()).isTrue();
			assertThat(hoja.getCTWorksheet().getPageSetup().isSetScale()).isFalse();
		});
	}

	@Test
	void sinConfiguracionDePaginaNoSeAjusta() {
		var libro = new LibroSintetico().cambiar(LibroSintetico.PARTE_HOJA, "<pageSetup orientation=\"landscape\"/>", "");
		assertThatThrownBy(() -> editar(libro, HojaXlsx::ajustarAlAncho)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	@Test
	void centraEnElAltoConservandoLoQueYaTeniaLaCelda() throws Exception {
		byte[] libro = editar(new LibroSintetico(), hoja -> {
			hoja.reducir("A8", null);
			hoja.centrar("A8");
			hoja.partir("A7", 40);
			hoja.centrar("A7");
			hoja.centrar("A5");
		});
		leer(libro, hoja -> {
			for (String referencia : List.of("A5", "A7", "A8")) {
				assertThat(celda(hoja, referencia).getCellStyle().getVerticalAlignment()).isEqualTo(VerticalAlignment.CENTER);
			}
			assertThat(celda(hoja, "A8").getCellStyle().getShrinkToFit()).isTrue();
			assertThat(celda(hoja, "A8").getCellStyle().getAlignment()).isEqualTo(HorizontalAlignment.RIGHT);
			assertThat(celda(hoja, "A7").getCellStyle().getWrapText()).isTrue();
			assertThat(celda(hoja, "A5").getCellStyle().getShrinkToFit()).isFalse();
			assertThat(estilo(hoja, "A6")).isEqualTo(2);
		});
	}

	@Test
	void cambiaSoloLosMargenesLaterales() throws Exception {
		leer(editar(new LibroSintetico(), hoja -> hoja.margenesLaterales(0.25)), hoja -> {
			assertThat(List.of(hoja.getMargin(PageMargin.LEFT), hoja.getMargin(PageMargin.RIGHT))).containsExactly(0.25, 0.25);
			assertThat(List.of(hoja.getMargin(PageMargin.TOP), hoja.getMargin(PageMargin.BOTTOM), hoja.getMargin(PageMargin.HEADER))).containsExactly(0.5, 0.5, 0.3);
		});
	}

	/** Los elementos nuevos van donde el esquema los espera: fuera de lugar, Excel pide reparar el libro. */
	@Test
	void repiteUnaFilaYCortaLasPaginas() throws Exception {
		byte[] libro = editar(sinTitulosNiSaltos(), hoja -> {
			hoja.repetirAlImprimir(4);
			hoja.cortarDespuesDe(List.of(6, 9));
		});
		var partes = LibroSintetico.abrir(libro);
		assertThat(new String(partes.get(LibroSintetico.PARTE_LIBRO), StandardCharsets.UTF_8)).contains(
				"</sheets><definedNames><definedName localSheetId=\"1\" name=\"_xlnm.Print_Titles\">'Lista de prueba'!$4:$4</definedName></definedNames></workbook>");
		assertThat(new String(partes.get(LibroSintetico.PARTE_HOJA), StandardCharsets.UTF_8)).contains("<pageSetup orientation=\"landscape\"/><rowBreaks "
				+ "count=\"2\" manualBreakCount=\"2\"><brk id=\"6\" man=\"1\" max=\"16383\"/><brk id=\"9\" man=\"1\" max=\"16383\"/></rowBreaks><drawing ");
		leer(libro, hoja -> {
			assertThat(hoja.getRepeatingRows().formatAsString()).isEqualTo("4:4");
			assertThat(hoja.getRowBreaks()).containsExactly(5, 8);
		});
	}

	@Test
	void sinCortesNoAgregaNada() throws Exception {
		assertThat(LibroSintetico.abrir(editar(sinTitulosNiSaltos(), hoja -> hoja.cortarDespuesDe(List.of()))).get(LibroSintetico.PARTE_HOJA))
				.asString(StandardCharsets.UTF_8).doesNotContain("rowBreaks");
	}

	/** Una plantilla que ya decide su paginado se revisa antes de usarla: no se pisa ni se mezcla. */
	@Test
	void noPisaTitulosNiSaltosDeLaPlantilla() {
		assertThatThrownBy(() -> editar(new LibroSintetico(), hoja -> hoja.repetirAlImprimir(4))).isInstanceOf(PlantillaNoCompatibleException.class);
		assertThatThrownBy(() -> editar(new LibroSintetico(), hoja -> hoja.cortarDespuesDe(List.of(6)))).isInstanceOf(PlantillaNoCompatibleException.class);
		var sinMargenes = new LibroSintetico().cambiar(LibroSintetico.PARTE_HOJA,
				"<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>", "");
		assertThatThrownBy(() -> editar(sinMargenes, hoja -> hoja.margenesLaterales(0.25))).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	private static LibroSintetico sinTitulosNiSaltos() {
		return new LibroSintetico()
				.cambiar(LibroSintetico.PARTE_HOJA, "<rowBreaks count=\"1\" manualBreakCount=\"1\"><brk id=\"10\" max=\"16383\" man=\"1\"/></rowBreaks>", "")
				.cambiar(LibroSintetico.PARTE_LIBRO, "<definedNames><definedName name=\"_xlnm.Print_Area\" localSheetId=\"1\">'Lista de prueba'!$A$1:$F$12</definedName>"
						+ "<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"1\">'Lista de prueba'!$A:$B,'Lista de prueba'!$4:$4</definedName>"
						+ "<definedName name=\"Ajeno\">Otra!$A$9</definedName></definedNames>", "");
	}

	/** Dos hojas marcadas a la vez quedan agrupadas: lo que se escribe en una se escribe también en la otra. */
	@Test
	void abreEnLaHojaDestinoYSoloEnElla() throws Exception {
		var libro = new LibroSintetico().cambiar("xl/worksheets/sheet1.xml", "<sheetData>",
				"<sheetViews><sheetView tabSelected=\"1\" workbookViewId=\"0\"/></sheetViews><sheetData>");
		leer(editar(libro, HojaXlsx::activar), hoja -> {
			assertThat(hoja.getWorkbook().getActiveSheetIndex()).isEqualTo(1);
			assertThat(hoja.isSelected()).isTrue();
			assertThat(hoja.getWorkbook().getSheetAt(0).isSelected()).isFalse();
		});
		var sinVistas = new LibroSintetico().cambiar(LibroSintetico.PARTE_LIBRO, "<bookViews><workbookView activeTab=\"0\"/></bookViews>", "");
		var antes = LibroSintetico.abrir(sinVistas.bytes());
		byte[] activo = editar(sinVistas, HojaXlsx::activar);
		leer(activo, hoja -> assertThat(hoja.getWorkbook().getActiveSheetIndex()).isEqualTo(1));
		assertThat(LibroSintetico.abrir(activo).get("xl/worksheets/sheet1.xml")).isEqualTo(antes.get("xl/worksheets/sheet1.xml"));
	}

	@Test
	void guardaTambienUnResultadoDeTexto() throws Exception {
		leer(editar(new LibroSintetico(), hoja -> hoja.resultado("B9", "007")), hoja -> {
			assertThat(celda(hoja, "B9").getCachedFormulaResultType()).isEqualTo(CellType.STRING);
			assertThat(celda(hoja, "B9").getStringCellValue()).isEqualTo("007");
		});
	}

	@ParameterizedTest
	@CsvSource({ "1", "3", "26" })
	void lasFilasNuevasCopianUnaFilaInteriorYLoQueSigueSeCorre(int n) throws Exception {
		leer(ampliar(new LibroSintetico(), n), hoja -> {
			for (int fila = ULTIMA; fila < ULTIMA + n; fila++) {
				assertThat(hoja.getRow(fila - 1).getHeightInPoints()).as("alto de la fila interior").isEqualTo(27);
				assertThat(estilo(hoja, "A" + fila)).as("estilo de la fila interior").isEqualTo(2);
				assertThat(celda(hoja, "A" + fila).getCellType()).as("sin el valor copiado").isEqualTo(CellType.BLANK);
				assertThat(celda(hoja, "B" + fila).getCellFormula()).isEqualTo("+D" + fila + "*$F$4+A$" + (10 + n));
			}
			int ultima = ULTIMA + n;
			assertThat(hoja.getRow(ultima - 1).getHeightInPoints()).as("la última fila conserva la suya").isEqualTo(28);
			assertThat(estilo(hoja, "A" + ultima)).isEqualTo(3);
			assertThat(celda(hoja, "A" + ultima).getNumericCellValue()).isEqualTo(4);
			assertThat(celda(hoja, "B" + ultima).getCellFormula()).isEqualTo("+D" + ultima + "*$F$4+A$" + (10 + n));
			assertThat(celda(hoja, "B5").getCellFormula()).isEqualTo("+D5*$F$4+A$" + (10 + n));
			assertThat(celda(hoja, "F4").getCellFormula()).isEqualTo("SUM(A5:A" + ultima + ")+COUNTA(C5:C" + ultima + ")");
			assertThat(celda(hoja, "B" + (9 + n)).getCellFormula()).isEqualTo("+D" + (9 + n));
			assertThat(celda(hoja, "F" + (12 + n)).getCellFormula()).isEqualTo("IF(F4>0,\"A8: \"&A" + ultima + ",'Otra'!B9)");
			assertThat(hoja.getRow(9 + n).getHeightInPoints()).isEqualTo(20);
			enOrden(hoja);
		});
	}

	@Test
	void correCombinacionesImagenesImpresionYSaltos() throws Exception {
		byte[] ampliado = ampliar(new LibroSintetico(), 3);
		// Extremos de cada imagen, desde 0: la del título no se mueve, la que cruza se estira, la de tamaño fijo no, la del pie baja y la
		// absoluta queda donde estaba.
		var dibujo = new String(LibroSintetico.abrir(ampliado).get(LibroSintetico.PARTE_DIBUJO), StandardCharsets.UTF_8);
		assertThat(Pattern.compile("<xdr:row>(\\d+)</xdr:row>").matcher(dibujo).results().map(m -> m.group(1)))
				.containsExactly("0", "5", "13", "5", "10", "13", "14", "10", "11");
		leer(ampliado, hoja -> {
			assertThat(hoja.getMergedRegions()).extracting(CellRangeAddress::formatAsString)
					.containsExactlyInAnyOrder("B2:F2", "E7:F7", "E8:F8", "E9:F9", "E10:F10", "E11:F11", "A15:C15");
			assertThat(hoja.getCTWorksheet().getMergeCells().getCount()).isEqualTo(7);
			assertThat(hoja.getDrawingPatriarch().getShapes()).hasSize(5);
			var libro = hoja.getWorkbook();
			assertThat(libro.getPrintArea(1)).isEqualTo("'Lista de prueba'!$A$1:$F$15");
			assertThat(libro.getName("Ajeno").getRefersToFormula()).isEqualTo("Otra!$A$9");
			assertThat(hoja.getRepeatingRows().formatAsString()).isEqualTo("4:4");
			// POI lo numera desde 0: en el archivo es 13.
			assertThat(hoja.getRowBreaks()).containsExactly(12);
			assertThat(hoja.getCTWorksheet().getDimension().getRef()).isEqualTo("A1:F15");
		});
	}

	@Test
	void alAmpliarSoloCambianLasPartesQueDependenDeLasFilas() throws Exception {
		var antes = LibroSintetico.abrir(new LibroSintetico().bytes());
		var despues = LibroSintetico.abrir(ampliar(new LibroSintetico(), 3));
		assertThat(antes.keySet()).containsExactlyElementsOf(despues.keySet());
		assertThat(antes.keySet().stream().filter(n -> !java.util.Arrays.equals(antes.get(n), despues.get(n)))).containsExactlyInAnyOrder(
				LibroSintetico.PARTE_HOJA, LibroSintetico.PARTE_LIBRO, LibroSintetico.PARTE_DIBUJO, LibroSintetico.PARTE_CALCULO);
		// Las entradas de «Otra» no se tocan; una sin hoja propia hereda la de la anterior.
		assertThat(new String(despues.get(LibroSintetico.PARTE_CALCULO), StandardCharsets.UTF_8)).contains("<c i=\"7\" r=\"B9\"/>",
				"<c i=\"3\" r=\"F15\"/>", "<c r=\"B12\"/>", "<c r=\"B5\"/>", "<c r=\"F4\"/>");
	}

	@Test
	void lasFilasNuevasSeCompletanComoLasDemas() throws Exception {
		byte[] libro = editar(new LibroSintetico(), hoja -> {
			hoja.ampliar(PRIMERA, ULTIMA, 26);
			IntStream.range(0, 30).forEach(i -> {
				hoja.numero("A" + (PRIMERA + i), i + 1);
				hoja.texto("C" + (PRIMERA + i), "Apellido" + i);
				hoja.numero("D" + (PRIMERA + i), 40000000 + i);
			});
		});
		leer(libro, hoja -> {
			var evaluador = hoja.getWorkbook().getCreationHelper().createFormulaEvaluator();
			assertThat(evaluador.evaluate(celda(hoja, "F4")).getNumberValue()).isEqualTo(465 + 30);
			assertThat(celda(hoja, "C34").getStringCellValue()).isEqualTo("Apellido29");
		});
	}

	@Test
	void ampliarCeroFilasNoCambiaNada() throws Exception {
		assertThat(LibroSintetico.abrir(ampliar(new LibroSintetico(), 0)).get(LibroSintetico.PARTE_LIBRO))
				.isEqualTo(LibroSintetico.abrir(new LibroSintetico().bytes()).get(LibroSintetico.PARTE_LIBRO));
	}

	@Test
	void sinFilaInteriorNoHayQueCopiar() {
		assertThatThrownBy(() -> hoja(new LibroSintetico()).ampliar(7, 8, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
		assertThatThrownBy(() -> hoja(new LibroSintetico()).ampliar(5, 8, -1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> hoja(new LibroSintetico()).ampliar(5, 8, 1048576)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	/** Lo que depende de las filas y el motor no sabe correr detiene la ampliación: nunca se entrega un libro corrido a medias. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"<pageMargins |<conditionalFormatting sqref=\"A5:A8\"/><pageMargins ",
			"<pageMargins |<dataValidations count=\"0\"/><pageMargins ",
			"<drawing r:id=\"rId1\"/>|<drawing r:id=\"rId1\"/><legacyDrawing r:id=\"rId2\"/>",
			"<drawing r:id=\"rId1\"/>|<drawing r:id=\"rId1\"/><tableParts count=\"0\"/>",
			"<f>+D9</f>|<f t=\"array\" ref=\"B9\">+D9</f>",
			"<f>+D9</f>|<f>[1]Hoja!D9</f>",
			"<f>+D9</f>|<f t=\"shared\" si=\"9\"/>" })
	void noAmpliaLoQueNoSabeCorrer(String antes, String despues) {
		var libro = new LibroSintetico().cambiar(LibroSintetico.PARTE_HOJA, antes, despues);
		assertThatThrownBy(() -> hoja(libro).ampliar(PRIMERA, ULTIMA, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	@Test
	void noAmpliaSiOtraHojaDependeDeEsta() {
		var libro = new LibroSintetico().cambiar("xl/worksheets/sheet1.xml", "A9+1", "'lista de prueba'!A9");
		assertThatThrownBy(() -> hoja(libro).ampliar(PRIMERA, ULTIMA, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	@Test
	void noAmpliaConGraficosNiFormasVinculadasACeldas() {
		var grafico = new LibroSintetico().cambiar("[Content_Types].xml", "</Types>",
				"<Override PartName=\"/xl/charts/chart1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawingml.chart+xml\"/></Types>");
		var forma = new LibroSintetico().cambiar(LibroSintetico.PARTE_DIBUJO, "</xdr:wsDr>",
				"<xdr:absoluteAnchor><xdr:sp textlink=\"$A$8\"/></xdr:absoluteAnchor></xdr:wsDr>");
		for (var libro : List.of(grafico, forma)) {
			assertThatThrownBy(() -> hoja(libro).ampliar(PRIMERA, ULTIMA, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
		}
	}

	/** Hay programas que escriben el libro con prefijos en lugar del espacio de nombres predeterminado. */
	@Test
	void escribeEnUnaHojaConPrefijos() throws Exception {
		var libro = new LibroSintetico().agregar(LibroSintetico.PARTE_HOJA, ("<x:worksheet xmlns:x=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
				+ "<x:sheetData><x:row r=\"4\"/></x:sheetData></x:worksheet>").getBytes(StandardCharsets.UTF_8));
		leer(editar(libro, hoja -> {
			hoja.texto("B2", "Nombre");
			hoja.numero("C4", 4);
		}), hoja -> {
			assertThat(celda(hoja, "B2").getStringCellValue()).isEqualTo("Nombre");
			assertThat(celda(hoja, "C4").getNumericCellValue()).isEqualTo(4);
		});
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "<row r=\"9\"|<row r=\"3\"", "<c r=\"D9\"|<c r=\"A9\"", "<c r=\"D9\"|<c", "<c r=\"D9\"|<c r=\"D8\"", "<row r=\"9\"|<row" })
	void rechazaFilasOCeldasFueraDeOrden(String antes, String despues) {
		assertThatThrownBy(() -> hoja(new LibroSintetico().cambiar(LibroSintetico.PARTE_HOJA, antes, despues)))
				.isInstanceOf(PlantillaNoCompatibleException.class);
	}

	@Test
	void rechazaUnaHojaQueNoExiste() {
		assertThatThrownBy(() -> HojaXlsx.abrir(PaqueteXlsx.leer(new LibroSintetico().bytes()), "Otra lista"))
				.isInstanceOf(PlantillaNoCompatibleException.class);
	}

	private static byte[] ampliar(LibroSintetico libro, int n) {
		return editar(libro, hoja -> hoja.ampliar(PRIMERA, ULTIMA, n));
	}

	private static HojaXlsx hoja(LibroSintetico libro) {
		return HojaXlsx.abrir(PaqueteXlsx.leer(libro.bytes()), LibroSintetico.HOJA);
	}

	private static byte[] editar(LibroSintetico libro, Consumer<HojaXlsx> cambios) {
		var hoja = hoja(libro);
		cambios.accept(hoja);
		return hoja.guardar().escribir();
	}

	/** Se niega y el mensaje dice la celda. */
	private static void noEdita(Consumer<HojaXlsx> cambio, String celda) {
		assertThatThrownBy(() -> cambio.accept(hoja(new LibroSintetico()))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(celda);
	}

	private static void leer(byte[] bytes, Consumer<XSSFSheet> comprobacion) throws Exception {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			comprobacion.accept(libro.getSheet(LibroSintetico.HOJA));
		}
	}

	private static XSSFCell celda(XSSFSheet hoja, String referencia) {
		var r = new CellReference(referencia);
		return hoja.getRow(r.getRow()).getCell(r.getCol());
	}

	private static int estilo(XSSFSheet hoja, String referencia) {
		return celda(hoja, referencia).getCellStyle().getIndex();
	}

	/** Excel exige filas y celdas en orden; POI lo tolera. */
	private static void enOrden(XSSFSheet hoja) {
		var filas = hoja.getCTWorksheet().getSheetData().getRowList();
		assertThat(filas).extracting(f -> f.getR()).isSorted().doesNotHaveDuplicates();
		for (var fila : filas) {
			var columnas = fila.getCList().stream().map(c -> new CellReference(c.getR())).toList();
			assertThat(columnas).allMatch(c -> c.getRow() + 1L == fila.getR());
			assertThat(columnas).extracting(c -> (int) c.getCol()).isSorted().doesNotHaveDuplicates();
		}
	}
}
