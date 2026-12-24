package com.banfieldpatin.backend.lbf;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

@WebMvcTest(controllers = ListaVersionController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class ListaVersionControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	ListaVersionService servicio;

	private static final byte[] TODOS_LOS_BYTES = new byte[256];
	static {
		for (int i = 0; i < TODOS_LOS_BYTES.length; i++) {
			TODOS_LOS_BYTES[i] = (byte) i;
		}
	}

	private final String base = "/api/admin/competencias/" + UUID.randomUUID() + "/lista-buena-fe";

	private Cookie sesion(Rol rol) {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), rol, UUID.randomUUID(),
				rol == Rol.FAMILIA ? UUID.randomUUID() : null));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder req) throws Exception {
		Cookie x = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	@Test
	void soloAdminConCsrfYArchivoSinCache() throws Exception {
		mvc.perform(get(base + "/versiones")).andExpect(status().isUnauthorized());
		mvc.perform(get(base + "/versiones/1/archivo").cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		mvc.perform(post(base + "/borrador").cookie(sesion(Rol.ADMIN))).andExpect(status().isForbidden());
		// La descarga también exige CSRF aunque sea una lectura.
		mvc.perform(get(base + "/versiones/1/archivo").cookie(sesion(Rol.ADMIN))).andExpect(status().isForbidden());
		verifyNoInteractions(servicio);
		org.mockito.Mockito.when(servicio.borrador(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
				.thenReturn(new ListaVersionService.Archivo("lista.xlsx", TODOS_LOS_BYTES));
		org.mockito.Mockito.when(servicio.descargar(org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(1), org.mockito.ArgumentMatchers.any()))
				.thenReturn(new ListaVersionService.Archivo("lista.xlsx", TODOS_LOS_BYTES));
		// Los bytes salen intactos: ninguna conversión de texto en el camino, ni del borrador ni de la versión.
		for (var pedido : List.of(post(base + "/borrador"), get(base + "/versiones/1/archivo"))) {
			mvc.perform(conCsrf(pedido.cookie(sesion(Rol.ADMIN)))).andExpect(status().isOk())
					.andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(header().string("Content-Type", ListaVersionService.TIPO_XLSX))
					.andExpect(header().string("Content-Disposition", "attachment; filename=\"lista.xlsx\""))
					.andExpect(content().bytes(TODOS_LOS_BYTES));
		}
	}

	@Test
	void confirmarExigeLaRevision() throws Exception {
		for (String cuerpo : List.of("{}", "{\"revision\":\"x\"}", "{\"revision\":1}",
				"{\"revision\":\"" + "a".repeat(64) + "\",\"numero\":2}")) {
			mvc.perform(conCsrf(post(base + "/versiones").cookie(sesion(Rol.ADMIN))
					.contentType(MediaType.APPLICATION_JSON).content(cuerpo))).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}
}
