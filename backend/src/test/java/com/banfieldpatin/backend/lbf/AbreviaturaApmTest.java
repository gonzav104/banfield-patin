package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AbreviaturaApmTest {

	/** La matriz que aprobó el responsable el 27/12/2026: por fila, Damas y después Varones, de Escuela a Federados. */
	private static final String MATRIZ = """
			MDE MDT MDI MDF MVE MVT MVI MVF
			JDE JDT JDI JDF JVE JVT JVI JVF
			CDE CDT CDI CDF CVE CVT CVI CVF
			QDE QDT QDI QDF QVE QVT QVI QVF
			SDE SDT SDI SDF SVE SVT SVI SVF
			PDE PDT PDI PDF PVE PVT PVI PVF
			""";

	@Test
	void lasCuarentaYOchoCombinacionesSonLasAprobadasYNingunaSeRepite() {
		List<String> codigos = new ArrayList<>();
		for (var categoria : CategoriaCompetencia.values()) {
			for (String rama : List.of("Damas", "Varones")) {
				for (String divisional : List.of("Escuela", "Transición", "Intermedia", "Federados")) {
					codigos.add(AbreviaturaApm.codigo(categoria, rama, divisional));
				}
			}
		}
		assertThat(codigos).containsExactly(MATRIZ.strip().split("\\s+")).hasSize(48).doesNotHaveDuplicates();
	}

	@ParameterizedTest
	@CsvSource({ "damas,D", "DAMA,D", "Femenino,D", "femenina,D", "Femeninas,D", "Varón,V", "VARONES,V", "Masculino,V", "masculina,V", "Caballeros,V", "'  Varon  ',V" })
	void aceptaOtrasFormasDeLasDosRamas(String rama, String letra) {
		assertThat(AbreviaturaApm.rama(rama)).contains(letra);
	}

	@ParameterizedTest
	@CsvSource({ "transicion,T", "ESCUELAS,E", "Intermedio,I", "federado,F", "Federada,F", "Federadas,F" })
	void aceptaOtrasFormasDeLasCuatroDivisionales(String divisional, String letra) {
		assertThat(AbreviaturaApm.divisional(divisional)).contains(letra);
	}

	/** Varios comparten inicial con uno aprobado: la primera letra no alcanza. */
	@ParameterizedTest
	@ValueSource(strings = { "Mixta", "D", "Femenino A", "Damas Transición", "Damas/Varones", "-", "" })
	void noAdivinaUnaRama(String rama) {
		assertThat(AbreviaturaApm.rama(rama)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "Iniciación", "Formativa", "Elite", "T", "Intermedia A", "Damas" })
	void noAdivinaUnaDivisional(String divisional) {
		assertThat(AbreviaturaApm.divisional(divisional)).isEmpty();
	}

	@Test
	void unValorDesconocidoNoLlegaALaLista() {
		assertThatThrownBy(() -> AbreviaturaApm.codigo(CategoriaCompetencia.SEXTA, "Mixta", "Escuela")).isInstanceOf(IllegalArgumentException.class)
				.message().doesNotContain("Mixta");
	}
}
