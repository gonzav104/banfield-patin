package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** La lista se completa según el mapa de cada plantilla y las páginas se cortan según sus medidas. */
class ListaNacionalTest {

	private static final int FILAS = 4;
	private static final int COLUMNAS = 2;
	/** Filas entre el final de la tabla y la firma. */
	private static final int FIRMA = 3;

	private static MapaPlantilla mapa(byte[] plantilla) {
		var revision = ValidadorPlantilla.revisar(plantilla, TipoCompetencia.NACIONAL);
		assertThat(revision.rechazos()).isEmpty();
		return revision.mapa();
	}

	private static MedidasHoja medidas(byte[] plantilla) {
		return MedidasHoja.ajustada(plantilla, mapa(plantilla));
	}

	/** La copia de 2026 y la misma plantilla cargada por ADMIN dan la misma lista. */
	@Test
	void laCopiaDe2026TieneElMapaQueDetectaElValidador() throws Exception {
		assertThat(PlantillaAnual.NACIONAL_2026.mapa).isEqualTo(mapa(PlantillaAnual.NACIONAL_2026.abrir()));
	}

	/** Comprobadas con Excel 16 al aprobar la impresión de A2. */
	@Test
	void lasMedidasDe2026SonLasAprobadas() throws Exception {
		assertThat(MedidasHoja.ajustada(PlantillaAnual.NACIONAL_2026.abrir(), PlantillaAnual.NACIONAL_2026.mapa))
				.isEqualTo(new MedidasHoja(173.25, 17.25, Collections.nCopies(10, 16.5), 135.75, 1150));
	}

	/** Rótulos corridos, otra capacidad y los responsables en cualquier orden. */
	@ParameterizedTest
	@CsvSource({ "3, false", "3, true", "5, false", "14, false", "14, true", "60, true" })
	void completaUnaPlantillaConOtraUbicacion(int cantidad, boolean delegadoPrimero) throws Exception {
		int capacidad = 5;
		byte[] plantilla = new PlantillaSintetica(FILAS, COLUMNAS, capacidad).bytes((hoja, libro) -> {
			if (delegadoPrimero) {
				celda(hoja, 13 + capacidad, 4).setCellValue("DELEGADO/A");
				celda(hoja, 14 + capacidad, 4).setCellValue("TECNICO/A");
			}
		});
		byte[] bytes = ListaExcel.escribir(plantilla, mapa(plantilla), ListasDePrueba.lista(TipoCompetencia.NACIONAL, cantidad), ListasDePrueba.EMISION);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			var hoja = libro.getSheet(PlantillaSintetica.HOJA);
			assertThat(celda(hoja, 6, 5).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(ListasDePrueba.EMISION);
			assertThat(celda(hoja, 7, 5).getStringCellValue()).isEqualTo("Club de Prueba");
			assertThat(celda(hoja, 8, 5).getStringCellValue()).isEqualTo("Copa - 15/12/2026");
			assertThat(celda(hoja, 9, 5).getStringCellValue()).isEqualTo("Liga de Prueba");
			for (int i = 1; i <= cantidad; i++) {
				assertThat(celda(hoja, 12 + i, 1).getNumericCellValue()).isEqualTo(i);
				assertThat(celda(hoja, 12 + i, 2).getCellFormula()).isEqualTo("+" + celda(hoja, 12 + i, 7).getReference());
				assertThat(celda(hoja, 12 + i, 3).getNumericCellValue()).isEqualTo(100 + i);
				assertThat(celda(hoja, 12 + i, 4).getStringCellValue()).isEmpty();
				assertThat(celda(hoja, 12 + i, 5).getStringCellValue()).isEqualTo("Apellido" + i + " Nombre");
				assertThat(celda(hoja, 12 + i, 7).getNumericCellValue()).isEqualTo(40000000 + i);
				assertThat(celda(hoja, 12 + i, 8).getStringCellValue()).isEqualTo("Cuarta Damas Transicion");
			}
			int primero = 13 + Math.max(capacidad, cantidad);
			int tecnico = delegadoPrimero ? primero + 1 : primero;
			int delegado = delegadoPrimero ? primero : primero + 1;
			assertThat(celda(hoja, tecnico, 4).getStringCellValue()).isEqualTo("TECNICO/A");
			assertThat(celda(hoja, tecnico, 5).getStringCellValue()).isEqualTo("Entrena Elsa");
			assertThat(celda(hoja, tecnico, 7).getNumericCellValue()).isEqualTo(20000001);
			assertThat(celda(hoja, delegado, 4).getStringCellValue()).isEqualTo("DELEGADO/A");
			assertThat(celda(hoja, delegado, 5).getStringCellValue()).isEqualTo("Delega Dora");
			assertThat(celda(hoja, delegado, 7).getNumericCellValue()).isEqualTo(20000002);
			assertThat(celda(hoja, primero + 4, 4).getStringCellValue()).isEqualTo("FIRMA");
			assertThat(hoja.getRepeatingRows().formatAsString()).isEqualTo((12 + FILAS) + ":" + (12 + FILAS));
		}
	}

	/** Cada plantilla se mide: ninguna usa los altos ni el papel de 2026. */
	@Test
	void midaLoQueTraeCadaPlantilla() {
		var base = medidas(sintetica(hoja -> { }));
		assertThat(medidas(sintetica(hoja -> celda(hoja, 1, 1).getRow().setHeightInPoints(100))).encabezado()).isGreaterThan(base.encabezado() + 80);
		assertThat(medidas(sintetica(hoja -> celda(hoja, 12, 5).getRow().setHeightInPoints(40))).titulos()).isEqualTo(40);
		var alta = medidas(sintetica(hoja -> celda(hoja, 14, 5).getRow().setHeightInPoints(30)));
		assertThat(alta.filas().get(1)).isEqualTo(30);
		assertThat(alta.filas().get(0)).isEqualTo(base.filas().get(0));
		// Lo que se imprime debajo de la tabla: un texto, un recuadro vacío o una imagen.
		assertThat(medidas(sintetica(hoja -> celda(hoja, 40, 5).setCellValue("FIRMA"))).pie()).isGreaterThan(base.pie() + 200);
		assertThat(medidas(sintetica(hoja -> {
			var estilo = hoja.getWorkbook().createCellStyle();
			estilo.setBorderBottom(BorderStyle.THIN);
			celda(hoja, 40, 5).setCellStyle(estilo);
		})).pie()).isGreaterThan(base.pie() + 200);
	}

	/** Lo que quedó fuera del área de impresión no se imprime: no ocupa lugar ni impide usar la plantilla. */
	@Test
	void loQueNoSeImprimeNoCuenta() {
		Consumer<XSSFSheet> firma = hoja -> celda(hoja, 40, 5).setCellValue("FIRMA");
		Consumer<XSSFSheet> resto = hoja -> celda(hoja, 200, 5).setCellValue("NOTA");
		double hastaLaFirma = medidas(sintetica(firma)).pie();
		assertThat(medidas(sintetica(hoja -> {
			firma.accept(hoja);
			resto.accept(hoja);
			int ultima = celda(hoja, 40, 5).getRowIndex() + 1;
			hoja.getWorkbook().setPrintArea(hoja.getWorkbook().getSheetIndex(hoja), "$A$1:$Z$" + ultima);
		})).pie()).isEqualTo(hastaLaFirma);
		// Un área por columnas enteras no deja ninguna fila afuera.
		assertThat(medidas(sintetica(hoja -> {
			firma.accept(hoja);
			hoja.getWorkbook().setPrintArea(hoja.getWorkbook().getSheetIndex(hoja), "$A:$Z");
		})).pie()).isEqualTo(hastaLaFirma);
	}

	/** Al agregar filas el área crece con la tabla: ningún deportista queda sin imprimir. */
	@Test
	void elAreaDeImpresionCreceConLaTabla() throws Exception {
		byte[] plantilla = sintetica(hoja -> {
			int ultima = mapa(sintetica(h -> { })).finDeTabla() + FIRMA;
			hoja.getWorkbook().setPrintArea(hoja.getWorkbook().getSheetIndex(hoja), "$A$1:$Z$" + ultima);
		});
		var mapa = mapa(plantilla);
		byte[] bytes = ListaExcel.escribir(plantilla, mapa, ListasDePrueba.lista(TipoCompetencia.NACIONAL, 40), ListasDePrueba.EMISION);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			assertThat(libro.getPrintArea(libro.getSheetIndex(mapa.hoja()))).endsWith("$A$1:$Z$" + (mapa.finDeTabla() + FIRMA + 40 - mapa.capacidad()));
		}
	}

	/** El papel, su orientación y sus márgenes definen cuánto entra. */
	@Test
	void elPapelDefineCuantoEntra() {
		double a4 = medidas(sintetica(hoja -> { })).util();
		double carta = medidas(sintetica(hoja -> hoja.getPrintSetup().setPaperSize(PrintSetup.LETTER_PAPERSIZE))).util();
		double oficio = medidas(sintetica(hoja -> hoja.getPrintSetup().setPaperSize(PrintSetup.LEGAL_PAPERSIZE))).util();
		double a5Apaisado = medidas(sintetica(hoja -> {
			hoja.getPrintSetup().setPaperSize(PrintSetup.A5_PAPERSIZE);
			hoja.getPrintSetup().setLandscape(true);
		})).util();
		double apaisado = medidas(sintetica(hoja -> hoja.getPrintSetup().setLandscape(true))).util();
		double margenes = medidas(sintetica(hoja -> hoja.setMargin(org.apache.poi.ss.usermodel.PageMargin.BOTTOM, 2.75))).util();
		assertThat(carta).isLessThan(a4);
		assertThat(oficio).isGreaterThan(a4);
		assertThat(a5Apaisado).isLessThan(apaisado);
		assertThat(apaisado).isLessThan(carta);
		// Dos pulgadas más de margen inferior, a la escala de impresión y redondeadas.
		assertThat(a4 - margenes).isBetween(130.0, 260.0);
	}

	/** Con las medidas de la plantilla, ninguna página pasa de lo que entra en su papel. */
	@Test
	void ningunaPaginaPasaDeLoQueEntraEnSuPapel() throws Exception {
		byte[] plantilla = sintetica(hoja -> {
			hoja.getPrintSetup().setLandscape(true);
			celda(hoja, 1, 1).getRow().setHeightInPoints(60);
		});
		var medidas = medidas(plantilla);
		byte[] bytes = ListaExcel.escribir(plantilla, mapa(plantilla), ListasDePrueba.lista(TipoCompetencia.NACIONAL, 90), ListasDePrueba.EMISION);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			var hoja = libro.getSheet(PlantillaSintetica.HOJA);
			int[] cortes = hoja.getRowBreaks();
			assertThat(cortes.length).isGreaterThan(2);
			int desde = 0;
			for (int corte : cortes) {
				double alto = desde == 0 ? 0 : medidas.titulos();
				for (int f = desde; f <= corte; f++) {
					alto += hoja.getRow(f) == null ? hoja.getDefaultRowHeightInPoints() : hoja.getRow(f).getHeightInPoints();
				}
				assertThat(alto).isLessThanOrEqualTo(medidas.util());
				desde = corte + 1;
			}
		}
	}

	/** Se avisa al cargarla: con cualquier lista saldría cortada en cualquier lado. */
	@Test
	void rechazaLoQueNoEntraEnUnaPagina() {
		String papel = "tamaño de papel";
		rechaza(papel, hoja -> hoja.getPrintSetup().setPaperSize(PrintSetup.EXECUTIVE_PAPERSIZE));
		String largo = "no entra en una página";
		rechaza(largo, hoja -> celda(hoja, 1, 1).getRow().setHeightInPoints(400), hoja -> celda(hoja, 2, 1).getRow().setHeightInPoints(400),
				hoja -> celda(hoja, 3, 1).getRow().setHeightInPoints(400));
		rechaza(largo, hoja -> celda(hoja, 120, 5).setCellValue("FIRMA"));
		rechaza(largo, hoja -> {
			var estilo = hoja.getWorkbook().createCellStyle();
			estilo.setBorderBottom(BorderStyle.THIN);
			celda(hoja, 200, 5).setCellStyle(estilo);
		});
	}

	@SafeVarargs
	private static void rechaza(String motivo, Consumer<XSSFSheet>... cambios) {
		var revision = ValidadorPlantilla.revisar(sintetica(hoja -> java.util.Arrays.stream(cambios).forEach(c -> c.accept(hoja))), TipoCompetencia.NACIONAL);
		assertThat(revision.rechazos()).singleElement().extracting(RevisionPlantilla.Hallazgo::mensaje).asString().contains(motivo);
	}

	/** Un nombre de varias líneas nunca achica una fila que la plantilla trae más alta. */
	@Test
	void unaFilaAltaNoSeAchica() throws Exception {
		byte[] plantilla = sintetica(hoja -> celda(hoja, 13, 5).getRow().setHeightInPoints(80));
		byte[] bytes = ListaExcel.escribir(plantilla, mapa(plantilla), ListasDePrueba.todosLargos(3), ListasDePrueba.EMISION);
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			var hoja = libro.getSheet(PlantillaSintetica.HOJA);
			assertThat(celda(hoja, 13, 5).getRow().getHeightInPoints()).isEqualTo(80);
			assertThat((double) celda(hoja, 14, 5).getRow().getHeightInPoints()).isCloseTo(46.5, within(0.01));
		}
	}

	private static byte[] sintetica(Consumer<XSSFSheet> cambio) {
		return new PlantillaSintetica(FILAS, COLUMNAS, 5).bytes((hoja, libro) -> cambio.accept(hoja));
	}

	/** Fila y columna de {@link PlantillaSintetica}, sin correr. */
	private static org.apache.poi.xssf.usermodel.XSSFCell celda(XSSFSheet hoja, int fila, int columna) {
		return PlantillaSintetica.celda(hoja, new org.apache.poi.ss.util.CellReference(fila + FILAS - 1, columna + COLUMNAS - 1).formatAsString());
	}
}
