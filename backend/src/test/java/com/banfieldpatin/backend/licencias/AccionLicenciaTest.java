package com.banfieldpatin.backend.licencias;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AccionLicenciaTest {

	@Test
	void lasTransicionesSonExactamenteLasAprobadasYNingunaLlegaAVencida() {
		assertThat(Arrays.stream(AccionLicencia.values()).map(a -> a.origen() + ">" + a.destino())).containsExactlyInAnyOrder(
				"PENDIENTE>SOLICITADA", "SOLICITADA>APROBADA", "SOLICITADA>OBSERVADA", "OBSERVADA>SOLICITADA");
		assertThat(Arrays.stream(AccionLicencia.values()).filter(AccionLicencia::exigeObservacion))
				.containsExactly(AccionLicencia.OBSERVAR);
		assertThat(Arrays.stream(AccionLicencia.values()).filter(a -> a.aplicaA(EstadoLicencia.APROBADA))).isEmpty();
		assertThat(Arrays.stream(AccionLicencia.values()).filter(a -> a.aplicaA(EstadoLicencia.VENCIDA))).isEmpty();
	}

	@Test
	void soloFederativaYNacionalSeOfrecenYSinPagosNadaFiguraPagado() {
		assertThat(TipoLicencia.values()).containsExactly(TipoLicencia.FEDERATIVA, TipoLicencia.NACIONAL);
		assertThat(new PagosNoRegistrados().pagoCompleto(UUID.randomUUID(), UUID.randomUUID())).isFalse();
	}
}
