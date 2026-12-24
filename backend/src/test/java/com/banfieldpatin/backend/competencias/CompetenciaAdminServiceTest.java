package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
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
		return new CompetenciaAdminService(jdbc, auditoria, new CompetenciasPropiedades(habilitado, Duration.ofSeconds(3)),
				Clock.systemUTC());
	}

	private static CompetenciaSolicitud solicitud(String fecha, String limite) {
		return new CompetenciaSolicitud(UUID.randomUUID(), "Copa", TipoCompetencia.APM, "San Pedro", LocalDate.parse(fecha),
				Instant.parse(limite), null);
	}

	private static CompetenciaActualizacion actualizacion(String fecha, String limite) {
		return new CompetenciaActualizacion(UUID.randomUUID(), "Copa", TipoCompetencia.APM, "San Pedro",
				LocalDate.parse(fecha), Instant.parse(limite), null, 0L, null);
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
		codigo(() -> servicio.listar(familia, null, null, null, true, Pagina.pedir(0, 20)), "ACCESO_DENEGADO");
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

	@Test
	void conLaBanderaApagadaTampocoSeConvocaNiCambiaElEstado() {
		var servicio = servicio(false);
		var convocatorias = new ConvocatoriaAdminService(jdbc, auditoria,
				new CompetenciasPropiedades(false, Duration.ofSeconds(3)));
		UUID id = UUID.randomUUID();
		var sinDatos = DatosSolicitud.NINGUNA;
		for (Runnable escritura : List.<Runnable>of(() -> servicio.publicar(admin, id, 0, sinDatos),
				() -> servicio.cerrar(admin, id, 0, sinDatos), () -> servicio.finalizar(admin, id, 0, sinDatos),
				() -> servicio.cancelar(admin, id, 0, "x", sinDatos),
				() -> convocatorias.convocar(admin, id, List.of(id), sinDatos),
				() -> convocatorias.convocarTodos(admin, id, sinDatos),
				() -> convocatorias.desconvocar(admin, id, id, new Desconvocatoria(0L, null), sinDatos))) {
			codigo(escritura, "COMPETENCIAS_DESHABILITADAS");
		}
		for (Runnable accion : List.<Runnable>of(() -> servicio.publicar(familia, id, 0, sinDatos),
				() -> servicio.historial(familia, id, Pagina.pedir(0, 20)),
				() -> convocatorias.candidatos(familia, id, Pagina.pedir(0, 20)),
				() -> convocatorias.listar(familia, id, Pagina.pedir(0, 20)),
				() -> convocatorias.convocarTodos(familia, id, sinDatos))) {
			codigo(accion, "ACCESO_DENEGADO");
		}
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void soloSeConvocaAUnDeportistaActivoConFilaActiva() {
		assertThat(ConvocatoriaAdminService.motivo(true, "ACTIVO")).isNull();
		assertThat(ConvocatoriaAdminService.motivo(false, "ACTIVO")).isEqualTo(MotivoOmision.DEPORTISTA_INACTIVO);
		assertThat(ConvocatoriaAdminService.motivo(true, null)).isEqualTo(MotivoOmision.SIN_TEMPORADA);
		assertThat(ConvocatoriaAdminService.motivo(true, "INACTIVO")).isEqualTo(MotivoOmision.ESTADO_INACTIVO);
		assertThat(ConvocatoriaAdminService.motivo(true, "SUSPENDIDO")).isEqualTo(MotivoOmision.ESTADO_SUSPENDIDO);
	}
}
