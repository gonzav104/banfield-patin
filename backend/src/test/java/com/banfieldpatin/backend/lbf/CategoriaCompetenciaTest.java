package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Edad al 31 de diciembre de la temporada, sin años de nacimiento fijos. */
class CategoriaCompetenciaTest {

	@ParameterizedTest
	@CsvSource({ "2026,2008-12-31,MAYOR", "2026,1980-01-01,MAYOR", "2026,2009-01-01,JUVENIL", "2026,2011-12-31,JUVENIL",
			"2026,2012-01-01,CUARTA", "2026,2013-12-31,CUARTA", "2026,2014-06-30,QUINTA", "2026,2015-06-30,QUINTA",
			"2026,2016-06-30,SEXTA", "2026,2017-06-30,SEXTA", "2026,2018-06-30,PROMOCIONAL", "2026,2019-12-31,PROMOCIONAL",
			"2027,2009-01-01,MAYOR", "2027,2019-01-01,PROMOCIONAL" })
	void seCalculaPorLaEdadDelAnio(int temporada, LocalDate nacimiento, CategoriaCompetencia esperada) {
		assertThat(CategoriaCompetencia.para(temporada, nacimiento)).contains(esperada);
	}

	@Test
	void sinReglaONacimientoNoSeInventa() {
		assertThat(CategoriaCompetencia.para(2026, LocalDate.of(2020, 1, 1))).isEmpty();
		assertThat(CategoriaCompetencia.para(2026, null)).isEmpty();
	}
}
