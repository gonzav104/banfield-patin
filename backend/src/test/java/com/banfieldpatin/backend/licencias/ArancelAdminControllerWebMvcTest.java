package com.banfieldpatin.backend.licencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.compartido.RelojConfig;
import com.banfieldpatin.backend.compartido.error.ManejadorGlobalErrores;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.licencias.dto.AltaLicencia;
import com.banfieldpatin.backend.licencias.dto.EfectivizacionCambio;
import com.banfieldpatin.backend.licencias.dto.LicenciaDetalle;
import com.banfieldpatin.backend.licencias.dto.LicenciasTemporada;
import com.banfieldpatin.backend.licencias.dto.TransicionLicencia;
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

@WebMvcTest(controllers = ArancelAdminController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
/** Aranceles por HTTP sin base: solo ADMIN con CSRF, tipo e importe validados antes del servicio. */
class ArancelAdminControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	ArancelAdminService servicio;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID temporadaId = UUID.randomUUID();
	private final String base = "/api/admin/temporadas/" + temporadaId + "/aranceles";

	private Cookie sesion(Rol rol) {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), rol, escuelaId, rol == Rol.FAMILIA ? UUID.randomUUID() : null));
	}

	private MockHttpServletRequestBuilder poner(String ruta, String cuerpo) throws Exception {
		MockHttpServletResponse r = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse();
		Cookie x = r.getCookie("XSRF-TOKEN");
		return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(ruta).cookie(x)
				.header("X-XSRF-TOKEN", x.getValue()).contentType(MediaType.APPLICATION_JSON).content(cuerpo);
	}

	@Test
	void configurarPasaTipoEImporteYSoloAdminConCsrf() throws Exception {
		when(servicio.configurar(any(), eq(temporadaId), eq(TipoLicencia.NACIONAL), any(), any()))
				.thenReturn(new com.banfieldpatin.backend.licencias.dto.ArancelesTemporada(temporadaId, List.of()));
		mvc.perform(poner(base + "/NACIONAL", "{\"importe\":\"42000.50\",\"versionEsperada\":\"3\"}").cookie(sesion(Rol.ADMIN)))
				.andExpect(status().isOk());
		verify(servicio).configurar(any(), eq(temporadaId), eq(TipoLicencia.NACIONAL),
				eq(new com.banfieldpatin.backend.licencias.dto.ConfiguracionArancel("42000.50", "3")), any());
		for (String cuerpo : List.of("{}", "{\"importe\":\"12.345\"}", "{\"importe\":\"-1\"}", "{\"importe\":\"1e3\"}",
				"{\"importe\":\"12345678901\"}", "{\"importe\":\"10\",\"versionEsperada\":\"x\"}")) {
			mvc.perform(poner(base + "/NACIONAL", cuerpo).cookie(sesion(Rol.ADMIN))).andExpect(status().isBadRequest());
		}
		mvc.perform(poner(base + "/REGIONAL", "{\"importe\":\"10\"}").cookie(sesion(Rol.ADMIN))).andExpect(status().isBadRequest());
		mvc.perform(poner(base + "/NACIONAL", "{\"importe\":\"10\"}").cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		mvc.perform(get(base).cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(base + "/NACIONAL")
				.contentType(MediaType.APPLICATION_JSON).content("{\"importe\":\"10\"}").cookie(sesion(Rol.ADMIN)))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verify(servicio, org.mockito.Mockito.times(1)).configurar(any(), any(), any(), any(), any());
	}
}
