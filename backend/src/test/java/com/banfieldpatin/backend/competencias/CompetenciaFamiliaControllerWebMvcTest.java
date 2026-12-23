package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.competencias.dto.CompetenciasDeFamilia;
import com.banfieldpatin.backend.competencias.dto.DeportistaConvocado;
import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ResumenCompetenciasFamilia;
import com.banfieldpatin.backend.compartido.RelojConfig;
import com.banfieldpatin.backend.compartido.error.ManejadorGlobalErrores;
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

@WebMvcTest(controllers = CompetenciaFamiliaController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class CompetenciaFamiliaControllerWebMvcTest {

	private static final String BASE = "/api/familia/competencias";

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	CompetenciaFamiliaService servicio;

	private final UUID escuela = UUID.randomUUID();
	private final UUID familia = UUID.randomUUID();
	private final UUID usuario = UUID.randomUUID();
	private final UUID id = UUID.randomUUID();
	private final UUID deportista = UUID.randomUUID();
	private final String ruta = BASE + "/" + id + "/deportistas/" + deportista + "/respuesta";

	private Cookie familia() {
		return new Cookie("BP_SESION", tokens.emitir(usuario, Rol.FAMILIA, escuela, familia));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder pedido) throws Exception {
		MockHttpServletResponse r = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse();
		Cookie x = r.getCookie("XSRF-TOKEN");
		return pedido.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	private MockHttpServletRequestBuilder responder(String cuerpo) throws Exception {
		return conCsrf(put(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	@Test
	void elListadoUsaLaSesionAcotaLaPaginaYNoSeCachea() throws Exception {
		when(servicio.listar(any(), any(), any())).thenReturn(new CompetenciasDeFamilia(true, List.of(), 0, 100, 0,
				new ResumenCompetenciasFamilia(1, 2, 3, 4, 5)));
		mvc.perform(get(BASE + "?page=-1&size=999&familiaId=" + UUID.randomUUID()).cookie(familia()))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.habilitado").value(true))
				.andExpect(jsonPath("$.resumen.pendientes").value(1)).andExpect(jsonPath("$.resumen.historial").value(4))
				.andExpect(jsonPath("$.resumen.respuestasPendientes").value(5));
		var u = ArgumentCaptor.forClass(UsuarioAutenticado.class);
		var p = ArgumentCaptor.forClass(Pageable.class);
		verify(servicio).listar(u.capture(), isNull(), p.capture());
		assertThat(u.getValue()).isEqualTo(new UsuarioAutenticado(usuario, escuela, familia, Rol.FAMILIA));
		assertThat(p.getValue().getPageNumber()).isZero();
		assertThat(p.getValue().getPageSize()).isEqualTo(100);
	}

	@Test
	void laSituacionEsOpcionalYCerrada() throws Exception {
		when(servicio.listar(any(), any(), any())).thenReturn(new CompetenciasDeFamilia(false, List.of(), 0, 20, 0, null));
		mvc.perform(get(BASE + "?situacion=CERRADAS").cookie(familia())).andExpect(status().isOk())
				.andExpect(jsonPath("$.resumen").doesNotExist());
		verify(servicio).listar(any(), org.mockito.ArgumentMatchers.eq(SituacionFamilia.CERRADAS), any());
		mvc.perform(get(BASE + "?situacion=OTRA").cookie(familia())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
	}

	@Test
	void responderEntregaLaRespuestaYLaVersionAlServicio() throws Exception {
		when(servicio.responder(any(), org.mockito.ArgumentMatchers.anyLong(), any(), any(), any(), any())).thenReturn(
				new DeportistaConvocado(deportista, "Ana", "Alvarez", EstadoInscripcion.PARTICIPA, true, true, "1"));
		mvc.perform(responder("{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":\"0\"}").cookie(familia()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1"));
		var pedido = ArgumentCaptor.forClass(RespuestaSolicitud.class);
		verify(servicio).responder(any(), org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.eq(id), org.mockito.ArgumentMatchers.eq(deportista),
				pedido.capture(), any());
		assertThat(pedido.getValue()).isEqualTo(new RespuestaSolicitud(RespuestaFamilia.PARTICIPA, 0L));
	}

	@Test
	void sinSesionDa401YOtroRolDa403() throws Exception {
		mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mvc.perform(get(BASE + "/" + id)).andExpect(status().isUnauthorized());
		mvc.perform(responder("{}")).andExpect(status().isUnauthorized());
		Cookie admin = new Cookie("BP_SESION", tokens.emitir(usuario, Rol.ADMIN, escuela, null));
		mvc.perform(get(BASE).cookie(admin)).andExpect(status().isForbidden());
		mvc.perform(responder("{}").cookie(admin)).andExpect(status().isForbidden());
		verifyNoInteractions(servicio);
	}

	@Test
	void responderSinCsrfDa403() throws Exception {
		mvc.perform(put(ruta).cookie(familia()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verifyNoInteractions(servicio);
	}

	@Test
	void elCuerpoEsEstrictoYNoAdmiteTextoLibre() throws Exception {
		for (String cuerpo : List.of("{}", "{\"respuesta\":\"PARTICIPA\"}", "{\"versionEsperada\":\"0\"}",
				"{\"respuesta\":\"SIN_RESPONDER\",\"versionEsperada\":\"0\"}",
				"{\"respuesta\":0,\"versionEsperada\":\"0\"}",
				"{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":0}",
				"{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":\"-1\"}",
				"{\"respuesta\":\"PARTICIPA\",\"versionEsperada\":\"0\",\"observaciones\":\"hola\"}")) {
			mvc.perform(responder(cuerpo).cookie(familia())).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}
}
