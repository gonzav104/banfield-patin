package com.banfieldpatin.backend.familias.solicitudes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudResponsabilidadDtos.Alta;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class SolicitudesResponsabilidadesServiceTest {
	private final SolicitudesResponsabilidadesRepository repo = mock(SolicitudesResponsabilidadesRepository.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final LockTimeoutVinculos bloqueo = mock(LockTimeoutVinculos.class);
	private final UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Rol.FAMILIA);
	private final UUID id = UUID.randomUUID();
	private final Alta alta = new Alta(UUID.randomUUID(), UUID.randomUUID(), TipoVinculoTutor.MADRE);
	private final DatosSolicitud origen = new DatosSolicitud(null, null);

	@Test
	void apagadaFallaCerradaParaTodasLasOperacionesSinAccesoARepositorio() {
		var servicio = servicio(false);
		for (org.assertj.core.api.ThrowableAssert.ThrowingCallable accion : java.util.List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
				() -> servicio.listar(actor, Pagina.pedir(0, 20)), () -> servicio.consultar(actor, id),
				() -> servicio.crear(actor, id, alta, origen), () -> servicio.corregir(actor, id, null, origen),
				() -> servicio.cancelar(actor, id, 0, origen))) {
			assertThatThrownBy(accion).isInstanceOfSatisfying(ExcepcionNegocio.class, e -> {
				assertThat(e.getEstado().value()).isEqualTo(503);
				assertThat(e.getCodigo()).isEqualTo("AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO");
			});
		}
		verifyNoInteractions(repo, bloqueo, auditoria);
	}

	@Test
	void altaNuevaAuditaUnaVezYReplayConservaResultadoSinRepetirElEvento() {
		var servicio = servicio(true);
		when(repo.crear(eq(actor), eq(id), eq(alta), any(), any())).thenReturn(
				new SolicitudesResponsabilidadesRepository.ResultadoCreacion("CREADA", id, Estado.PENDIENTE, 201),
				new SolicitudesResponsabilidadesRepository.ResultadoCreacion("REPLAY", id, Estado.PENDIENTE, 201));
		var original = servicio.crear(actor, id, alta, origen);
		assertThat(servicio.crear(actor, id, alta, origen)).isEqualTo(original);
		verify(auditoria).registrar(argThat(e -> e.accion() == AccionAuditoria.SOLICITUD_RESPONSABILIDAD_CREADA
				&& e.detalle().isEmpty() && e.recursoId().equals(id)));
	}

	@Test
	void configuracionNoPuedeRebasarLaCapacidadFisica() {
		assertThatThrownBy(() -> new SolicitudesResponsabilidadesPropiedades(true, 101, 100, 30))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SolicitudesResponsabilidadesPropiedades(true, 5, 1001, 30))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SolicitudesResponsabilidadesPropiedades(true, 5, 100, 366))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private SolicitudesResponsabilidadesService servicio(boolean habilitado) {
		return new SolicitudesResponsabilidadesService(repo,
				new SolicitudesResponsabilidadesPropiedades(habilitado, 5, 100, 30), bloqueo, auditoria);
	}
}
