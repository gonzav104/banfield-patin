package com.banfieldpatin.backend.familias.portal.contacto;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.deportistas.DeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class ContactoDeportistaServiceTest {

	private final DeportistaRepository deportistas = mock(DeportistaRepository.class);
	private final FamiliaDeportistaRepository vinculos = mock(FamiliaDeportistaRepository.class);
	private final LockTimeoutVinculos lock = mock(LockTimeoutVinculos.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);

	@Test
	void conLaBanderaApagadaNoEscribeNiConsultaNada() {
		var servicio = new ContactoDeportistaService(deportistas, vinculos, lock, auditoria, new ContactoPropiedades(false));
		var familia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Rol.FAMILIA);

		assertThatThrownBy(() -> servicio.actualizar(familia, UUID.randomUUID(),
				new ContactoActualizacion(null, null, null, null, null, null, 0L), null))
				.isInstanceOf(ExcepcionNegocio.class).hasFieldOrPropertyWithValue("codigo", "AUTOSERVICIO_CONTACTO_DESHABILITADO");

		verifyNoInteractions(deportistas, vinculos, lock, auditoria);
	}
}
