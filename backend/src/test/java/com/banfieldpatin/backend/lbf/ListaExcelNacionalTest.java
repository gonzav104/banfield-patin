package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

class ListaExcelNacionalTest {

	private static final String HOJA = "LBF_Modelo_Intermedia";

	private static XSSFWorkbook abrir(int cantidad) throws IOException {
		return new XSSFWorkbook(new ByteArrayInputStream(
				ListaExcel.escribir(ListasDePrueba.lista(TipoCompetencia.NACIONAL, cantidad), ListasDePrueba.EMISION)));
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

	/** El año de cuatro cifras no entra en la columna: sin reducir hasta ajustar, Excel muestra ######## en lugar de la fecha. */
	private static void fechaLegible(XSSFCell celda) {
		assertThat(celda.getCellStyle().getDataFormatString()).isEqualTo("dd/mm/yyyy");
		assertThat(celda.getCellStyle().getShrinkToFit()).isTrue();
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 3, 8, 9, 12, 30 })
	void unaSolaListaEnIntermediaConLaFormulaDeLicencia(int cantidad) throws Exception {
		int extra = Math.max(0, cantidad - 8);
		try (var libro = abrir(cantidad)) {
			assertThat(celda(libro, "E6").getLocalDateTimeCellValue().toLocalDate()).isEqualTo(ListasDePrueba.EMISION);
			assertThat(texto(libro, "E7")).isEqualTo("Club de Prueba");
			assertThat(texto(libro, "E8")).isEqualTo("Copa - 15/12/2026");
			assertThat(texto(libro, "E9")).isEqualTo("Liga de Prueba");
			assertThat(texto(libro, "E10")).isEqualTo("PATIN   CARRERA");
			for (int i = 1; i <= cantidad; i++) {
				int fila = 12 + i;
				assertThat(celda(libro, "A" + fila).getNumericCellValue()).isEqualTo(i);
				// Con dos cifras tampoco entra en su columna; con una, queda el estilo de la plantilla.
				assertThat(celda(libro, "A" + fila).getCellStyle().getShrinkToFit()).isEqualTo(i > 9);
				assertThat(celda(libro, "B" + fila).getCellType()).isEqualTo(CellType.FORMULA);
				assertThat(celda(libro, "B" + fila).getCellFormula()).isEqualTo("+G" + fila);
				assertThat(celda(libro, "B" + fila).getNumericCellValue()).isEqualTo(40000000 + i);
				assertThat(celda(libro, "C" + fila).getNumericCellValue()).isEqualTo(100 + i);
				assertThat(texto(libro, "D" + fila)).isEmpty();
				assertThat(texto(libro, "E" + fila)).isEqualTo("Apellido" + i + " Nombre");
				assertThat(celda(libro, "F" + fila).getLocalDateTimeCellValue().toLocalDate())
						.isEqualTo(LocalDate.of(2013, 1, 1).plusDays(i));
				fechaLegible(celda(libro, "F" + fila));
				assertThat(celda(libro, "G" + fila).getNumericCellValue()).isEqualTo(40000000 + i);
				assertThat(texto(libro, "H" + fila)).isEqualTo("Cuarta Damas Transicion");
			}
			int tecnico = 21 + extra;
			fechaLegible(celda(libro, "F" + tecnico));
			fechaLegible(celda(libro, "F" + (tecnico + 1)));
			assertThat(texto(libro, "D" + tecnico)).isEqualTo("TECNICO/A");
			assertThat(texto(libro, "E" + tecnico)).isEqualTo("Entrena Elsa");
			assertThat(texto(libro, "D" + (tecnico + 1))).isEqualTo("DELEGADO/A");
			assertThat(texto(libro, "E" + (tecnico + 1))).isEqualTo("Delega Dora");
			assertThat(celda(libro, "F" + tecnico).getLocalDateTimeCellValue().toLocalDate())
					.isEqualTo(LocalDate.of(1980, 2, 3));
			assertThat(celda(libro, "F" + (tecnico + 1)).getLocalDateTimeCellValue().toLocalDate())
					.isEqualTo(LocalDate.of(1981, 4, 5));
			assertThat(celda(libro, "G" + tecnico).getNumericCellValue()).isEqualTo(20000001);
			assertThat(celda(libro, "G" + (tecnico + 1)).getNumericCellValue()).isEqualTo(20000002);
			assertThat(texto(libro, "E11")).isEmpty();
			assertThat(celda(libro, "B" + (tecnico + 1)).getCellFormula()).isEqualTo("+G" + (tecnico + 1));
			assertThat(texto(libro, "D" + (30 + extra))).isEqualTo("SECRETARIO/A FEDERACION/ASOCIACION");
			assertThat(texto(libro, "B" + (32 + extra))).startsWith("CERTIFICACION MEDICA");
			assertThat(libro.getSheet(HOJA).getMergedRegions()).hasSize(16);
			assertThat(libro.getSheetName(libro.getActiveSheetIndex())).isEqualTo(HOJA);
			assertThat(libro.getNumberOfSheets()).isEqualTo(3);
			assertThat(libro.getAllPictures()).hasSizeGreaterThanOrEqualTo(2);
			// La hoja de Federados queda sin participantes.
			var federados = libro.getSheet("LBF_Modelo_Federados_").getRow(12).getCell(4);
			assertThat(federados == null ? "" : federados.toString()).isEmpty();
		}
	}

	/** El nombre largo se parte en líneas y su fila crece; la letra no se achica y las demás filas quedan como en la plantilla. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 8, 12, 30 })
	void unNombreLargoSeVeCompletoSinAchicarLaLetra(int cantidad) throws Exception {
		var lista = ListasDePrueba.conNombre(cantidad, ListasDePrueba.APELLIDO_LARGO, ListasDePrueba.NOMBRE_LARGO);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			int delegado = 22 + Math.max(0, cantidad - 8);
			for (int fila = 13; fila <= delegado; fila++) {
				boolean largo = fila == 13 || fila == 12 + cantidad || fila == delegado;
				var estilo = celda(libro, "E" + fila).getCellStyle();
				assertThat(libro.getSheet(HOJA).getRow(fila - 1).getHeightInPoints()).as("fila %s", fila).isEqualTo(largo ? 46.5f : 16.5f);
				assertThat(estilo.getWrapText()).as("fila %s", fila).isEqualTo(largo);
				assertThat(estilo.getShrinkToFit()).isFalse();
				assertThat(estilo.getFont().getFontHeightInPoints()).isEqualTo((short) 12);
				if (largo) {
					assertThat(texto(libro, "E" + fila)).isEqualTo(ListasDePrueba.APELLIDO_LARGO + " " + ListasDePrueba.NOMBRE_LARGO);
				}
			}
		}
	}

	@Test
	void elNombreMasLargoQueAdmiteUnaFichaTambienEntra() throws Exception {
		assertThat(ListasDePrueba.CIEN).hasSize(100);
		var lista = ListasDePrueba.conNombre(1, ListasDePrueba.CIEN, ListasDePrueba.CIEN);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			assertThat(libro.getSheet(HOJA).getRow(12).getHeightInPoints()).as("ocho líneas en Excel").isEqualTo(121.5f);
		}
	}

	/** Un salto de línea o un espacio de más, que la ficha admite, no agranda la fila ni ensucia la lista. */
	@Test
	void losEspaciosYSaltosDelNombreSeUnifican() throws Exception {
		var lista = ListasDePrueba.conNombre(1, " Prueba\r\n\tde  la Muestra", "Ana\n".repeat(3));
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			assertThat(texto(libro, "E13")).isEqualTo("Prueba de la Muestra Ana Ana Ana");
			assertThat(libro.getSheet(HOJA).getRow(12).getHeightInPoints()).isEqualTo(16.5f);
		}
	}

	/** Excel no admite filas de más de 409,5 puntos: ni el peor nombre posible se acerca. */
	@ParameterizedTest
	@ValueSource(strings = { "W", "한", "漢" })
	void ningunNombrePosibleSuperaElAltoMaximoDeExcel(String letra) throws Exception {
		var lista = ListasDePrueba.conNombre(1, letra.repeat(100), letra.repeat(100));
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			assertThat(libro.getSheet(HOJA).getRow(12).getHeightInPoints()).isBetween(151.5f, 226.5f);
		}
	}

	/** El cálculo de líneas supone este ancho y esta letra: otra plantilla obliga a revisarlo. */
	@Test
	void laColumnaDeNombresEsLaQueSeMidio() throws Exception {
		try (var plantilla = new XSSFWorkbook(new ByteArrayInputStream(PlantillaAnual.NACIONAL_2026.abrir()))) {
			var hoja = plantilla.getSheet(HOJA);
			assertThat(hoja.getColumnWidth(4)).isEqualTo((int) Math.round(37.38 * 256));
			for (int fila = 13; fila <= 22; fila++) {
				var letra = celda(plantilla, "E" + fila).getCellStyle().getFont();
				assertThat(letra.getFontName()).isEqualTo("Arial");
				assertThat(letra.getFontHeightInPoints()).isEqualTo((short) 12);
				assertThat(hoja.getRow(fila - 1).getHeightInPoints()).isEqualTo(16.5f);
			}
		}
	}

	/** En una fila alta el resto de los datos va centrado: el orden también. En las demás queda como en la plantilla. */
	@Test
	void elOrdenSeCentraEnLasFilasAltas() throws Exception {
		var lista = ListasDePrueba.conNombre(12, ListasDePrueba.APELLIDO_LARGO, ListasDePrueba.NOMBRE_LARGO);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			for (int orden = 1; orden <= 12; orden++) {
				var estilo = celda(libro, "A" + (12 + orden)).getCellStyle();
				assertThat(estilo.getVerticalAlignment()).as("orden %s", orden)
						.isEqualTo(orden == 1 || orden == 12 ? VerticalAlignment.CENTER : VerticalAlignment.BOTTOM);
				assertThat(estilo.getShrinkToFit()).isEqualTo(orden > 9);
			}
		}
	}

	/** Con márgenes laterales más angostos la letra impresa crece; los demás márgenes son los de la plantilla. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 90 })
	void losMargenesLateralesSonAngostosYLosEncabezadosSeRepiten(int cantidad) throws Exception {
		try (var libro = abrir(cantidad); var plantilla = new XSSFWorkbook(new ByteArrayInputStream(PlantillaAnual.NACIONAL_2026.abrir()))) {
			var hoja = libro.getSheet(HOJA);
			for (PageMargin margen : PageMargin.values()) {
				boolean lateral = margen == PageMargin.LEFT || margen == PageMargin.RIGHT;
				assertThat(hoja.getMargin(margen)).as("%s", margen).isEqualTo(lateral ? 0.25 : plantilla.getSheet(HOJA).getMargin(margen));
			}
			assertThat(hoja.getRepeatingRows().formatAsString()).isEqualTo("12:12");
			assertThat(hoja.getRepeatingColumns()).isNull();
			assertThat(libro.getSheet("LBF_Modelo_Federados_").getRepeatingRows()).isNull();
		}
	}

	/**
	 * Suma los altos reales de cada página: ninguna se pasa de lo que entra y la última lleva las firmas y la certificación junto con los
	 * responsables y al menos tres deportistas.
	 */
	@ParameterizedTest
	@CsvSource({ "3,false,1", "30,false,1", "48,false,1", "49,false,2", "50,false,2", "57,false,2", "58,false,2", "59,false,2", "60,false,2", "90,false,2",
			"117,false,2", "118,false,3", "119,false,3", "200,false,4", "3,true,1", "16,true,1", "17,true,2", "20,true,2", "21,true,2", "30,true,2", "90,true,5" })
	void laCertificacionNoQuedaSola(int cantidad, boolean largos, int paginas) throws Exception {
		var lista = largos ? ListasDePrueba.todosLargos(cantidad) : ListasDePrueba.lista(TipoCompetencia.NACIONAL, cantidad);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			var hoja = libro.getSheet(HOJA);
			int delegado = 14 + Math.max(8, cantidad);
			int certificacion = delegado + 11;
			assertThat(texto(libro, "D" + delegado)).isEqualTo("DELEGADO/A");
			assertThat(texto(libro, "B" + certificacion)).startsWith("PSIQUICAMENTE");
			// POI numera desde 0 la fila que queda arriba del corte.
			int[] cortes = hoja.getRowBreaks();
			assertThat(cortes).hasSize(paginas - 1);
			int desde = 1;
			for (int i = 0; i <= cortes.length; i++) {
				int hasta = i < cortes.length ? cortes[i] + 1 : certificacion;
				double alto = i == 0 ? 0 : hoja.getRow(11).getHeightInPoints();
				for (int fila = desde; fila <= hasta; fila++) {
					alto += hoja.getRow(fila - 1).getHeightInPoints();
				}
				assertThat(alto).as("página %s", i + 1).isLessThanOrEqualTo(1150);
				desde = i < cortes.length ? hasta + 1 : desde;
			}
			assertThat(desde).as("primera fila de la última página").isLessThanOrEqualTo(delegado - 4);
		}
	}

	/** Con menos de ocho quedan renglones vacíos antes de los responsables: no cuentan como deportistas. */
	@ParameterizedTest
	@ValueSource(ints = { 5, 6, 7 })
	void losRenglonesVaciosNoCuentanComoDeportistas(int cantidad) throws Exception {
		var lista = ListasDePrueba.todos(cantidad, ListasDePrueba.CIEN, ListasDePrueba.CIEN);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			assertThat(libro.getSheet(HOJA).getRowBreaks()).hasSize(1);
			int primera = libro.getSheet(HOJA).getRowBreaks()[0] + 2;
			assertThat(12 + cantidad - primera + 1).as("deportistas en la última página").isGreaterThanOrEqualTo(3);
		}
	}

	/** Una página de ancho y las que hagan falta de alto, solo en la hoja de carga. */
	@ParameterizedTest
	@ValueSource(ints = { 3, 30 })
	void seImprimeEnUnaPaginaDeAncho(int cantidad) throws Exception {
		try (var libro = abrir(cantidad)) {
			var hoja = libro.getSheet(HOJA);
			assertThat(hoja.getFitToPage()).isTrue();
			assertThat(hoja.getPrintSetup().getFitWidth()).isEqualTo((short) 1);
			assertThat(hoja.getPrintSetup().getFitHeight()).isZero();
			assertThat(libro.getSheet("LBF_Modelo_Federados_").getFitToPage()).isFalse();
		}
	}

	@Test
	void laCategoriaDeCabeceraSoloSeEscribeSiSeCargo() throws Exception {
		var base = ListasDePrueba.lista(TipoCompetencia.NACIONAL, 1);
		var lista = new com.banfieldpatin.backend.lbf.dto.VistaPreviaLista(base.competenciaId(), base.formato(), 2026,
				base.institucion(), base.evento(), base.fechaEvento(), base.organizador(), "Escalafón A",
				base.responsables(), base.participantes(), base.faltantes(), true, "r");
		try (var libro = new XSSFWorkbook(
				new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)))) {
			assertThat(texto(libro, "E11")).isEqualTo("Escalafón A");
		}
	}

	@Test
	void treintaDeportistasEnMenosDeCincoSegundos() throws Exception {
		var lista = ListasDePrueba.lista(TipoCompetencia.NACIONAL, 30);
		long inicio = System.nanoTime();
		ListaExcel.escribir(lista, ListasDePrueba.EMISION);
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(5));
	}
}
