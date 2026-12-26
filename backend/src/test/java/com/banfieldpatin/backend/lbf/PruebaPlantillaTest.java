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
			try (var libro = new XSSFWorkbook(new ByteArrayInputStream(PruebaPlantilla.generar(plantilla, mapa)))) {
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
}
