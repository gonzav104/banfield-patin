package com.banfieldpatin.backend.familias.portal.empadronamiento;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.empadronamiento.checklist.ChecklistFederativoService;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class FamiliaPortalEmpadronamientoServiceTest {

	/** Una cuenta FAMILIA sin familia asociada recibe el 404 uniforme y ni siquiera consulta la base. */
	@Test
	void unaCuentaSinFamiliaRecibeElMismo404SinTocarLaBase() {
		var vinculos = mock(FamiliaDeportistaRepository.class);
		var checklist = mock(ChecklistFederativoService.class);
		var jdbc = mock(JdbcClient.class);
		var servicio = new FamiliaPortalEmpadronamientoService(vinculos, checklist, new EmpadronamientoPropiedades(true, java.time.Duration.ofSeconds(3)), jdbc);
		var sinFamilia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.FAMILIA);

		assertThatThrownBy(() -> servicio.consultar(sinFamilia, UUID.randomUUID(), UUID.randomUUID()))
				.isInstanceOfSatisfying(ExcepcionNegocio.class, e -> org.assertj.core.api.Assertions.assertThat(e.getCodigo())
						.isEqualTo("DEPORTISTA_TEMPORADA_NO_ENCONTRADA"));

		verifyNoInteractions(vinculos, checklist, jdbc);
	}
}
