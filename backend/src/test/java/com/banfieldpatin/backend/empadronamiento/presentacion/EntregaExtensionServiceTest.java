package com.banfieldpatin.backend.empadronamiento.presentacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService.Pedido;
import com.banfieldpatin.backend.documentos.descarga.DescargaDocumentoService.Verificado;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

/** U22-8 T8-4: un documento solo sale con el envío habilitado y por el titular que figura en el paquete. */
class EntregaExtensionServiceTest {

	private final PreparacionFederativaService preparacion = mock(PreparacionFederativaService.class);
	private final DescargaDocumentoService descargas = mock(DescargaDocumentoService.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final EmpadronamientoPropiedades propiedades = mock(EmpadronamientoPropiedades.class);
	private final EntregaExtensionService servicio = new EntregaExtensionService(preparacion, descargas, auditoria,
			propiedades, new FormulariosFederativosPropiedades("", ""), mock(PlatformTransactionManager.class));

	private final UsuarioAutenticado admin = mock(UsuarioAutenticado.class);
	private final UUID deportista = UUID.randomUUID();
	private final UUID temporada = UUID.randomUUID();
	private final UUID envio = UUID.randomUUID();
	private final UUID tutor = UUID.randomUUID();
	private final UUID documento = UUID.randomUUID();

	private void paquete(String estadoEnvio, boolean listo) {
		when(admin.rol()).thenReturn(Rol.ADMIN);
		when(propiedades.habilitado()).thenReturn(true);
		var archivo = new PaqueteFederativo.Archivo(documento, null, tutor, "1");
		var seccion = new PaqueteFederativo.Seccion("Datos Padres",
				List.of(new PaqueteFederativo.Campo("documento.DNI_TUTOR_MADRE_FRENTE", "Frente", null, true, archivo)));
		when(preparacion.armar(admin.escuelaId(), deportista, temporada, TramiteFederativo.EMPADRONAMIENTO))
				.thenReturn(new PaqueteFederativo(TramiteFederativo.EMPADRONAMIENTO, 2026, "AG_Padron_2026", "url",
						"LISTO_PARA_PRESENTAR", List.of(seccion), List.of(), List.of(), List.of(), List.of(), List.of(), "h",
						listo, new EnvioFederativo(envio, estadoEnvio, "0", Instant.EPOCH, Instant.EPOCH, null, null, false)));
	}

	private Verificado pedir() {
		var entregado = new java.util.concurrent.atomic.AtomicReference<Verificado>();
		try {
			servicio.entregarDocumento(admin, deportista, temporada, TramiteFederativo.EMPADRONAMIENTO, envio, documento,
					null, entregado::set);
		} catch (java.io.IOException ex) {
			throw new java.io.UncheckedIOException(ex);
		}
		return entregado.get();
	}

	@Test
	void mientrasSeEscribeUnDocumentoNoSeEntregaOtro() throws Exception {
		paquete("EN_ENVIO", true);
		when(descargas.leerVerificados(any(), any(), anyLong(), any()))
				.thenReturn(List.of(new Verificado(documento, "dni.jpg", new byte[] { 1 })));

		servicio.entregarDocumento(admin, deportista, temporada, TramiteFederativo.EMPADRONAMIENTO, envio, documento, null,
				v -> assertThatThrownBy(this::pedir).hasMessageContaining("descargas en curso"));
		assertThat(pedir()).isNotNull();
	}

	@Test
	void entregaElDocumentoDelTutorPorSuTitular() {
		paquete("EN_ENVIO", true);
		var verificado = new Verificado(documento, "dni.jpg", new byte[] { 1 });
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<Pedido>> pedidos = ArgumentCaptor.forClass(List.class);
		when(descargas.leerVerificados(any(), pedidos.capture(), anyLong(), any())).thenReturn(List.of(verificado));

		assertThat(pedir()).isSameAs(verificado);
		assertThat(pedidos.getValue()).containsExactly(new Pedido(true, tutor, documento));
		verify(auditoria).registrar(any());
	}

	@Test
	void sinEnvioHabilitadoOSinRequisitosNoSeLeeNingunDocumento() {
		for (String estado : List.of("INCIERTO", "CONFIRMADO", "ANULADO")) {
			paquete(estado, true);
			assertThatThrownBy(this::pedir).isInstanceOf(ExcepcionNegocio.class);
		}
		paquete("EN_ENVIO", false);
		assertThatThrownBy(this::pedir).isInstanceOf(ExcepcionNegocio.class);
		paquete("EN_ENVIO", true);
		when(propiedades.habilitado()).thenReturn(false);
		assertThatThrownBy(this::pedir).isInstanceOf(ExcepcionNegocio.class);
		verify(descargas, never()).leerVerificados(any(), any(), anyLong(), any());
	}
}
