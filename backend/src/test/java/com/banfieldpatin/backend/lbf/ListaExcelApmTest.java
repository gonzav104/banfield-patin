package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

/** La lista APM sobre la plantilla oficial de 2026: 25 lugares para deportistas, en las filas 11 a 35, y tres para los responsables. */
class ListaExcelApmTest {

	private static final String HOJA = "LBF APM 2026";
	private static final double LINEA = 12.75;
	/** Lo que ocupa cada renglón al imprimir. */
	private static final double RENGLON = 14;

	private static byte[] escribir(VistaPreviaLista lista) throws IOException {
		return ListaExcel.escribir(lista, ListasDePrueba.EMISION);
	}

	private static XSSFWorkbook abrir(VistaPreviaLista lista) throws IOException {
		return new XSSFWorkbook(new ByteArrayInputStream(escribir(lista)));
	}

	private static VistaPreviaLista lista(int cantidad) {
		return ListasDePrueba.lista(TipoCompetencia.APM, cantidad);
	}

	private static VistaPreviaLista con(VistaPreviaLista base, String institucion, String organizador, List<ParticipanteLista> participantes) {
		return new VistaPreviaLista(base.competenciaId(), base.formato(), 2026, institucion, base.evento(), base.fechaEvento(), organizador, null,
				base.responsables(), participantes, List.of(), true, "r");
	}

	private static XSSFCell celda(XSSFWorkbook libro, String referencia) {
		var r = new CellReference(referencia);
		var fila = libro.getSheet(HOJA).getRow(r.getRow());
		return fila == null ? null : fila.getCell(r.getCol());
	}

	private static String texto(XSSFWorkbook libro, String referencia) {
		var celda = celda(libro, referencia);
		return celda == null ? "" : celda.toString();
	}

	private static void esFecha(XSSFCell celda, LocalDate fecha) {
		assertThat(celda.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(fecha);
		assertThat(celda.getCellStyle().getDataFormatString()).isEqualTo("dd/mm/yyyy");
	}

	private static double alto(XSSFSheet hoja, int fila) {
		return hoja.getRow(fila - 1).getHeightInPoints();
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 3, 10, 12, 25, 26, 30 })
	void escribeCadaDatoEnSuCeldaYDesplazaLoQueSigue(int cantidad) throws Exception {
		int extra = Math.max(0, cantidad - 25);
		try (var libro = abrir(lista(cantidad))) {
			esFecha(celda(libro, "D6"), ListasDePrueba.EMISION);
			assertThat(texto(libro, "D7")).isEqualTo("Copa - 15/12/2026");
			assertThat(texto(libro, "D8")).isEqualTo("Liga de Prueba");
			for (int i = 1; i <= cantidad; i++) {
				int fila = 10 + i;
				assertThat(celda(libro, "A" + fila).getNumericCellValue()).isEqualTo(i);
				assertThat(texto(libro, "B" + fila)).as("licencia").isEmpty();
				assertThat(celda(libro, "C" + fila).getNumericCellValue()).isEqualTo(100 + i);
				assertThat(texto(libro, "D" + fila)).isEqualTo("Apellido" + i + " Nombre");
				assertThat(texto(libro, "E" + fila)).isEqualTo("CDT");
				assertThat(texto(libro, "F" + fila)).isEqualTo("Club de Prueba");
				esFecha(celda(libro, "G" + fila), LocalDate.of(2013, 1, 1).plusDays(i));
				assertThat(celda(libro, "H" + fila).getNumericCellValue()).isEqualTo(40000000 + i);
			}
			for (int fila = 11 + cantidad; fila <= 35; fila++) {
				for (String columna : "A B C D E F G H".split(" ")) {
					assertThat(texto(libro, columna + fila)).as(columna + fila).isEmpty();
				}
			}
			assertThat(texto(libro, "C" + (40 + extra))).isEqualTo("FIRMA");
			assertThat(texto(libro, "G" + (41 + extra))).isEqualTo("PRESIDENTE/A CLUB");
			assertThat(texto(libro, "B" + (43 + extra))).startsWith("CERTIFICACION MEDICA");
			assertThat(libro.getSheet(HOJA).getMergedRegions()).hasSize(11)
					.anyMatch(m -> m.formatAsString().equals("D" + (40 + extra) + ":E" + (40 + extra)));
		}
	}

	/** Solo entrenador y delegado. El rótulo del subdelegado queda, sin datos. */
	@ParameterizedTest
	@CsvSource({ "3,36", "25,36", "30,41" })
	void losResponsablesVanAlFinalDeLaTabla(int cantidad, int primera) throws Exception {
		try (var libro = abrir(lista(cantidad))) {
			assertThat(texto(libro, "D" + primera)).isEqualTo("Delega Dora");
			assertThat(texto(libro, "E" + primera)).isEqualTo("DELEG");
			esFecha(celda(libro, "G" + primera), LocalDate.of(1981, 4, 5));
			assertThat(celda(libro, "H" + primera).getNumericCellValue()).isEqualTo(20000002);
			assertThat(texto(libro, "E" + (primera + 1))).isEqualTo("SUB DELEG");
			for (String columna : "A B C D F G H".split(" ")) {
				assertThat(texto(libro, columna + (primera + 1))).as(columna).isEmpty();
			}
			assertThat(texto(libro, "D" + (primera + 2))).isEqualTo("Entrena Elsa");
			assertThat(texto(libro, "E" + (primera + 2))).isEqualTo("TECN");
			esFecha(celda(libro, "G" + (primera + 2)), LocalDate.of(1980, 2, 3));
			assertThat(celda(libro, "H" + (primera + 2)).getNumericCellValue()).isEqualTo(20000001);
			for (int fila : new int[] { primera, primera + 2 }) {
				for (String columna : "A B C F".split(" ")) {
					assertThat(texto(libro, columna + fila)).as(columna + fila).isEmpty();
				}
			}
		}
	}

	/** La plantilla trae formato de fecha en el DNI de las dos últimas filas y separador de miles en otras: Excel mostraría numerales. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 25, 30 })
	void cadaNumeroSeVeComoSeEscribio(int cantidad) throws Exception {
		try (var libro = abrir(lista(cantidad))) {
			var visible = new DataFormatter(Locale.ROOT);
			for (int i = 1; i <= cantidad; i++) {
				assertThat(visible.formatCellValue(celda(libro, "H" + (10 + i)))).isEqualTo("" + (40000000 + i));
				assertThat(visible.formatCellValue(celda(libro, "C" + (10 + i)))).isEqualTo("" + (100 + i));
				assertThat(visible.formatCellValue(celda(libro, "A" + (10 + i)))).isEqualTo("" + i);
			}
			int delegado = 36 + Math.max(0, cantidad - 25);
			assertThat(visible.formatCellValue(celda(libro, "H" + delegado))).isEqualTo("20000002");
			assertThat(visible.formatCellValue(celda(libro, "H" + (delegado + 2)))).isEqualTo("20000001");
		}
	}

	/** La hoja oculta, el logo y todo lo que no se escribe salen con los mismos bytes. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 30 })
	void conservaLaHojaOcultaLasFormulasYElLogo(int cantidad) throws Exception {
		var original = LibroSintetico.abrir(PlantillaAnual.APM_2026.abrir());
		byte[] libro = escribir(lista(cantidad));
		var partes = LibroSintetico.abrir(libro);
		assertThat(partes.keySet()).isEqualTo(original.keySet());
		assertThat(original.keySet().stream().filter(p -> !Arrays.equals(original.get(p), partes.get(p))))
				.containsExactlyInAnyOrder("xl/worksheets/sheet1.xml", "xl/styles.xml", "xl/workbook.xml");
		try (var abierto = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
			assertThat(abierto.isSheetHidden(abierto.getSheetIndex("Hoja1"))).isTrue();
			int formulas = 0;
			for (var fila : abierto.getSheet("Hoja1")) {
				for (var celda : fila) {
					formulas += celda.getCellType() == CellType.FORMULA ? 1 : 0;
				}
			}
			assertThat(formulas).isEqualTo(90);
		}
	}

	/** Papel, márgenes y escala, los de la plantilla. Los títulos se repiten y el pie no se separa de los responsables. */
	@ParameterizedTest
	@CsvSource({ "3,1", "10,1", "12,1", "25,1", "26,1", "30,1", "60,2" })
	void repiteLosTitulosYNoSeparaLosResponsablesDeLasFirmas(int cantidad, int cortes) throws Exception {
		try (var libro = abrir(lista(cantidad)); var plantilla = new XSSFWorkbook(new ByteArrayInputStream(PlantillaAnual.APM_2026.abrir()))) {
			var hoja = libro.getSheet(HOJA);
			var pagina = hoja.getCTWorksheet().getPageSetup();
			assertThat(hoja.getRepeatingRows().formatAsString()).isEqualTo("9:9");
			assertThat(hoja.getFitToPage()).isFalse();
			assertThat(hoja.getPrintSetup().getLandscape()).isTrue();
			assertThat(pagina.isSetPaperSize() || pagina.isSetScale() || pagina.isSetFitToWidth() || pagina.isSetFitToHeight()).isFalse();
			for (var margen : PageMargin.values()) {
				assertThat(hoja.getMargin(margen)).as("%s", margen).isEqualTo(plantilla.getSheet(HOJA).getMargin(margen));
			}
			assertThat(hoja.getRowBreaks()).hasSize(cortes);
			int delegado = 36 + Math.max(0, cantidad - 25);
			// El índice del corte, desde 0, es la última fila de la página.
			int ultimaPagina = hoja.getRowBreaks()[cortes - 1] + 2;
			assertThat(ultimaPagina).isLessThanOrEqualTo(delegado);
			if (cantidad >= 25) {
				assertThat(delegado - ultimaPagina).as("deportistas junto a las firmas").isGreaterThanOrEqualTo(3);
			}
		}
	}

	/** Las filas agregadas copian una interior y la última sigue siendo la de la plantilla. */
	@Test
	void lasFilasAgregadasCopianUnaInterior() throws Exception {
		try (var libro = abrir(lista(30))) {
			var hoja = libro.getSheet(HOJA);
			for (int fila = 35; fila <= 39; fila++) {
				assertThat(celda(libro, "D" + fila).getCellStyle()).isEqualTo(celda(libro, "D34").getCellStyle());
				assertThat(alto(hoja, fila)).isEqualTo(LINEA);
			}
			assertThat(celda(libro, "A20").getCellStyle().getShrinkToFit()).as("dos cifras en la columna angosta").isTrue();
		}
	}

	/** El nombre se parte en renglones con su letra de siempre, y el alto alcanza. */
	@Test
	void unNombreLargoOcupaLosRenglonesQueNecesita() throws Exception {
		var base = ListasDePrueba.conNombre(12, ListasDePrueba.APELLIDO_LARGO, ListasDePrueba.NOMBRE_LARGO);
		var lista = new VistaPreviaLista(base.competenciaId(), TipoCompetencia.APM, 2026, "Club de Prueba", base.evento(), base.fechaEvento(),
				base.organizador(), null, base.responsables(), base.participantes(), List.of(), true, "r");
		try (var libro = abrir(lista)) {
			var hoja = libro.getSheet(HOJA);
			for (int fila : new int[] { 11, 22, 36 }) {
				assertThat(texto(libro, "D" + fila)).isEqualTo(ListasDePrueba.APELLIDO_LARGO + " " + ListasDePrueba.NOMBRE_LARGO);
				assertThat(celda(libro, "D" + fila).getCellStyle().getWrapText()).isTrue();
				assertThat(alto(hoja, fila)).as("fila " + fila).isGreaterThanOrEqualTo(3 * RENGLON);
				for (String columna : "A C D E F G H".split(" ")) {
					assertThat(celda(libro, columna + fila).getCellStyle().getVerticalAlignment()).as(columna + fila).isEqualTo(VerticalAlignment.CENTER);
				}
			}
			assertThat(alto(hoja, 12)).isEqualTo(LINEA);
		}
	}

	@Test
	void unClubLargoSeAchicaUnPocoOSeParte() throws Exception {
		try (var libro = abrir(con(lista(2), "Banfield San Pedro", "Liga", lista(2).participantes()))) {
			assertThat(celda(libro, "F11").getCellStyle().getShrinkToFit()).isTrue();
			assertThat(alto(libro.getSheet(HOJA), 11)).isEqualTo(LINEA);
		}
		try (var libro = abrir(con(lista(2), "Club Atlético de Prueba y Simulacro Deportivo", "Liga", lista(2).participantes()))) {
			assertThat(celda(libro, "F11").getCellStyle().getWrapText()).isTrue();
			assertThat(alto(libro.getSheet(HOJA), 11)).isGreaterThanOrEqualTo(4 * RENGLON);
			assertThat(alto(libro.getSheet(HOJA), 13)).isEqualTo(LINEA);
		}
	}

	@Test
	void unOrganizadorLargoSeAchicaHastaEntrar() throws Exception {
		try (var libro = abrir(con(lista(1), "Club", "Asociación Sintética de Prueba ".repeat(5).strip(), lista(1).participantes()))) {
			assertThat(celda(libro, "D8").getCellStyle().getShrinkToFit()).isTrue();
			assertThat(celda(libro, "D7").getCellStyle().getShrinkToFit()).isFalse();
		}
	}

	@Test
	void todosConNombresLargosTambienSeEntregan() {
		var base = ListasDePrueba.todosLargos(60);
		var lista = new VistaPreviaLista(base.competenciaId(), TipoCompetencia.APM, 2026, "Club", base.evento(), base.fechaEvento(), base.organizador(), null,
				base.responsables(), base.participantes(), List.of(), true, "r");
		assertThatCode(() -> escribir(lista)).doesNotThrowAnyException();
	}

	@Test
	void treintaDeportistasEnMenosDeCincoSegundos() throws Exception {
		long inicio = System.nanoTime();
		escribir(lista(30));
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(5));
	}

	@Test
	void unTextoQuePareceFormulaQuedaComoTexto() throws Exception {
		try (var libro = abrir(con(lista(1), "Club", "=HYPERLINK(\"x\")", lista(1).participantes()))) {
			assertThat(celda(libro, "D8").getCellType()).isEqualTo(CellType.STRING);
			assertThat(celda(libro, "D8").getStringCellValue()).isEqualTo("=HYPERLINK(\"x\")");
		}
	}

	@Test
	void noEscribeUnaListaConFaltantes() {
		var base = lista(1);
		var incompleta = new VistaPreviaLista(base.competenciaId(), base.formato(), 2026, null, base.evento(), base.fechaEvento(), null, null,
				base.responsables(), base.participantes(), List.of(), false, "r");
		assertThatThrownBy(() -> escribir(incompleta)).isInstanceOf(IllegalArgumentException.class);
	}
}
