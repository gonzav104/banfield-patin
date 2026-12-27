package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

class PruebaPlantillaTest {

	@Test
	void completaUnaFilaMasQueLasDeLaPlantilla() throws Exception {
		for (byte[] plantilla : new byte[][] { PlantillasDePrueba.oficial(), PlantillasDePrueba.sintetica(12) }) {
			var mapa = ValidadorPlantilla.revisar(plantilla, TipoCompetencia.NACIONAL).mapa();
			try (var libro = new XSSFWorkbook(new ByteArrayInputStream(PruebaPlantilla.generar(plantilla, mapa, TipoCompetencia.NACIONAL)))) {
				var hoja = libro.getSheet(mapa.hoja());
				var texto = new DataFormatter();
				int ultimo = mapa.primeraFila() + mapa.capacidad();
				assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, mapa.columnas().orden() + ultimo))).isEqualTo(Integer.toString(mapa.capacidad() + 1));
				// Los deportistas y, a continuación, los dos responsables.
				for (int fila = mapa.primeraFila(); fila <= ultimo + 2; fila++) {
					assertThat(PlantillaSintetica.celda(hoja, mapa.columnas().nombre() + fila).getStringCellValue()).isEqualTo("Persona de prueba");
				}
				// Desde el 10 el orden no entraría en su columna.
				var orden = PlantillaSintetica.celda(hoja, mapa.columnas().orden() + ultimo).getCellStyle();
				assertThat(orden.getShrinkToFit()).isEqualTo(mapa.capacidad() + 1 >= 10);
				assertThat(hoja.getRowBreaks()).isEmpty();
				assertThat(libro.getSheetAt(libro.getActiveSheetIndex()).getSheetName()).isEqualTo(mapa.hoja());
			}
		}
	}

	/** Por el mismo camino que una lista real, con la hoja oculta y sus fórmulas intactas. */
	@Test
	void laPruebaApmEsUnaListaConPersonasInventadas() throws Exception {
		for (byte[] plantilla : new byte[][] { PlantillaAnual.APM_2026.abrir(), PlantillasDePrueba.apm(7) }) {
			var mapa = ValidadorPlantilla.revisar(plantilla, TipoCompetencia.APM).mapa();
			byte[] prueba = PruebaPlantilla.generar(plantilla, mapa, TipoCompetencia.APM);
			try (var libro = new XSSFWorkbook(new ByteArrayInputStream(prueba)); var original = new XSSFWorkbook(new ByteArrayInputStream(plantilla))) {
				var hoja = libro.getSheet(mapa.hoja());
				var texto = new DataFormatter();
				var c = mapa.columnas();
				int ultimo = mapa.primeraFila() + mapa.capacidad();
				for (int fila = mapa.primeraFila(); fila <= ultimo; fila++) {
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.orden() + fila))).isEqualTo(Integer.toString(fila - mapa.primeraFila() + 1));
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.nombre() + fila))).startsWith("Persona de prueba");
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.documento() + fila))).matches("900000[0-9]{2}");
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.nacimiento() + fila))).matches("[0-9]{2}/[0-9]{2}/[0-9]{4}");
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.club() + fila))).isEqualTo("Club de prueba");
					assertThat(texto.formatCellValue(PlantillaSintetica.celda(hoja, c.categoria() + fila))).matches("[MJCQSP][DV][ETIF]");
				}
				assertThat(java.util.stream.IntStream.rangeClosed(ultimo + 1, ultimo + 3).mapToObj(f -> PlantillaSintetica.celda(hoja, c.funcion() + f).getStringCellValue()))
						.containsExactly("DELEG", "SUB DELEG", "TECN");
				assertThat(PlantillaSintetica.celda(hoja, mapa.evento()).getStringCellValue()).startsWith("Competencia de prueba");
				assertThat(libro.isSheetHidden(1)).isTrue();
				assertThat(formulas(libro)).isEqualTo(formulas(original)).isNotEmpty();
				assertThat(libro.getAllPictures().getFirst().getData()).isEqualTo(original.getAllPictures().getFirst().getData());
			}
		}
	}

	private static java.util.Map<String, String> formulas(XSSFWorkbook libro) {
		var formulas = new java.util.TreeMap<String, String>();
		libro.getSheetAt(1).forEach(fila -> fila.forEach(celda -> {
			if (celda.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
				formulas.put(celda.getAddress().formatAsString(), celda.getCellFormula());
			}
		}));
		return formulas;
	}

	/** Lo que ADMIN carga y la copia del sistema son el mismo archivo: la lista tiene que salir igual. */
	@Test
	void unaListaSobreLaPlantillaApmCargadaEsIgualALaDelSistema() throws Exception {
		byte[] oficial = PlantillaAnual.APM_2026.abrir();
		var mapa = ValidadorPlantilla.revisar(oficial, TipoCompetencia.APM).mapa();
		var lista = ListasDePrueba.lista(TipoCompetencia.APM, 30);
		assertThat(ListaExcel.escribir(oficial, mapa, lista, ListasDePrueba.EMISION)).isEqualTo(ListaExcel.escribir(lista, ListasDePrueba.EMISION));
	}
}
