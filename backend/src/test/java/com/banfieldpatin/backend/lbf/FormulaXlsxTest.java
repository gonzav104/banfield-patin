package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Tres filas nuevas antes de la fila 8 de «Lista de prueba»: qué referencias se corren y cuáles no. */
class FormulaXlsxTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"+G13|+G16", "A7+A8|A7+A11", "$A$8+A$9+$A10|$A$11+A$12+$A13", "SUM(A5:A8)|SUM(A5:A11)", "SUM(A5:A7)|SUM(A5:A7)",
			"SUM($8:$9)|SUM($11:$12)", "SUM(A:B)|SUM(A:B)", "LOG10(A8)|LOG10(A11)", "\"A8 \"\"A9\"\"\"&A8|\"A8 \"\"A9\"\"\"&A11",
			"1E9+A8|1E9+A11", "1.5E+9*A8|1.5E+9*A11", "Otra!A8+'Otra hoja'!A9|Otra!A8+'Otra hoja'!A9", "Otra!A8:B9|Otra!A8:B9",
			"'Lista de prueba'!A8:B9|'Lista de prueba'!A11:B12", "'LISTA DE PRUEBA'!$A$8|'LISTA DE PRUEBA'!$A$11",
			"IF(A8>0,#REF!,#N/A)|IF(A11>0,#REF!,#N/A)", "Total_A8+A8|Total_A8+A11", "XFE9+A8|XFE9+A11", "A8.B|A8.B", "a8|a11",
			"IFERROR(A8/B8,{1,2})|IFERROR(A11/B11,{1,2})", "A8:INDEX(A:A,9)|A11:INDEX(A:A,9)",
			"$A$8:$F$1048576|$A$11:$F$1048576", "$1:$1048576|$1:$1048576" })
	void correLasReferenciasPropias(String formula, String esperada) {
		assertThat(FormulaXlsx.insertar(formula, "Lista de prueba", true, 8, 3)).isEqualTo(esperada);
	}

	/** Un nombre definido o el área de impresión siempre dicen a qué hoja se refieren. */
	@Test
	void fueraDeLaHojaSoloCorreLasReferenciasQueLaNombran() {
		assertThat(FormulaXlsx.insertar("A8+'Lista de prueba'!$A$8:$F$12", "Lista de prueba", false, 8, 3))
				.isEqualTo("A8+'Lista de prueba'!$A$11:$F$15");
		assertThat(FormulaXlsx.insertar("'It''s'!A8", "It's", false, 8, 3)).isEqualTo("'It''s'!A11");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "+G13|1|0|+G14", "$A$1+A$1+$A1|2|1|$A$1+B$1+$A3", "SUM(A1:B2)|1|1|SUM(B2:C3)", "SUM(A:A,1:1)|1|1|SUM(B:B,2:2)",
			"Otra!A1|1|0|Otra!A2", "SUM($A:B)|0|1|SUM($A:C)", "Z1|0|1|AA1" })
	void copiaConReferenciasRelativas(String formula, int filas, int columnas, String esperada) {
		assertThat(FormulaXlsx.copiar(formula, filas, columnas)).isEqualTo(esperada);
	}

	/** Lo que no se entiende con certeza no se corre a medias. El mensaje no repite la fórmula. */
	@ParameterizedTest
	@ValueSource(strings = { "[1]Hoja!A8", "Tabla[Columna]", "SUM(Uno:Tres!A8)", "SUM('Uno:Tres'!A8)", "\"sin cerrar", "'sin cerrar!A8" })
	void rechazaLoQueNoSabeCorrer(String formula) {
		assertThatThrownBy(() -> FormulaXlsx.insertar(formula, "Lista de prueba", true, 8, 3))
				.isInstanceOf(PlantillaNoCompatibleException.class).hasMessageNotContaining("A8");
	}

	@Test
	void rechazaUnaReferenciaQueSaleDeLaHoja() {
		assertThatThrownBy(() -> FormulaXlsx.copiar("A1", -1, 0)).isInstanceOf(PlantillaNoCompatibleException.class);
		assertThatThrownBy(() -> FormulaXlsx.copiar("XFD1", 0, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
		assertThatThrownBy(() -> FormulaXlsx.insertar("A1048576", "x", true, 8, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
		assertThatThrownBy(() -> FormulaXlsx.insertar("$A$1048576:$B$1048576", "x", true, 8, 1)).isInstanceOf(PlantillaNoCompatibleException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "+G13", "SUM(A5:A8)+COUNTA(C5:C8)", "IF(F4>0,\"A8: \"&A8,'Otra hoja'!B9)", "$A$1:$H$33", "LBF!$12:$12", "A1*1.5E-3", "" })
	void admiteCuentasDentroDelLibro(String formula) {
		assertThat(FormulaXlsx.admitida(formula)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "WEBSERVICE(\"x\")", "sum(call(\"x\"))", "_xlfn.IMAGE(A1)", "[1]Hoja!A1", "'[otro.xlsx]Hoja'!A1", "Uno:Tres!A1", "cmd|'/c calc'!A0",
			"Nombre", "SUM", "Tabla[Columna]", "\"sin cerrar", "A1;A2|B1", "\\\\servidor" })
	void noAdmiteLoQueSaleDelLibroNiLoQueNoConoce(String formula) {
		assertThat(FormulaXlsx.admitida(formula)).isFalse();
	}
}
