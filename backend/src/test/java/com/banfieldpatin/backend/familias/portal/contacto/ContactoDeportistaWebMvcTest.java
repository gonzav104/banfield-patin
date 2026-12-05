package com.banfieldpatin.backend.familias.portal.contacto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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

/** U21-BIS C5-1 web layer: role, CSRF, closed body without echo, no caching and the family taken from the token. */
@WebMvcTest(controllers = ContactoDeportistaController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class ContactoDeportistaWebMvcTest {

	private static final String CUERPO = "{\"localidad\":\"Banfield\",\"versionEsperada\":\"3\"}";

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	ContactoDeportistaService servicio;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID usuarioId = UUID.randomUUID();
	private final UUID familiaId = UUID.randomUUID();
	private final UUID deportistaId = UUID.randomUUID();
	private final String ruta = "/api/familia/deportistas/" + deportistaId + "/contacto";

	@Test
	void laFamiliaLeeYEscribeConSuTokenSinCache() throws Exception {
		var respuesta = new ContactoDeportista(true, true, null, null, "Banfield", null, null, null, "4");
		when(servicio.consultar(any(), eq(deportistaId))).thenReturn(respuesta);
		when(servicio.actualizar(any(), eq(deportistaId), any(), any())).thenReturn(respuesta);
		var familia = new UsuarioAutenticado(usuarioId, escuelaId, familiaId, Rol.FAMILIA);

		mvc.perform(get(ruta).cookie(familia())).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.version").value("4"));
		mvc.perform(escribir(familia(), CUERPO)).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"));

		verify(servicio).consultar(familia, deportistaId);
		verify(servicio).actualizar(eq(familia), eq(deportistaId),
				eq(new ContactoActualizacion(null, null, "Banfield", null, null, null, 3L)), any());
	}

	@Test
	void sinSesionSinCsrfComoAdminOConCuerpoAbiertoNoLlegaAlServicio() throws Exception {
		mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
		mvc.perform(get(ruta).cookie(admin())).andExpect(status().isForbidden());
		mvc.perform(put(ruta).cookie(familia()).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isForbidden());
		mvc.perform(escribir(admin(), CUERPO)).andExpect(status().isForbidden());
		for (String cuerpo : new String[] { "{\"emailFederativo\":\"secreto-9\",\"versionEsperada\":\"0\"}",
				"{\"domicilio\":\"secreto-9\\n\\u0000x\",\"versionEsperada\":\"0\"}", "{\"domicilio\":\"secreto-9\"}",
				"{\"domicilio\":\"secreto-9\",\"versionEsperada\":\"-1\"}" }) {
			assertThat(mvc.perform(escribir(familia(), cuerpo)).andExpect(status().isBadRequest()).andReturn().getResponse()
					.getContentAsString()).doesNotContain("secreto-9");
		}
		verifyNoInteractions(servicio);
	}

	private Cookie familia() {
		return new Cookie("BP_SESION", tokens.emitir(usuarioId, Rol.FAMILIA, escuelaId, familiaId));
	}

	private Cookie admin() {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), Rol.ADMIN, escuelaId, null));
	}

	private MockHttpServletRequestBuilder escribir(Cookie sesion, String cuerpo) throws Exception {
		Cookie x = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return put(ruta).cookie(x, sesion).header("X-XSRF-TOKEN", x.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content(cuerpo);
	}
}
