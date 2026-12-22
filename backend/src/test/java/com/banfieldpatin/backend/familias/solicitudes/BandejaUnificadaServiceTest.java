package com.banfieldpatin.backend.familias.solicitudes;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class BandejaUnificadaServiceTest {

	private final SolicitudesAdminRepository repositorio = mock(SolicitudesAdminRepository.class);
	private final PendientesSolicitudesAdmin pendientes = mock(PendientesSolicitudesAdmin.class);
	private final BandejaUnificadaService servicio = new BandejaUnificadaService(repositorio, pendientes);
	private final PageRequest pagina = PageRequest.of(0, 20);

	private static UsuarioAutenticado usuario(Rol rol) {
		var usuario = mock(UsuarioAutenticado.class);
		when(usuario.rol()).thenReturn(rol);
		when(usuario.escuelaId()).thenReturn(UUID.randomUUID());
		return usuario;
	}

	@Test
	void consultaUnaSolaVezLosTiposHabilitadosDeLaEscuelaDeLaSesion() {
		var admin = usuario(Rol.ADMIN);
		var tipos = List.of(Tipo.ALTA_DEPORTISTA, Tipo.CORRECCION_CONTACTO);
		when(pendientes.tiposHabilitados()).thenReturn(tipos);

		servicio.listar(admin, null, null, pagina);

		verify(repositorio).listar(admin.escuelaId(), null, null, pagina, tipos);
	}

	@Test
	void sinModulosHabilitadosResponde503SinConsultar() {
		when(pendientes.tiposHabilitados()).thenReturn(List.of());

		assertThatThrownBy(() -> servicio.listar(usuario(Rol.ADMIN), null, null, pagina))
				.isInstanceOf(ExcepcionNegocio.class);
		verifyNoInteractions(repositorio);
	}

	@Test
	void soloAdmin() {
		assertThatThrownBy(() -> servicio.listar(usuario(Rol.FAMILIA), null, null, pagina))
				.isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(repositorio, pendientes);
	}
}
