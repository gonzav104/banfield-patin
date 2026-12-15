package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** Rechazos de F6-4 que ocurren antes de tocar la base: rol y bandera. */
class ConsolidadoAdminServiceTest {

	private final JdbcClient jdbc = mock(JdbcClient.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final UsuarioAutenticado admin = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
	private final UsuarioAutenticado familia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(),
			UUID.randomUUID(), Rol.FAMILIA);
	private final RespuestaAdminSolicitud pedido = new RespuestaAdminSolicitud(RespuestaFamilia.PARTICIPA, "Avisó", 0L);

	private ConsolidadoAdminService servicio(boolean habilitado) {
		return new ConsolidadoAdminService(jdbc, auditoria,
				new CompetenciasPropiedades(habilitado, Duration.ofSeconds(3)));
	}

	private static void codigo(Runnable accion, String codigo) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ExcepcionNegocio.class,
				e -> assertThat(e.getCodigo()).isEqualTo(codigo));
	}

	@Test
	void conLaBanderaApagadaNoSeRegistranRespuestasNiSeTocaLaBase() {
		codigo(() -> servicio(false).responder(admin, UUID.randomUUID(), UUID.randomUUID(), pedido,
				DatosSolicitud.NINGUNA), "COMPETENCIAS_DESHABILITADAS");
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void unaFamiliaNoOperaAunqueLlegueAlServicio() {
		var servicio = servicio(true);
		var id = UUID.randomUUID();
		codigo(() -> servicio.consolidado(familia, id, null, false, Pagina.pedir(0, 20)), "ACCESO_DENEGADO");
		codigo(() -> servicio.responder(familia, id, id, pedido, DatosSolicitud.NINGUNA), "ACCESO_DENEGADO");
		codigo(() -> servicio.historial(familia, id, id, Pagina.pedir(0, 20)), "ACCESO_DENEGADO");
		verifyNoInteractions(jdbc, auditoria);
	}
}
