package com.banfieldpatin.backend.familias.solicitudes;

import java.time.OffsetDateTime;
import java.util.Optional;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.ReferenciasResponsabilidad;
import com.banfieldpatin.backend.familias.solicitudes.dto.ReferenciasResponsabilidad.NombreReferenciaResponsabilidad;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Detalle;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resumen;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.banfieldpatin.backend.compartido.bd.ConexionesResolucionAdmin;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.familias.responsables.ResponsablesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Accion;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Entrada;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Motivo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class ResolucionResponsabilidadServiceTest {
	private final SolicitudesAdminRepository repo = mock(SolicitudesAdminRepository.class);
	private final ConexionesResolucionAdmin conexiones = mock(ConexionesResolucionAdmin.class);
	private final LockTimeoutVinculos lock = mock(LockTimeoutVinculos.class);
	private final PlatformTransactionManager gestor = mock(PlatformTransactionManager.class);
	private final UsuarioAutenticado admin = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
	private final UUID id = UUID.randomUUID();
	private final Entrada confirmar = new Entrada(Accion.CONFIRMAR, 0L, null, null, null);

	@Test
	void sinC4ElDetalleYLaResolucionNoAbrenConexionDedicada() {
		var s = servicio(false, true);
		for (org.assertj.core.api.ThrowableAssert.ThrowingCallable op :
				java.util.List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
						() -> s.consultar(admin, id), () -> s.resolver(admin, id, confirmar))) {
			assertThatThrownBy(op).isInstanceOfSatisfying(ExcepcionNegocio.class, e ->
					assertThat(e.getCodigo()).isEqualTo("AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO"));
		}
		verifyNoInteractions(repo, conexiones, gestor, lock);
	}

	@Test
	void conC4ActivoYAltaApagadaSoloLasAccionesSinVigenciaPasan() {
		var s = servicio(true, false);
		assertThatThrownBy(() -> s.resolver(admin, id, confirmar))
				.isInstanceOfSatisfying(ExcepcionNegocio.class, e ->
						assertThat(e.getCodigo()).isEqualTo("ALTA_RESPONSABLES_DESHABILITADA"));
		verifyNoInteractions(repo, conexiones, gestor, lock);

		var rechazar = new Entrada(Accion.RECHAZAR, 0L, null, Motivo.CONTACTE_AL_CLUB, null);
		when(conexiones.resolver(any())).thenAnswer(inv -> inv.<Supplier<?>>getArgument(0).get());
		when(gestor.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
		when(repo.conexionDeResponsabilidadesAutorizada()).thenReturn(true);
		when(repo.resolverResponsabilidad(admin.escuelaId(), admin.id(), id, rechazar))
				.thenReturn(new SolicitudesAdminRepository.ResolucionC4("OK", Estado.RECHAZADA, 1L, null));
		assertThat(s.resolver(admin, id, rechazar).estado()).isEqualTo(Estado.RECHAZADA);
		var orden = inOrder(repo, lock, gestor);
		orden.verify(gestor).getTransaction(any());
		orden.verify(repo).conexionDeResponsabilidadesAutorizada();
		orden.verify(lock).aplicar();
		orden.verify(repo).resolverResponsabilidad(admin.escuelaId(), admin.id(), id, rechazar);
		orden.verify(gestor).commit(any());
	}

	@Test
	void lasReferenciasSeLeenFueraDeLaConexionDedicadaYSeOmitenSiNoSonAccesibles() {
		var dentro = new java.util.concurrent.atomic.AtomicBoolean();
		when(conexiones.resolver(any())).thenAnswer(inv -> {
			dentro.set(true);
			try {
				return inv.<Supplier<?>>getArgument(0).get();
			} finally {
				dentro.set(false);
			}
		});
		when(gestor.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
		when(repo.conexionDeResponsabilidadesAutorizada()).thenReturn(true);
		var solicitud = new Resumen(id, UUID.randomUUID(), "Familia", Tipo.RESPONSABILIDAD, Estado.PENDIENTE, "0",
				OffsetDateTime.now(), OffsetDateTime.now());
		var tutor = UUID.randomUUID();
		var deportista = UUID.randomUUID();
		when(repo.consultarResponsabilidad(admin.escuelaId(), admin.id(), id)).thenReturn(Optional.of(new Detalle(solicitud,
				UUID.randomUUID(), tutor, deportista, TipoVinculoTutor.MADRE, false, null, null, null, null)));
		var referencias = new ReferenciasResponsabilidad(new NombreReferenciaResponsabilidad("Zulma", "Quiroga"),
				new NombreReferenciaResponsabilidad("Ximena", "Ovejero"));
		when(repo.referenciasResponsabilidad(admin.escuelaId(), solicitud.familiaId(), tutor, deportista)).thenAnswer(inv -> {
			assertThat(dentro).isFalse();
			return Optional.of(referencias);
		}).thenReturn(Optional.empty());

		var detalle = servicio(true, false).consultar(admin, id);
		assertThat(detalle.referencias()).isEqualTo(referencias);
		assertThat(detalle.toString() + referencias + referencias.adulto()).doesNotContain("Zulma", "Quiroga", "Ximena", "Ovejero");
		var json = new tools.jackson.databind.json.JsonMapper();
		when(repo.referenciasResponsabilidad(admin.escuelaId(), solicitud.familiaId(), tutor, deportista))
				.thenReturn(Optional.empty());
		var sin = json.writeValueAsString(servicio(true, false).consultar(admin, id));
		assertThat(sin).doesNotContain("referencias").contains("\"motivoCodigo\":null", "\"resultadoVigenciaId\":null");
	}

	private ResolucionResponsabilidadService servicio(boolean c4, boolean alta) {
		return new ResolucionResponsabilidadService(repo, new SolicitudesResponsabilidadesPropiedades(c4, 5, 100, 30),
				new ResponsablesPropiedades(alta), conexiones, lock, gestor);
	}
}
