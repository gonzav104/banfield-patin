package com.banfieldpatin.backend.empadronamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;

class AccionEmpadronamientoTest {

	private static String par(AccionEmpadronamiento a) {
		return a.origen() + "->" + a.destino();
	}

	@Test
	void lasTransicionesSonExactamenteLasDelDiseno() {
		assertThat(EnumSet.allOf(AccionEmpadronamiento.class).stream().map(AccionEmpadronamientoTest::par)
				.collect(Collectors.toSet())).isEqualTo(Set.of("PENDIENTE->LISTO_PARA_PRESENTAR",
						"LISTO_PARA_PRESENTAR->PENDIENTE", "LISTO_PARA_PRESENTAR->PRESENTADO", "PRESENTADO->EMPADRONADO",
						"PRESENTADO->OBSERVADO", "OBSERVADO->PENDIENTE"));
	}

	@Test
	void empadronadoEsTerminal() {
		for (AccionEmpadronamiento a : AccionEmpadronamiento.values()) {
			assertThat(a.aplicaA(EstadoEmpadronamiento.EMPADRONADO)).as(a.name()).isFalse();
		}
	}

	@Test
	void soloMarcarListoYPresentarExigenRequisitosYSoloObservarExigeObservacion() {
		assertThat(EnumSet.allOf(AccionEmpadronamiento.class).stream().filter(AccionEmpadronamiento::exigeRequisitos))
				.containsExactlyInAnyOrder(AccionEmpadronamiento.MARCAR_LISTO, AccionEmpadronamiento.REGISTRAR_PRESENTACION);
		assertThat(EnumSet.allOf(AccionEmpadronamiento.class).stream().filter(AccionEmpadronamiento::exigeObservacion))
				.containsExactly(AccionEmpadronamiento.REGISTRAR_OBSERVACION);
	}

	@Test
	void sinChecklistNingunTramitePuedeMarcarseListo() {
		assertThat(new RequisitosNoEvaluables().completos(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())).isFalse();
	}

	@Test
	void laObservacionSeRecortaYRechazaCaracteresDeControl() {
		assertThat(EmpadronamientoAdminService.normalizarObservacion(null)).isNull();
		assertThat(EmpadronamientoAdminService.normalizarObservacion("   ")).isNull();
		assertThat(EmpadronamientoAdminService.normalizarObservacion("  Falta firma\n del tutor ")).isEqualTo("Falta firma\n del tutor");
		assertThatThrownBy(() -> EmpadronamientoAdminService.normalizarObservacion("a\u0000b"))
				.isInstanceOf(ExcepcionNegocio.class).extracting("codigo").isEqualTo("VALIDACION");
	}

	@Test
	void elPlazoDeBloqueoEstaAcotado() {
		assertThat(new EmpadronamientoPropiedades(true, Duration.ofSeconds(3)).lockTimeout()).isEqualTo(Duration.ofSeconds(3));
		assertThatThrownBy(() -> new EmpadronamientoPropiedades(false, Duration.ZERO)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new EmpadronamientoPropiedades(false, Duration.ofMinutes(1)))
				.isInstanceOf(IllegalStateException.class);
	}
}
