package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Páginas de 100 puntos, con 20 de encabezado, 5 de títulos repetidos y 30 de pie; las filas son de 10 salvo indicación. */
class PaginasTest {

	private static List<Integer> cortes(List<Double> filas) {
		return Paginas.cortes(100, 20, 5, filas, 30, 3);
	}

	private static List<Integer> cortes(int filas) {
		return cortes(Collections.nCopies(filas, 10.0));
	}

	@Test
	void siTodoEntraNoSeCorta() {
		assertThat(cortes(5)).isEmpty();
	}

	/** Las filas entran justas y el pie quedaría solo: lo acompañan las tres últimas. */
	@Test
	void elPieSeLlevaLasUltimasFilas() {
		assertThat(cortes(6)).containsExactly(3);
		assertThat(cortes(8)).containsExactly(5);
	}

	/** En la última página ya habría una fila con el pie: se completan tres. */
	@Test
	void unaSolaFilaConElPieTambienSeCompleta() {
		assertThat(cortes(9)).containsExactly(6);
		assertThat(cortes(11)).containsExactly(8);
		assertThat(cortes(12)).containsExactly(8);
	}

	@Test
	void unaListaLargaLlenaLasPaginasDelMedio() {
		assertThat(cortes(20)).containsExactly(8, 17);
	}

	/** Con filas muy altas acompañan al pie las que entren. */
	@Test
	void siNoEntranTodasAcompananMenos() {
		assertThat(cortes(List.of(60.0, 40.0, 60.0))).containsExactly(1, 2);
	}

	/** La primera página nunca queda con el encabezado y sin filas. */
	@Test
	void laPrimeraPaginaConservaUnaFila() {
		assertThat(cortes(List.of(20.0, 20.0, 20.0))).containsExactly(1);
	}
}
