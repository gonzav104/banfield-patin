package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;

class ListaExcelApmTest {

	private static XSSFWorkbook abrir(VistaPreviaLista lista) throws IOException {
		return new XSSFWorkbook(new ByteArrayInputStream(ListaExcel.escribir(lista, ListasDePrueba.EMISION)));
	}

	private static XSSFCell celda(XSSFWorkbook libro, String referencia) {
		var r = new CellReference(referencia);
		var fila = libro.getSheet("LBF APM 2026").getRow(r.getRow());
		return fila == null ? null : fila.getCell(r.getCol());
	}

	private static String texto(XSSFWorkbook libro, String referencia) {
		var celda = celda(libro, referencia);
		return celda == null ? "" : celda.toString();
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 4, 5, 30 })
	void escribeTodosLosDeportistasYDesplazaElPie(int cantidad) throws Exception {
		int extra = Math.max(0, cantidad - 4);
		try (var libro = abrir(ListasDePrueba.lista(TipoCompetencia.APM, cantidad))) {
			assertThat(celda(libro, "D6").getLocalDateTimeCellValue().toLocalDate()).isEqualTo(ListasDePrueba.EMISION);
			assertThat(texto(libro, "D7")).isEqualTo("Copa - 15/12/2026");
			assertThat(texto(libro, "D8")).isEqualTo("Liga de Prueba");
			for (int i = 1; i <= cantidad; i++) {
				int fila = 9 + i;
				assertThat(celda(libro, "A" + fila).getNumericCellValue()).isEqualTo(i);
				assertThat(texto(libro, "B" + fila)).isEmpty();
				assertThat(celda(libro, "C" + fila).getNumericCellValue()).isEqualTo(100 + i);
				assertThat(texto(libro, "D" + fila)).isEqualTo("Apellido" + i + " Nombre");
				assertThat(texto(libro, "E" + fila)).isEqualTo("Cuarta Damas Transicion");
				// El texto completo se lee entero: en varias líneas y con la fila más alta.
				assertThat(celda(libro, "E" + fila).getCellStyle().getWrapText()).isTrue();
				assertThat(celda(libro, "E" + fila).getRow().getHeightInPoints()).isGreaterThanOrEqualTo(30);
				assertThat(texto(libro, "F" + fila)).isEqualTo("Club de Prueba");
				assertThat(celda(libro, "G" + fila).getLocalDateTimeCellValue().toLocalDate())
						.isEqualTo(LocalDate.of(2013, 1, 1).plusDays(i));
				assertThat(celda(libro, "H" + fila).getNumericCellValue()).isEqualTo(40000000 + i);
				if (i > 4) {
					// Las filas agregadas copian la última del bloque original.
					assertThat(celda(libro, "G" + fila).getCellStyle()).isEqualTo(celda(libro, "G13").getCellStyle());
				}
			}
			assertThat(texto(libro, "D" + (15 + extra))).isEqualTo("Delega Dora");
			assertThat(texto(libro, "E" + (15 + extra))).isEqualTo("DELEG");
			assertThat(texto(libro, "D" + (17 + extra))).isEqualTo("Entrena Elsa");
			assertThat(texto(libro, "E" + (17 + extra))).isEqualTo("TECN");
			assertThat(texto(libro, "C" + (21 + extra))).isEqualTo("SECRETARIO/A CLUB");
			assertThat(texto(libro, "B" + (23 + extra))).startsWith("CERTIFICACION MEDICA");
			var hoja = libro.getSheet("LBF APM 2026");
			var combinadas = hoja.getCTWorksheet().getMergeCells();
			assertThat((int) combinadas.getCount()).isEqualTo(combinadas.sizeOfMergeCellArray());
			assertThat(hoja.getMergedRegions()).hasSize(11)
					.anyMatch(m -> m.formatAsString().equals("D" + (20 + extra) + ":E" + (20 + extra)));
			assertThat(libro.getAllPictures()).isNotEmpty();
			assertThat(libro.isSheetHidden(libro.getSheetIndex("Hoja1"))).isTrue();
		}
	}

	@Test
	void treintaDeportistasEnMenosDeCincoSegundos() throws Exception {
		var lista = ListasDePrueba.lista(TipoCompetencia.APM, 30);
		long inicio = System.nanoTime();
		ListaExcel.escribir(lista, ListasDePrueba.EMISION);
		assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(5));
	}

	@Test
	void unTextoQueParecefórmulaQuedaComoTexto() throws Exception {
		var base = ListasDePrueba.lista(TipoCompetencia.APM, 1);
		var lista = new VistaPreviaLista(base.competenciaId(), base.formato(), 2026, base.institucion(), base.evento(),
				base.fechaEvento(), "=HYPERLINK(\"x\")", null, base.responsables(), base.participantes(), List.of(), true,
				"r");
		try (var libro = abrir(lista)) {
			assertThat(celda(libro, "D8").getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
			assertThat(celda(libro, "D8").getStringCellValue()).isEqualTo("=HYPERLINK(\"x\")");
		}
	}

	@Test
	void noEscribeUnaListaConFaltantes() {
		var base = ListasDePrueba.lista(TipoCompetencia.APM, 1);
		var incompleta = new VistaPreviaLista(base.competenciaId(), base.formato(), 2026, null, base.evento(),
				base.fechaEvento(), null, null, base.responsables(), base.participantes(), List.of(), false, "r");
		assertThatThrownBy(() -> ListaExcel.escribir(incompleta, ListasDePrueba.EMISION))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
