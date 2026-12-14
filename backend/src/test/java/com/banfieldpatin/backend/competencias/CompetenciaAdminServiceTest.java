package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** Rechazos que ocurren antes de tocar la base: rol, bandera y fechas. */
class CompetenciaAdminServiceTest {

	private final JdbcClient jdbc = mock(JdbcClient.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final UsuarioAutenticado admin = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
	private final UsuarioAutenticado familia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(),
			UUID.randomUUID(), Rol.FAMILIA);

	private CompetenciaAdminService servicio(boolean habilitado) {
		return new CompetenciaAdminService(jdbc, auditoria, new CompetenciasPropiedades(habilitado, Duration.ofSeconds(3)));
	}

	private static CompetenciaSolicitud solicitud(String fecha, String limite) {
		return new CompetenciaSolicitud(UUID.randomUUID(), "Copa", TipoCompetencia.APM, "San Pedro", LocalDate.parse(fecha),
				Instant.parse(limite), null);
	}

	private static CompetenciaActualizacion actualizacion(String fecha, String limite) {
		return new CompetenciaActualizacion(UUID.randomUUID(), "Copa", TipoCompetencia.APM, "San Pedro",
				LocalDate.parse(fecha), Instant.parse(limite), null, 0L);
	}

	private static void codigo(Runnable accion, String codigo) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ExcepcionNegocio.class,
				e -> assertThat(e.getCodigo()).isEqualTo(codigo));
	}

	@Test
	void laBanderaEstaApagadaPorDefectoYCortaLasEscriturasSinTocarLaBase() {
		var servicio = servicio(false);
		var pedido = solicitud("2027-05-10", "2027-05-01T12:00:00Z");
		codigo(() -> servicio.crear(admin, pedido, DatosSolicitud.NINGUNA), "COMPETENCIAS_DESHABILITADAS");
		codigo(() -> servicio.actualizar(admin, UUID.randomUUID(), actualizacion("2027-05-10", "2027-05-01T12:00:00Z"),
				DatosSolicitud.NINGUNA), "COMPETENCIAS_DESHABILITADAS");
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void unaFamiliaNoOperaAunqueLlegueAlServicio() {
		var servicio = servicio(true);
		codigo(() -> servicio.listar(familia, null, null, Pagina.pedir(0, 20)), "ACCESO_DENEGADO");
		codigo(() -> servicio.obtener(familia, UUID.randomUUID()), "ACCESO_DENEGADO");
		codigo(() -> servicio.crear(familia, solicitud("2027-05-10", "2027-05-01T12:00:00Z"), DatosSolicitud.NINGUNA),
				"ACCESO_DENEGADO");
		codigo(() -> servicio.actualizar(familia, UUID.randomUUID(), actualizacion("2027-05-10", "2027-05-01T12:00:00Z"),
				DatosSolicitud.NINGUNA), "ACCESO_DENEGADO");
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void elLimiteNoPuedeCaerDespuesDeLaFechaEnHoraDeArgentina() {
		var servicio = servicio(true);
		// 00:00 del 11 de mayo en Argentina, con la carrera el 10.
		codigo(() -> servicio.crear(admin, solicitud("2027-05-10", "2027-05-11T03:00:00Z"), DatosSolicitud.NINGUNA),
				"VALIDACION");
		codigo(() -> servicio.actualizar(admin, UUID.randomUUID(), actualizacion("2027-05-10", "2027-05-11T03:00:00Z"),
				DatosSolicitud.NINGUNA), "VALIDACION");
		// Fechas fuera de rango: nunca llegan a la base.
		codigo(() -> servicio.crear(admin, solicitud("2101-01-01", "2027-05-01T12:00:00Z"), DatosSolicitud.NINGUNA),
				"VALIDACION");
		codigo(() -> servicio.crear(admin, solicitud("2027-05-10", "1900-01-01T00:00:00Z"), DatosSolicitud.NINGUNA),
				"VALIDACION");
		verifyNoInteractions(jdbc, auditoria);
	}
}
