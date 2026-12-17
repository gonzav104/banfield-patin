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

@WebMvcTest(controllers = ListaBuenaFeController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class ListaBuenaFeControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	ListaBuenaFeService servicio;

	private final String base = "/api/admin/competencias/" + UUID.randomUUID() + "/lista-buena-fe";
	private final String ajuste = base + "/categorias/" + UUID.randomUUID();

	private Cookie sesion(Rol rol) {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), rol, UUID.randomUUID(),
				rol == Rol.FAMILIA ? UUID.randomUUID() : null));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder req) throws Exception {
		Cookie x = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	@Test
	void soloAdminConCsrf() throws Exception {
		mvc.perform(get(base + "/vista-previa")).andExpect(status().isUnauthorized());
		mvc.perform(get(base + "/vista-previa").cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		mvc.perform(put(ajuste).cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoria\":\"MAYOR\",\"versionEsperada\":\"0\"}")).andExpect(status().isForbidden());
		verifyNoInteractions(servicio);
	}

	@Test
	void laRespuestaNuncaLlevaElDniCompletoDeUnDeportista() throws Exception {
		org.mockito.Mockito.when(servicio.vistaPrevia(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
				.thenReturn(ListasDePrueba.lista(com.banfieldpatin.backend.competencias.TipoCompetencia.APM, 1));
		var lectura = get(base + "/vista-previa").cookie(sesion(Rol.ADMIN));
		var cambio = conCsrf(put(ajuste).cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoria\":null,\"versionEsperada\":\"0\"}"));
		for (var pedido : List.of(lectura, cambio)) {
			String cuerpo = mvc.perform(pedido).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			org.assertj.core.api.Assertions.assertThat(cuerpo).contains("\"dniEnmascarado\":\"•••••001\"")
					.doesNotContain("40000001");
		}
	}

	@Test
	void laCategoriaSoloAdmiteSusNombres() throws Exception {
		for (String cuerpo : List.of("{\"categoria\":0,\"versionEsperada\":\"0\"}",
				"{\"categoria\":\"TRANSICION\",\"versionEsperada\":\"0\"}", "{\"categoria\":\"MAYOR\"}",
				"{\"categoria\":\"MAYOR\",\"versionEsperada\":\"0\",\"motivo\":\"x\"}")) {
			mvc.perform(conCsrf(put(ajuste).cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON)
					.content(cuerpo))).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}
}
