package com.banfieldpatin.backend.competencias.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextoCompetenciaTest {

	@Test
	void unTextoDeSoloEspaciosDurosCuentaComoVacio() {
		assertThat(TextoCompetencia.recortar("    ")).isEmpty();
		assertThat(TextoCompetencia.opcional(" ")).isNull();
		assertThat(TextoCompetencia.recortar(" Avisó tarde ")).isEqualTo("Avisó tarde");
		assertThat(TextoCompetencia.recortar(null)).isNull();
	}
}
