package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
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

import com.banfieldpatin.backend.competencias.dto.ConsolidadoRespuesta;
import com.banfieldpatin.backend.competencias.dto.EntradaHistorialConvocatoria;
import com.banfieldpatin.backend.competencias.dto.FilaConsolidado;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.competencias.dto.TotalesConvocatoria;
import com.banfieldpatin.backend.compartido.RelojConfig;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.error.ManejadorGlobalErrores;
import com.banfieldpatin.backend.compartido.web.Pagina;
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

@WebMvcTest(controllers = ConsolidadoAdminController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class ConsolidadoAdminControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	ConsolidadoAdminService servicio;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID adminId = UUID.randomUUID();
	private final UUID id = UUID.randomUUID();
	private final UUID convocatoria = UUID.randomUUID();
	private final String base = "/api/admin/competencias/" + id;
	private final String respuesta = base + "/convocatorias/" + convocatoria + "/respuesta";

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

	private FilaConsolidado fila() {
		return new FilaConsolidado(convocatoria, UUID.randomUUID(), "Ana", "Alvarez", EstadoInscripcion.PARTICIPA, true,
				Instant.parse("2027-01-01T00:00:00Z"), Instant.parse("2027-01-02T00:00:00Z"), Rol.ADMIN, "Avisó", null, null,
				"2", List.of(AdvertenciaCompetencia.SIN_APTO_VIGENTE));
	}

	private MockHttpServletRequestBuilder responder(String cuerpo) throws Exception {
		return conCsrf(put(respuesta).contentType(MediaType.APPLICATION_JSON).content(cuerpo)).cookie(admin());
	}

	@Test
	void elConsolidadoDevuelveTotalesYFilasSinDni() throws Exception {
		when(servicio.consolidado(any(), eq(id), eq(EstadoInscripcion.SIN_RESPONDER), eq(false), any())).thenReturn(
				new ConsolidadoRespuesta(id, EstadoCompetencia.ABIERTA, "3", new TotalesConvocatoria(3, 1, 1, 1, 2),
						new Pagina<>(List.of(fila()), 0, 20, 1)));

		mvc.perform(get(base + "/consolidado?respuesta=SIN_RESPONDER").cookie(admin())).andExpect(status().isOk())
				.andExpect(jsonPath("$.totales.convocados").value(3)).andExpect(jsonPath("$.totales.desconvocados").value(2))
				.andExpect(jsonPath("$.version").value("3"))
				.andExpect(jsonPath("$.filas.contenido[0].advertencias[0]").value("SIN_APTO_VIGENTE"))
				.andExpect(jsonPath("$.filas.contenido[0].dni").doesNotExist());
		mvc.perform(get(base + "/consolidado?respuesta=QUIZAS").cookie(admin())).andExpect(status().isBadRequest());
	}

	@Test
	void responderUsaElActorDeLaSesionYRecortaLaObservacion() throws Exception {
		when(servicio.responder(any(), any(), any(), any(), any())).thenReturn(fila());

		mvc.perform(responder("{\"respuesta\":\"PARTICIPA\",\"observacion\":\"  Avisó  \",\"versionEsperada\":\"1\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value("2"));

		var actor = ArgumentCaptor.forClass(UsuarioAutenticado.class);
		var pedido = ArgumentCaptor.forClass(RespuestaAdminSolicitud.class);
		verify(servicio).responder(actor.capture(), eq(id), eq(convocatoria), pedido.capture(), any());
		assertThat(actor.getValue().id()).isEqualTo(adminId);
		assertThat(actor.getValue().escuelaId()).isEqualTo(escuelaId);
		assertThat(pedido.getValue())
				.isEqualTo(new RespuestaAdminSolicitud(RespuestaFamilia.PARTICIPA, "Avisó", 1L));
	}

	@Test
	void sinObservacionVersionORespuestaValidaEsUn400() throws Exception {
		for (String cuerpo : List.of("{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":\"1\"}",
				"{\"respuesta\":\"PARTICIPA\",\"observacion\":\"   \",\"versionEsperada\":\"1\"}",
				"{\"respuesta\":\"PARTICIPA\",\"observacion\":\"" + "x".repeat(501) + "\",\"versionEsperada\":\"1\"}",
				"{\"respuesta\":\"SIN_RESPONDER\",\"observacion\":\"a\",\"versionEsperada\":\"1\"}",
				"{\"respuesta\":\"PARTICIPA\",\"observacion\":\"a\"}",
				"{\"respuesta\":\"PARTICIPA\",\"observacion\":\"a\",\"versionEsperada\":\"1\",\"otro\":1}")) {
			mvc.perform(responder(cuerpo)).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void sinSesionEs401FamiliaEs403YSinCsrfNoSeEscribe() throws Exception {
		String cuerpo = "{\"respuesta\":\"PARTICIPA\",\"observacion\":\"a\",\"versionEsperada\":\"1\"}";
		String historial = base + "/convocatorias/" + convocatoria + "/historial";
		for (String ruta : List.of(base + "/consolidado", historial)) {
			mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
			mvc.perform(get(ruta).cookie(familia())).andExpect(status().isForbidden());
		}
		mvc.perform(conCsrf(put(respuesta).contentType(MediaType.APPLICATION_JSON).content(cuerpo)))
				.andExpect(status().isUnauthorized());
		mvc.perform(conCsrf(put(respuesta).contentType(MediaType.APPLICATION_JSON).content(cuerpo)).cookie(familia()))
				.andExpect(status().isForbidden());
		mvc.perform(put(respuesta).contentType(MediaType.APPLICATION_JSON).content(cuerpo).cookie(admin()))
				.andExpect(status().isForbidden());
		verifyNoInteractions(servicio);
	}

	@Test
	void elHistorialEsPaginadoYLaBanderaApagadaEsUn503() throws Exception {
		when(servicio.historial(any(), eq(id), eq(convocatoria), any())).thenReturn(new Pagina<>(List.of(
				new EntradaHistorialConvocatoria("RESPUESTA", EstadoInscripcion.SIN_RESPONDER, EstadoInscripcion.PARTICIPA,
						adminId, Rol.ADMIN, "Avisó", Instant.parse("2027-01-02T00:00:00Z"))), 0, 20, 1));
		mvc.perform(get(base + "/convocatorias/" + convocatoria + "/historial").cookie(admin()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.contenido[0].evento").value("RESPUESTA"))
				.andExpect(jsonPath("$.contenido[0].actorRol").value("ADMIN"));

		when(servicio.responder(any(), any(), any(), any(), any()))
				.thenThrow(CompetenciaAdminService.deshabilitadas());
		mvc.perform(responder("{\"respuesta\":\"PARTICIPA\",\"observacion\":\"a\",\"versionEsperada\":\"1\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIAS_DESHABILITADAS"));
	}
}
