package com.banfieldpatin.backend.familias.portal.empadronamiento;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento;

class EstadoTramiteDeFamiliaTest {

	/** El servicio convierte con {@code valueOf}: un estado nuevo del club sin su par para la familia rompería toda la lectura. */
	@Test
	void todoEstadoDelClubTieneSuParParaLaFamiliaYSoloSobraSinIniciar() {
		List<String> club = Arrays.stream(EstadoEmpadronamiento.values()).map(Enum::name).toList();
		List<String> familia = Arrays.stream(EstadoTramiteDeFamilia.values()).map(Enum::name).toList();

		assertThat(familia).containsAll(club);
		assertThat(familia).filteredOn(e -> !club.contains(e)).containsExactly("SIN_INICIAR");
	}

	@Test
	void laListaDeRequisitosYLicenciasEsInmutable() {
		var r = new EmpadronamientoDeFamilia(true, (short) 2026, EstadoTramiteDeFamilia.SIN_INICIAR, null, null, List.of(), List.of());

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> r.licencias().add(null)).isInstanceOf(UnsupportedOperationException.class);
	}
}
