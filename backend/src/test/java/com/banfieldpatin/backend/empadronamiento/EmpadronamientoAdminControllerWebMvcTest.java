package com.banfieldpatin.backend.empadronamiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.compartido.RelojConfig;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.error.ManejadorGlobalErrores;
import com.banfieldpatin.backend.empadronamiento.dto.EmpadronamientoDetalle;
import com.banfieldpatin.backend.empadronamiento.dto.TransicionEmpadronamiento;
import com.banfieldpatin.backend.seguridad.CookieBearerTokenResolver;
import com.banfieldpatin.backend.seguridad.CookieSesion;
import com.banfieldpatin.backend.seguridad.JwtConfig;
import com.banfieldpatin.backend.seguridad.ManejadorAccesoDenegadoJson;
import com.banfieldpatin.backend.seguridad.PuntoEntradaJson;
import com.banfieldpatin.backend.seguridad.SeguridadConfig;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.seguridad.SesionVigenteDePrueba;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

@WebMvcTest(controllers = EmpadronamientoAdminController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class EmpadronamientoAdminControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	EmpadronamientoAdminService servicio;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID adminId = UUID.randomUUID();
	private final UUID deportistaId = UUID.randomUUID();
	private final UUID temporadaId = UUID.randomUUID();
	private final String base = "/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId + "/empadronamiento";

	private Cookie admin() {
		return new Cookie("BP_SESION", tokens.emitir(adminId, Rol.ADMIN, escuelaId, null));
	}

	private Cookie familia() {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), Rol.FAMILIA, escuelaId, UUID.randomUUID()));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder req) throws Exception {
		MockHttpServletResponse r = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse();
		Cookie x = r.getCookie("XSRF-TOKEN");
		return req.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	private MockHttpServletRequestBuilder transicion(String json) throws Exception {
		return conCsrf(post(base + "/transicion").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private EmpadronamientoDetalle detalle(String estado, String version) {
		return new EmpadronamientoDetalle(UUID.randomUUID(), deportistaId, temporadaId, estado, version, null, null, null,
				null, null, List.of());
	}

	@Test
	void abrirDa201ConLocationYUsaLaEscuelaYElActorDeLaSesion() throws Exception {
		when(servicio.abrir(any(), eq(deportistaId), eq(temporadaId), any())).thenReturn(detalle("PENDIENTE", "0"));
		mvc.perform(conCsrf(post(base)).cookie(admin())).andExpect(status().isCreated())
				.andExpect(header().string("Location", base)).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.version").value("0"));
		ArgumentCaptor<UsuarioAutenticado> actor = ArgumentCaptor.forClass(UsuarioAutenticado.class);
		verify(servicio).abrir(actor.capture(), eq(deportistaId), eq(temporadaId), any());
		assertThat(actor.getValue().id()).isEqualTo(adminId);
		assertThat(actor.getValue().escuelaId()).isEqualTo(escuelaId);
	}

	@Test
	void transicionarPasaLaAccionLaVersionYLaObservacion() throws Exception {
		when(servicio.transicionar(any(), eq(deportistaId), eq(temporadaId), any(), any()))
				.thenReturn(detalle("OBSERVADO", "4"));
		mvc.perform(transicion("{\"accion\":\"REGISTRAR_OBSERVACION\",\"versionEsperada\":\"3\",\"observacion\":\"Falta firma\"}")
				.cookie(admin())).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OBSERVADO"));
		ArgumentCaptor<TransicionEmpadronamiento> pedido = ArgumentCaptor.forClass(TransicionEmpadronamiento.class);
		verify(servicio).transicionar(any(), eq(deportistaId), eq(temporadaId), pedido.capture(), any());
		assertThat(pedido.getValue()).isEqualTo(
				new TransicionEmpadronamiento(AccionEmpadronamiento.REGISTRAR_OBSERVACION, "3", "Falta firma"));
	}

	@Test
	void cuerposInvalidosDan400SinLlegarAlServicio() throws Exception {
		for (String json : List.of("{}", "{\"accion\":\"EMPADRONAR\",\"versionEsperada\":\"0\"}",
				"{\"accion\":\"MARCAR_LISTO\"}", "{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"-1\"}",
				"{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"01\"}",
				"{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\",\"observacion\":\"" + "x".repeat(501) + "\"}")) {
			mvc.perform(transicion(json).cookie(admin())).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void losErroresDelServicioConservanSuCodigo() throws Exception {
		when(servicio.transicionar(any(), any(), any(), any(), any())).thenThrow(new ExcepcionNegocio(HttpStatus.CONFLICT,
				"REQUISITOS_INCOMPLETOS", "El checklist de empadronamiento no está completo."));
		mvc.perform(transicion("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}").cookie(admin()))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("REQUISITOS_INCOMPLETOS"));
		when(servicio.abrir(any(), any(), any(), any())).thenThrow(EmpadronamientoAdminService.deshabilitado());
		mvc.perform(conCsrf(post(base)).cookie(admin())).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
	}

	@Test
	void sinSesionDa401YUnaFamiliaDa403SinLlegarAlServicio() throws Exception {
		for (Cookie sesion : new Cookie[] { null, familia() }) {
			int esperado = sesion == null ? 401 : 403;
			for (MockHttpServletRequestBuilder pedido : List.of(get(base), conCsrf(post(base)),
					transicion("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}"))) {
				mvc.perform(sesion == null ? pedido : pedido.cookie(sesion)).andExpect(status().is(esperado));
			}
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void sinTokenCsrfLasEscriturasDan403() throws Exception {
		mvc.perform(post(base).cookie(admin())).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		mvc.perform(post(base + "/transicion").contentType(MediaType.APPLICATION_JSON)
				.content("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}").cookie(admin()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verifyNoInteractions(servicio);
	}

	@Test
	void noHayBorrado() throws Exception {
		mvc.perform(conCsrf(delete(base)).cookie(admin())).andExpect(status().isMethodNotAllowed());
		verifyNoInteractions(servicio);
	}
}
