package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.banfieldpatin.backend.lbf.LineasDeTexto.Letra;

/** Las líneas esperadas son las que mostró Excel 16 al ajustar el alto de la fila, con los mismos textos, ancho y letra. */
class LineasDeTextoTest {

	@ParameterizedTest(name = "{1} línea(s): {0}")
	@CsvSource({ "Prueba Ana,1", "Prueba De la Muestra Elena Guadalupe,1", "De la Muestra Simulacro Bruno Exequiel,1",
			"Ficticio Modelo Ñandú Elena Guadalupe,1",
			"Modelo Ñandú Inventado Elena Guadalupe,2", "Íñiguez-Prueba Gómez-Ensayo Maximiliana Guadalupe,2",
			"FERNÁNDEZ DE LA MUESTRA INVENTADA MARÍA GUADALUPE,2",
			"Fernández de la Muestra y Gómez-Ensayo del Simulacro María Guadalupe de los Ángeles Inventada,3" })
	void cuentaComoExcel(String nombre, int lineas) {
		assertThat(LineasDeTexto.contar(nombre, 293, Letra.ARIAL_12)).isEqualTo(lineas);
	}

	/** En la columna de nombres de APM: Calibri 10 en las filas de deportistas y Arial 10 en la del entrenador. */
	@ParameterizedTest(name = "{1} y {2} línea(s): {0}")
	@CsvSource({ "Prueba Ana,1,1", "De la Muestra Simulacro Bruno Exequiel,1,1", "Íñiguez-Prueba Gómez-Ensayo Maximiliana Guadalupe,2,2",
			"FERNÁNDEZ DE LA MUESTRA INVENTADA MARÍA GUADALUPE,2,2",
			"Fernández de la Muestra y Gómez-Ensayo del Simulacro María Guadalupe de los Ángeles Inventada,3,3" })
	void cuentaComoExcelConLasLetrasDeApm(String nombre, int calibri, int arial) {
		assertThat(LineasDeTexto.contar(nombre, 256, Letra.CALIBRI_10)).isEqualTo(calibri);
		assertThat(LineasDeTexto.contar(nombre, 256, Letra.ARIAL_10)).isEqualTo(arial);
	}

	@Test
	void parteUnaPalabraMasAnchaQueLaColumna() {
		assertThat(LineasDeTexto.contar("W".repeat(60), 293, Letra.ARIAL_12)).isBetween(4, 5);
		assertThat(LineasDeTexto.contar("Ana " + "W".repeat(60), 293, Letra.ARIAL_12)).isBetween(5, 6);
	}

	@Test
	void losAcentosMidenComoSuLetraYLoDesconocidoComoLaMasAncha() {
		assertThat(LineasDeTexto.contar("ñ".repeat(32), 293, Letra.ARIAL_12)).isEqualTo(LineasDeTexto.contar("n".repeat(32), 293, Letra.ARIAL_12)).isEqualTo(1);
		assertThat(LineasDeTexto.contar("漢".repeat(19), 293, Letra.ARIAL_12)).isEqualTo(2);
	}

	@Test
	void unaSilabaCoreanaEsUnaSolaLetra() {
		assertThat(LineasDeTexto.contar("한".repeat(18), 293, Letra.ARIAL_12)).isEqualTo(1);
	}

	@Test
	void unTextoVacioOcupaUnaLinea() {
		assertThat(LineasDeTexto.contar("", 293, Letra.ARIAL_12)).isEqualTo(1);
	}
}
