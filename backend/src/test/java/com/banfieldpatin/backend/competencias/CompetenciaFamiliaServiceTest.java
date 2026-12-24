package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

class CompetenciaFamiliaServiceTest {

	private final JdbcClient jdbc = mock(JdbcClient.class);
	private final AuditoriaService auditoria = mock(AuditoriaService.class);
	private final CompetenciaFamiliaService apagado = new CompetenciaFamiliaService(jdbc, auditoria,
			new CompetenciasPropiedades(false, Duration.ofSeconds(3)));
	private final UsuarioAutenticado familia = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(),
			UUID.randomUUID(), Rol.FAMILIA);
	private final RespuestaSolicitud pedido = new RespuestaSolicitud(RespuestaFamilia.PARTICIPA, 0L);

	@Test
	void apagadoLasLecturasNoTraenDatosNiTocanLaBase() {
		var pagina = apagado.listar(familia, SituacionFamilia.PENDIENTES, Pagina.pedir(0, 20));
		assertThat(pagina.habilitado()).isFalse();
		assertThat(pagina.contenido()).isEmpty();
		assertThat(pagina.totalElementos()).isZero();
		assertThat(pagina.resumen()).isNull();
		var detalle = apagado.obtener(familia, UUID.randomUUID());
		assertThat(detalle.habilitado()).isFalse();
		assertThat(detalle.competencia()).isNull();
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void apagadoResponderDa503SinTocarLaBase() {
		assertThatThrownBy(() -> apagado.responder(familia, 0L, UUID.randomUUID(), UUID.randomUUID(), pedido,
				DatosSolicitud.NINGUNA)).isInstanceOfSatisfying(ExcepcionNegocio.class, e -> {
					assertThat(e.getEstado().value()).isEqualTo(503);
					assertThat(e.getCodigo()).isEqualTo("COMPETENCIAS_DESHABILITADAS");
				});
		verifyNoInteractions(jdbc, auditoria);
	}

	@Test
	void unaCuentaQueNoEsDeFamiliaNoPasaNiConElModuloApagado() {
		var admin = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
		assertThatThrownBy(() -> apagado.listar(admin, null, Pagina.pedir(0, 20)))
				.isInstanceOfSatisfying(ExcepcionNegocio.class, e -> assertThat(e.getCodigo()).isEqualTo("ACCESO_DENEGADO"));
		verifyNoInteractions(jdbc, auditoria);
	}
}
