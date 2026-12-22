package com.banfieldpatin.backend.familias.solicitudes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;

class PendientesSolicitudesAdminTest {

	private final SolicitudesAdminRepository repositorio = mock(SolicitudesAdminRepository.class);
	private final UUID escuela = UUID.randomUUID();

	private PendientesSolicitudesAdmin con(boolean altas, boolean responsabilidades, boolean correcciones) {
		return new PendientesSolicitudesAdmin(repositorio, new SolicitudesFamiliaPropiedades(altas, 5, 100, 30),
				new SolicitudesResponsabilidadesPropiedades(responsabilidades, 5, 100, 30),
				new SolicitudesCorreccionesPropiedades(correcciones, 5, 100, 30));
	}

	@Test
	void conTodosLosModulosApagadosNoHayNumeroNiConsulta() {
		assertThat(con(false, false, false).contar(escuela)).isNull();
		verifyNoInteractions(repositorio);
	}

	@Test
	void cuentaSoloLosTiposDeLosModulosHabilitados() {
		when(repositorio.contarPendientes(any(), any())).thenReturn(3L);

		assertThat(con(true, false, false).contar(escuela)).isEqualTo(3);
		verify(repositorio).contarPendientes(escuela, List.of(Tipo.ALTA_DEPORTISTA));
		con(false, true, false).contar(escuela);
		verify(repositorio).contarPendientes(escuela, List.of(Tipo.RESPONSABILIDAD));
		con(false, false, true).contar(escuela);
		verify(repositorio).contarPendientes(escuela,
				List.of(Tipo.CORRECCION_IDENTIDAD, Tipo.CORRECCION_CONTACTO, Tipo.CORRECCION_IDENTIDAD_ADULTO));
		con(true, true, true).contar(escuela);
		verify(repositorio).contarPendientes(escuela, List.of(Tipo.values()));
	}
}
