package com.banfieldpatin.backend.lbf;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.banfieldpatin.backend.compartido.RelojConfig;
import com.banfieldpatin.backend.compartido.error.ManejadorGlobalErrores;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.lbf.dto.PlantillaEnUso;
import com.banfieldpatin.backend.lbf.dto.PlantillasPorTipo;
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

/** Permisos y forma de los pedidos. La carga completa, con multipart real, está en {@code PlantillasListaHttpDbTest}. */
@WebMvcTest(controllers = PlantillaListaController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class, PuntoEntradaJson.class,
		ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class, ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class PlantillaListaControllerWebMvcTest {

	private static final String BASE = "/api/admin/lista-buena-fe/plantillas";
	private static final String UNA = BASE + "/" + UUID.randomUUID();

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	PlantillaListaService servicio;

	private Cookie sesion(Rol rol) {
		return new Cookie("BP_SESION", tokens.emitir(UUID.randomUUID(), rol, UUID.randomUUID(), rol == Rol.FAMILIA ? UUID.randomUUID() : null));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T conCsrf(T pedido) throws Exception {
		Cookie x = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return pedido.cookie(x).header("X-XSRF-TOKEN", x.getValue());
	}

	@Test
	void soloAdmin() throws Exception {
		String cuerpo = "{\"versionEsperada\":\"0\"}";
		for (var ruta : List.of("", "/disponibles", "/original", "/prueba", "/activacion", "/retiro")) {
			boolean lectura = ruta.isEmpty() || ruta.equals("/disponibles") || ruta.equals("/original");
			String url = ruta.isEmpty() ? BASE + "?temporadaId=" + UUID.randomUUID() : ruta.equals("/disponibles") ? BASE + ruta : UNA + ruta;
			mvc.perform(conCsrf(lectura ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(cuerpo))).andExpect(status().isUnauthorized());
			mvc.perform(conCsrf(lectura ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(cuerpo)).cookie(sesion(Rol.FAMILIA)))
					.andExpect(status().isForbidden());
			if (!ruta.isEmpty() && !ruta.equals("/disponibles")) {
				// La descarga también exige CSRF aunque sea una lectura.
				mvc.perform((lectura ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(cuerpo)).cookie(sesion(Rol.ADMIN)))
						.andExpect(status().isForbidden());
			}
		}
		mvc.perform(conCsrf(multipart(BASE)).file("archivo", new byte[1])).andExpect(status().isUnauthorized());
		mvc.perform(conCsrf(multipart(BASE)).file("archivo", new byte[1]).cookie(sesion(Rol.FAMILIA))).andExpect(status().isForbidden());
		mvc.perform(multipart(BASE).file("archivo", new byte[1]).cookie(sesion(Rol.ADMIN))).andExpect(status().isForbidden());
		mvc.perform(conCsrf(head(UNA + "/original")).cookie(sesion(Rol.ADMIN))).andExpect(status().isMethodNotAllowed());
		verifyNoInteractions(servicio);
	}

	/** Con la bandera apagada, su valor por defecto, el filtro responde antes de que se lea el archivo. */
	@Test
	void conLaBanderaApagadaNoSeRecibeNada() throws Exception {
		mvc.perform(conCsrf(multipart(BASE)).file("archivo", new byte[1]).param("tipo", "NACIONAL").cookie(sesion(Rol.ADMIN)))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("PLANTILLAS_DESHABILITADAS"));
		// Las demás rutas siguen sin aceptar archivos.
		mvc.perform(conCsrf(multipart(UNA + "/prueba")).file("archivo", new byte[1]).cookie(sesion(Rol.ADMIN))).andExpect(status().isUnsupportedMediaType());
		verifyNoInteractions(servicio);
	}

	@Test
	void entregaSinCacheYExigeLaVersion() throws Exception {
		byte[] bytes = { 0, -1, 80, 75, 13, 10 };
		when(servicio.original(any(), any(), any())).thenReturn(new PlantillaListaService.Archivo("plantilla.xlsx", bytes));
		when(servicio.probar(any(), any(), any())).thenReturn(new PlantillaListaService.Archivo("plantilla.xlsx", bytes));
		for (var pedido : List.of(get(UNA + "/original"), post(UNA + "/prueba"))) {
			mvc.perform(conCsrf(pedido.cookie(sesion(Rol.ADMIN)))).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(header().string("Content-Type", ListaVersionService.TIPO_XLSX))
					.andExpect(header().string("Content-Disposition", "attachment; filename=\"plantilla.xlsx\"")).andExpect(content().bytes(bytes));
		}
		org.mockito.Mockito.clearInvocations(servicio);
		for (String accion : List.of("/activacion", "/retiro")) {
			for (String cuerpo : List.of("{}", "{\"versionEsperada\":null}", "{\"versionEsperada\":\"-1\"}", "{\"versionEsperada\":\"0\",\"tipo\":\"APM\"}")) {
				mvc.perform(conCsrf(post(UNA + accion).cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(cuerpo)))
						.andExpect(status().isBadRequest());
			}
		}
		verifyNoInteractions(servicio);
		when(servicio.activar(any(), any(), anyLong(), any())).thenReturn(new PlantillasPorTipo(TipoCompetencia.NACIONAL, "4", List.of(), PlantillaEnUso.CARGADA, List.of()));
		mvc.perform(conCsrf(post(UNA + "/activacion").cookie(sesion(Rol.ADMIN)).contentType(MediaType.APPLICATION_JSON).content("{\"versionEsperada\":\"3\"}")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value("4"));
	}
}
