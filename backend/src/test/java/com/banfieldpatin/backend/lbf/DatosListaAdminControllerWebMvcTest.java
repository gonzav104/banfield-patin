package com.banfieldpatin.backend.lbf;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

@WebMvcTest(controllers = DatosListaAdminController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class DatosListaAdminControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	DatosListaAdminService servicio;

	private final String club = "/api/admin/lista-buena-fe/responsables";
	private final String datos = "/api/admin/competencias/" + UUID.randomUUID() + "/lista-buena-fe/datos";

	private Cookie sesion(Rol rol) {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), rol, UUID.randomUUID(),
				rol == Rol.FAMILIA ? UUID.randomUUID() : null));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder req) throws Exception {
		Cookie x = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	@Test
	void sinSesionOConRolFamiliaNoEntra() throws Exception {
		for (String ruta : List.of(club, datos)) {
			mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
			mvc.perform(get(ruta).cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void escribirExigeCsrf() throws Exception {
		mvc.perform(put(club + "/DELEGADO").cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"apellido\":\"A\",\"nombre\":\"B\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isForbidden());
		verifyNoInteractions(servicio);
	}

	@Test
	void rechazaDatosInvalidosOCamposDesconocidos() throws Exception {
		for (String cuerpo : List.of("{\"apellido\":\" \",\"nombre\":\"B\",\"versionEsperada\":\"0\"}",
				"{\"apellido\":\"A\",\"nombre\":\"B\",\"dni\":\"abc\",\"versionEsperada\":\"0\"}",
				"{\"apellido\":\"A\",\"nombre\":\"B\",\"fechaNacimiento\":\"2999-01-01\",\"versionEsperada\":\"0\"}",
				"{\"apellido\":\"A\",\"nombre\":\"B\",\"fechaNacimiento\":\"1800-01-01\",\"versionEsperada\":\"0\"}",
				"{\"apellido\":\"A\",\"nombre\":\"B\"}",
				"{\"apellido\":\"A\",\"nombre\":\"B\",\"versionEsperada\":\"0\",\"firma\":\"x\"}")) {
			mvc.perform(conCsrf(put(club + "/DELEGADO").cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON)
					.content(cuerpo))).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}
}
