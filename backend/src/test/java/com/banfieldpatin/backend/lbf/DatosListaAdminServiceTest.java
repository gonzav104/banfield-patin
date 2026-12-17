package com.banfieldpatin.backend.lbf;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** Rechazos de F7-2 que ocurren antes de tocar la base: rol y bandera. */
class DatosListaAdminServiceTest {

	private final JdbcClient jdbc = mock(JdbcClient.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final UsuarioAutenticado admin = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
	private final UsuarioAutenticado familia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(),
			UUID.randomUUID(), Rol.FAMILIA);
	private final ResponsableSolicitud responsable = new ResponsableSolicitud("Prueba", "Persona", null, null, 0L);
	private final CabeceraListaSolicitud cabecera = new CabeceraListaSolicitud("Club", null, 0L);
	private final UUID competencia = UUID.randomUUID();

	private DatosListaAdminService servicio(boolean habilitado) {
		return new DatosListaAdminService(jdbc, auditoria,
				new CompetenciasPropiedades(habilitado, Duration.ofSeconds(3)));
	}

	private static void codigo(Runnable accion, String codigo) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ExcepcionNegocio.class,
				e -> org.assertj.core.api.Assertions.assertThat(e.getCodigo()).isEqualTo(codigo));
	}

	@Test
	void familiaNoLeeNiEscribe() {
		var servicio = servicio(true);
		codigo(() -> servicio.predeterminados(familia), "ACCESO_DENEGADO");
		codigo(() -> servicio.datos(familia, competencia), "ACCESO_DENEGADO");
		codigo(() -> servicio.guardarCabecera(familia, competencia, cabecera, DatosSolicitud.NINGUNA), "ACCESO_DENEGADO");
		codigo(() -> servicio.guardarPredeterminado(familia, FuncionResponsable.DELEGADO, responsable,
				DatosSolicitud.NINGUNA), "ACCESO_DENEGADO");
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void conLaBanderaApagadaNingunaEscrituraTocaLaBase() {
		var servicio = servicio(false);
		var datos = DatosSolicitud.NINGUNA;
		codigo(() -> servicio.guardarCabecera(admin, competencia, cabecera, datos), "COMPETENCIAS_DESHABILITADAS");
		codigo(() -> servicio.guardarPredeterminado(admin, FuncionResponsable.DELEGADO, responsable, datos),
				"COMPETENCIAS_DESHABILITADAS");
		codigo(() -> servicio.guardarReemplazo(admin, competencia, FuncionResponsable.DELEGADO, responsable, datos),
				"COMPETENCIAS_DESHABILITADAS");
		codigo(() -> servicio.quitarReemplazo(admin, competencia, FuncionResponsable.DELEGADO, 1, datos),
				"COMPETENCIAS_DESHABILITADAS");
		verifyNoInteractions(jdbc, auditoria);
	}
}
