package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** El verificador deja pasar la lista bien escrita y detiene cualquier diferencia con la plantilla que nadie autorizó. */
class VerificadorListaTest {

	private static final PlantillaAnual NACIONAL = PlantillaAnual.NACIONAL_2026;
	private static final String INTERMEDIA = "xl/worksheets/sheet2.xml";

	@ParameterizedTest
	@ValueSource(ints = { 1, 3, 8, 9, 12, 30 })
	void aceptaLaListaNacional(int cantidad) throws Exception {
		var cambios = cambios(cantidad);
		byte[] libro = ListaNacional.aplicar(NACIONAL.abrir(), cambios);
		assertThatCode(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, cambios)).doesNotThrowAnyException();
	}

	/** Solo cambian la hoja de carga, la hoja activa y los estilos que se agregan. Federados, el instructivo y las imágenes, ni un byte. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 30 })
	void todoLoDemasConservaSusBytes(int cantidad) throws Exception {
		var antes = LibroSintetico.abrir(NACIONAL.abrir());
		var despues = LibroSintetico.abrir(ListaNacional.aplicar(NACIONAL.abrir(), cambios(cantidad)));
		assertThat(despues.keySet()).containsExactlyElementsOf(antes.keySet());
		assertThat(antes.keySet().stream().filter(n -> !Arrays.equals(antes.get(n), despues.get(n))))
				.containsExactlyInAnyOrder(INTERMEDIA, "xl/workbook.xml", "xl/styles.xml");
	}

	/** El modelo original no trae la fórmula de licencia en la primera ni en la última fila del bloque. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 8, 12, 30 })
	void completaLasLicenciasQueLeFaltanAlModelo(int cantidad) throws Exception {
		byte[] modelo = alterar(alterar(NACIONAL.abrir(), INTERMEDIA, "<f>\\+G13</f>", ""), INTERMEDIA, "<f>\\+G20</f>", "");
		var cambios = cambios(cantidad);
		byte[] libro = ListaNacional.aplicar(modelo, cambios);
		VerificadorLista.comprobar(modelo, libro, cambios);
		var hoja = new String(LibroSintetico.abrir(libro).get(INTERMEDIA), StandardCharsets.UTF_8);
		for (int fila = 13; fila <= 22 + Math.max(0, cantidad - 8); fila++) {
			assertThat(hoja).contains("<f>+G" + fila + "</f>");
		}
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"dato distinto|celda E14|xl/worksheets/sheet2.xml|Apellido2 Nombre|Apellido9 Nombre",
			"documento distinto|celda B14|xl/worksheets/sheet2.xml|<v>40000002</v></c><c r=\"H|<v>40000003</v></c><c r=\"H",
			"resultado de fórmula viejo|resultado guardado en la celda B14|xl/worksheets/sheet2.xml|<f>\\+G14</f><v>40000002</v>|<f>+G14</f><v>1</v>",
			"fórmula cambiada|fórmula de la celda B15|xl/worksheets/sheet2.xml|<f>\\+G15</f>|<f>+G14</f>",
			"fórmula de una fila nueva cambiada|fórmula de la celda B21|xl/worksheets/sheet2.xml|<f>\\+G21</f>|<f>+G20</f>",
			"fórmula reemplazada por su valor|fórmula de la celda B14|xl/worksheets/sheet2.xml|<f>\\+G14</f>|",
			"estilo de una celda|estilo de la celda H14|xl/worksheets/sheet2.xml|<c r=\"H14\" s=\"17\"|<c r=\"H14\" s=\"16\"",
			"alto de una fila|aspecto de la fila 12|xl/worksheets/sheet2.xml|(<row [^>]*)ht=\"17.25\"|$1ht=\"40\"",
			"ancho de una columna|sheet2.xml|xl/worksheets/sheet2.xml|width=\"37.38\"|width=\"50\"",
			"combinación menos|celdas combinadas|xl/worksheets/sheet2.xml|<mergeCell ref=\"E11:H11\"/>|",
			"alto de un nombre largo|aspecto de la fila 13|xl/worksheets/sheet2.xml|ht=\"46.5\"|ht=\"16.5\"",
			"nombre largo en una sola línea|estilo de la celda E13|xl/styles.xml|(?s)(.*)wrapText=\"1\"|$1wrapText=\"0\"",
			"nombre largo con la letra achicada|estilo de la celda E13|xl/styles.xml|(?s)(.*)wrapText=\"1\"|$1wrapText=\"1\" shrinkToFit=\"1\"",
			"varias páginas de ancho|página de ancho|xl/worksheets/sheet2.xml|fitToWidth=\"1\"|fitToWidth=\"2\"",
			"todo en una sola página|página de ancho|xl/worksheets/sheet2.xml|fitToHeight=\"0\"|fitToHeight=\"1\"",
			"sin ajustar al ancho|página de ancho|xl/worksheets/sheet2.xml|fitToPage=\"1\"|fitToPage=\"0\"",
			"escala fija|página de ancho|xl/worksheets/sheet2.xml|<pageSetup |<pageSetup scale=\"40\" ",
			"márgenes|sheet2.xml|xl/worksheets/sheet2.xml|top=\"[0-9.]+\"|top=\"0\"",
			"margen lateral|márgenes laterales|xl/worksheets/sheet2.xml|left=\"0.25\"|left=\"0.1\"",
			"encabezado sin repetir|encabezados no se repiten|xl/workbook.xml|<definedNames>.*</definedNames>|",
			"otra fila repetida|encabezados no se repiten|xl/workbook.xml|\\$12:\\$12|\\$11:\\$12",
			"columnas repetidas|encabezados no se repiten|xl/workbook.xml|('LBF_Modelo_Intermedia'!)\\$12:\\$12|$1\\$A:\\$B,$1\\$12:\\$12",
			"encabezado de otra hoja|encabezados no se repiten|xl/workbook.xml|'LBF_Modelo_Intermedia'!|'LBF_Modelo_Federados_'!",
			"encabezado sin hoja|encabezados no se repiten|xl/workbook.xml|'LBF_Modelo_Intermedia'!|",
			"encabezado y algo más|encabezados no se repiten|xl/workbook.xml|\\$12:\\$12|\\$12:\\$12,'LBF_Modelo_Federados_'!\\$1:\\$99",
			"otro nombre definido|workbook.xml|xl/workbook.xml|</definedNames>|<definedName name=\"X\">1</definedName></definedNames>",
			"orden sin centrar|estilo de la celda A24|xl/styles.xml|(?s)(.*)vertical=\"center\"|$1vertical=\"top\"",
			"corte de más|sheet2.xml|xl/worksheets/sheet2.xml|</headerFooter>|</headerFooter><rowBreaks count=\"1\" manualBreakCount=\"1\"><brk id=\"15\" max=\"16383\" man=\"1\"/></rowBreaks>",
			"orientación|sheet2.xml|xl/worksheets/sheet2.xml|orientation=\"portrait\"|orientation=\"landscape\"",
			"pie de página|sheet2.xml|xl/worksheets/sheet2.xml|Página|Hoja",
			"texto fijo borrado|contenido de la celda D25|xl/worksheets/sheet2.xml|(<c r=\"D25\"[^>]*) t=\"s\"><v>[0-9]+</v></c>|$1/>",
			"celda de más|contenido de la celda A40|xl/worksheets/sheet2.xml|<c r=\"A40\"([^>]*)/>|<c r=\"A40\"$1><v>7</v></c>",
			"Federados|sheet1.xml|xl/worksheets/sheet1.xml|width=\"[0-9.]+\"|width=\"30\"",
			"instructivo|sheet3.xml|xl/worksheets/sheet3.xml|orientation=\"portrait\"|orientation=\"landscape\"",
			"texto compartido|sharedStrings.xml|xl/sharedStrings.xml|DELEGADO/A|DELEGADO",
			"imagen de lugar|drawing2.xml|xl/drawings/drawing2.xml|<xdr:col>[0-9]+</xdr:col>|<xdr:col>9</xdr:col>",
			"estilo de la plantilla|styles.xml|xl/styles.xml|formatCode=\"mm/dd/yy\"|formatCode=\"yy\"",
			"hoja oculta|workbook.xml|xl/workbook.xml|state=\"visible\"|state=\"hidden\"",
			"otra hoja al abrir|no abre en la hoja de carga|xl/workbook.xml|activeTab=\"1\"|activeTab=\"0\"",
			"hoja de carga sin marcar|no está marcada|xl/worksheets/sheet2.xml|tabSelected=\"1\"|tabSelected=\"0\"",
			"ventana oculta|workbook.xml|xl/workbook.xml|<workbookView |<workbookView visibility=\"veryHidden\" ",
			"formato propio de Excel redefinido|formatos|xl/styles.xml|</numFmts>|<numFmt numFmtId=\"0\" formatCode=\";;;\"/></numFmts>",
			"formato de la plantilla redefinido|formatos|xl/styles.xml|</numFmts>|<numFmt numFmtId=\"165\" formatCode=\";;;\"/></numFmts>",
			"estilo agregado sin borde|cambió el estilo de la celda|xl/styles.xml|applyBorder=\"1\"([^>]*><alignment[^>]*shrinkToFit=\"1\")|applyBorder=\"0\"$1",
			"celda duplicada|fuera de orden|xl/worksheets/sheet2.xml|(<c r=\"D25\"[^>]*>[^/]*</v></c>)|$1$1",
			"celda sin referencia|fuera de orden|xl/worksheets/sheet2.xml|<c r=\"E14\"|<c",
			"celda de otra fila|fuera de orden|xl/worksheets/sheet2.xml|<c r=\"E14\"|<c r=\"E15\"",
			"fila duplicada|fuera de orden|xl/worksheets/sheet2.xml|(<row [^>]*r=\"40\"[^>]*>(?s:.*?)</row>)|$1$1",
			"fórmula de matriz|fórmula de la celda B14|xl/worksheets/sheet2.xml|<f>\\+G14</f>|<f t=\"array\" ref=\"B14:B16\">+G14</f>",
			"texto con otro formato|texto de la celda E14|xl/worksheets/sheet2.xml|<is><t[^>]*>Apellido2 Nombre</t></is>|<is><r><rPr><sz val=\"40\"/></rPr><t>Apellido2 Nombre</t></r></is>",
			"agregado dentro de una celda|contenido de la celda A40|xl/worksheets/sheet2.xml|<c r=\"A40\"([^>]*)/>|<c r=\"A40\"$1><is><t>x</t></is></c>" })
	void detieneLoQueNadieAutorizo(String caso, String motivo, String parte, String antes, String despues) throws Exception {
		var cambios = ListaNacional.cambios(NACIONAL.abrir(), NACIONAL.mapa, ListasDePrueba.conNombre(12, "Apellido1 " + ListasDePrueba.APELLIDO_LARGO, ListasDePrueba.NOMBRE_LARGO),
				ListasDePrueba.EMISION);
		byte[] libro = alterar(ListaNacional.aplicar(NACIONAL.abrir(), cambios), parte, antes, despues);
		assertThatThrownBy(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, cambios))
				.isInstanceOf(PlantillaNoCompatibleException.class).hasMessageContaining(motivo).hasMessageNotContainingAny("Apellido", "4000000");
	}

	/** APM se imprime con el papel, los márgenes y la escala de su plantilla: ninguno puede cambiar. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "<pageSetup |<pageSetup scale=\"80\" ", "left=\"0.7\"|left=\"0.25\"", "<pageSetUpPr/>|<pageSetUpPr fitToPage=\"1\"/>",
			"<brk id=\"32\"|<brk id=\"35\"", "<rowBreaks.*</rowBreaks>|" })
	void detieneUnCambioEnLaImpresionDeApm(String antes, String despues) throws Exception {
		byte[] plantilla = PlantillaAnual.APM_2026.abrir();
		var cambios = ListaApm.cambios(plantilla, PlantillaAnual.APM_2026.mapa, ListasDePrueba.lista(TipoCompetencia.APM, 25), ListasDePrueba.EMISION);
		byte[] libro = ListaNacional.aplicar(plantilla, cambios);
		assertThatCode(() -> VerificadorLista.comprobar(plantilla, libro, cambios)).doesNotThrowAnyException();
		byte[] alterado = alterar(libro, "xl/worksheets/sheet1.xml", antes, despues);
		assertThatThrownBy(() -> VerificadorLista.comprobar(plantilla, alterado, cambios)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	/** Cada corte, en su lugar y una sola vez. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "<rowBreaks.*</rowBreaks>|", "<brk id=\"71\"|<brk id=\"70\"", "(<brk [^>]*/>)|$1$1", "man=\"1\"|man=\"0\"", "max=\"16383\"|max=\"5\"",
			"<brk |<brk pt=\"1\" ", "manualBreakCount=\"1\"|manualBreakCount=\"0\"", "(<headerFooter>.*</headerFooter>)(<rowBreaks.*</rowBreaks>)|$2$1" })
	void detieneUnCorteDePaginaDistinto(String antes, String despues) throws Exception {
		var cambios = cambios(90);
		byte[] libro = ListaNacional.aplicar(NACIONAL.abrir(), cambios);
		assertThatCode(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, cambios)).doesNotThrowAnyException();
		byte[] alterado = alterar(libro, INTERMEDIA, antes, despues);
		assertThatThrownBy(() -> VerificadorLista.comprobar(NACIONAL.abrir(), alterado, cambios)).isInstanceOf(PlantillaNoCompatibleException.class)
				.hasMessageContaining("las páginas no se cortan donde corresponde");
	}

	/** También cuando el resto del libro no cambia: una plantilla futura puede abrir ya en la hoja de carga. */
	@Test
	void exigeLosEncabezadosAunqueElLibroNoCambie() throws Exception {
		var partes = LibroSintetico.abrir(NACIONAL.abrir());
		byte[] activa = alterar(ListaNacional.aplicar(NACIONAL.abrir(), cambios(3)), "xl/workbook.xml", "<definedNames>.*</definedNames>", "");
		partes.put("xl/workbook.xml", LibroSintetico.abrir(activa).get("xl/workbook.xml"));
		byte[] plantilla = LibroSintetico.zip(partes);
		var cambios = cambios(3);
		byte[] libro = alterar(ListaNacional.aplicar(plantilla, cambios), "xl/workbook.xml", "<definedNames>.*</definedNames>", "");
		assertThatThrownBy(() -> VerificadorLista.comprobar(plantilla, libro, cambios)).isInstanceOf(PlantillaNoCompatibleException.class)
				.hasMessageContaining("los encabezados no se repiten");
	}

	/** Sin declararlo, ni una fila más alta ni otra forma de imprimir. */
	@Test
	void elAltoYLaImpresionSoloCambianSiSeDeclaran() throws Exception {
		var c = ListaNacional.cambios(NACIONAL.abrir(), NACIONAL.mapa, ListasDePrueba.conNombre(3, ListasDePrueba.APELLIDO_LARGO, ListasDePrueba.NOMBRE_LARGO), ListasDePrueba.EMISION);
		byte[] libro = ListaNacional.aplicar(NACIONAL.abrir(), c);
		var sinAltos = new VerificadorLista.Cambios(c.hoja(), c.insercion(), c.agregadas(), c.valores(), c.formulas(), c.reducidas(), Map.of(), c.centradas(), c.impresion());
		var sinAjuste = new VerificadorLista.Cambios(c.hoja(), c.insercion(), c.agregadas(), c.valores(), c.formulas(), c.reducidas(), c.partidas(), c.centradas(), null);
		assertThatCode(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, c)).doesNotThrowAnyException();
		for (var otros : new VerificadorLista.Cambios[] { sinAltos, sinAjuste }) {
			assertThatThrownBy(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, otros)).isInstanceOf(PlantillaNoCompatibleException.class);
		}
	}

	/** Los cambios llevan nombres, documentos y fechas: impresos por error, no los muestran. */
	@Test
	void losCambiosNoSeImprimen() throws Exception {
		assertThat(cambios(3).toString()).doesNotContain("Apellido", "4000000", "2013");
	}

	@Test
	void detienePartesDeMasOImagenesDistintas() throws Exception {
		var cambios = cambios(3);
		var partes = LibroSintetico.abrir(ListaNacional.aplicar(NACIONAL.abrir(), cambios));
		partes.put("xl/vbaProject.bin", new byte[1]);
		byte[] conMacros = LibroSintetico.zip(partes);
		partes.remove("xl/vbaProject.bin");
		partes.get("xl/media/image2.png")[100]++;
		byte[] otraImagen = LibroSintetico.zip(partes);
		for (byte[] libro : new byte[][] { conMacros, otraImagen }) {
			assertThatThrownBy(() -> VerificadorLista.comprobar(NACIONAL.abrir(), libro, cambios)).isInstanceOf(PlantillaNoCompatibleException.class);
		}
	}

	/** Con dibujos, nombres, saltos y orden de cálculo debajo del bloque, que el modelo Nacional no tiene. */
	@ParameterizedTest
	@ValueSource(ints = { 0, 1, 26 })
	void acompanaTodoLoQueSeCorre(int agregadas) {
		byte[] libro = sintetico(agregadas);
		assertThatCode(() -> VerificadorLista.comprobar(new LibroSintetico().bytes(), libro, cambiosSinteticos(agregadas))).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "una imagen|xl/drawings/drawing1.xml|<xdr:row>13</xdr:row>|<xdr:row>9</xdr:row>",
			"orden de cálculo|xl/calcChain.xml|r=\"B12\"|r=\"D9\"", "un nombre definido|xl/workbook.xml|\\$F\\$15|\\$F\\$12",
			"un salto de página|xl/worksheets/sheet2.xml|<brk ([^>]*)id=\"13\"|<brk $1id=\"9\"",
			"celdas combinadas|xl/worksheets/sheet2.xml|<mergeCell ref=\"E10:F10\"/>|<mergeCell ref=\"D10:F10\"/>" })
	void detieneLoQueNoAcompanoALasFilas(String motivo, String parte, String antes, String despues) throws Exception {
		byte[] libro = alterar(sintetico(3), parte, antes, despues);
		assertThatThrownBy(() -> VerificadorLista.comprobar(new LibroSintetico().bytes(), libro, cambiosSinteticos(3)))
				.isInstanceOf(PlantillaNoCompatibleException.class).hasMessageContaining(motivo);
	}

	private static VerificadorLista.Cambios cambiosSinteticos(int agregadas) {
		return new VerificadorLista.Cambios(LibroSintetico.HOJA, 8, agregadas, Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), null);
	}

	private static byte[] sintetico(int agregadas) {
		var hoja = HojaXlsx.abrir(PaqueteXlsx.leer(new LibroSintetico().bytes()), LibroSintetico.HOJA);
		hoja.ampliar(5, 8, agregadas);
		// Las filas nuevas nacen sin resultado: quien las escribe lo completa.
		for (int fila = 8; fila < 8 + agregadas; fila++) {
			hoja.resultado("B" + fila, 0L);
		}
		hoja.resultado("F4", 10L);
		hoja.resultado("F" + (12 + agregadas), "A8: 4");
		hoja.activar();
		return hoja.guardar().escribir();
	}

	private static VerificadorLista.Cambios cambios(int cantidad) throws Exception {
		return ListaNacional.cambios(NACIONAL.abrir(), NACIONAL.mapa, ListasDePrueba.lista(TipoCompetencia.NACIONAL, cantidad), ListasDePrueba.EMISION);
	}

	/** Cambia la primera aparición, que tiene que existir. */
	private static byte[] alterar(byte[] libro, String parte, String antes, String despues) throws Exception {
		var partes = LibroSintetico.abrir(libro);
		String contenido = new String(partes.get(parte), StandardCharsets.UTF_8);
		var m = Pattern.compile(antes).matcher(contenido);
		assertThat(m.find()).as(antes).isTrue();
		partes.put(parte, m.replaceFirst(despues == null ? "" : despues).getBytes(StandardCharsets.UTF_8));
		return LibroSintetico.zip(partes);
	}
}
