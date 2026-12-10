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
import com.banfieldpatin.backend.licencias.dto.CancelacionCambio;
import com.banfieldpatin.backend.licencias.dto.RegistroPago;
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

@WebMvcTest(controllers = LicenciaAdminController.class)
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class LicenciaAdminControllerWebMvcTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	LicenciaAdminService servicio;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID adminId = UUID.randomUUID();
	private final UUID deportistaId = UUID.randomUUID();
	private final UUID temporadaId = UUID.randomUUID();
	private final UUID licenciaId = UUID.randomUUID();
	private final String base = "/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId + "/licencias";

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

	private MockHttpServletRequestBuilder json(String ruta, String cuerpo) throws Exception {
		return conCsrf(post(ruta).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private LicenciaDetalle detalle(String tipo, String situacion) {
		return new LicenciaDetalle(licenciaId, deportistaId, temporadaId, tipo, "PENDIENTE", situacion, null, "1000.00", null, "0", null, null,
				null, null, null, List.of());
	}

	@Test
	void registrarYCambiarDan201ConLocationYUsanLaSesion() throws Exception {
		when(servicio.registrar(any(), eq(deportistaId), eq(temporadaId), any(), any()))
				.thenReturn(detalle("FEDERATIVA", "VIGENTE"));
		when(servicio.solicitarCambio(any(), eq(deportistaId), eq(temporadaId), any(), any()))
				.thenReturn(detalle("NACIONAL", "PENDIENTE_REEMPLAZO"));
		mvc.perform(json(base, "{\"tipo\":\"FEDERATIVA\"}").cookie(admin())).andExpect(status().isCreated())
				.andExpect(header().string("Location", base)).andExpect(jsonPath("$.situacion").value("VIGENTE"));
		mvc.perform(json(base + "/cambio", "{\"tipo\":\"NACIONAL\"}").cookie(admin())).andExpect(status().isCreated())
				.andExpect(header().string("Location", base)).andExpect(jsonPath("$.situacion").value("PENDIENTE_REEMPLAZO"));
		ArgumentCaptor<UsuarioAutenticado> actor = ArgumentCaptor.forClass(UsuarioAutenticado.class);
		verify(servicio).registrar(actor.capture(), eq(deportistaId), eq(temporadaId),
				eq(new AltaLicencia(TipoLicencia.FEDERATIVA)), any());
		assertThat(actor.getValue().id()).isEqualTo(adminId);
		assertThat(actor.getValue().escuelaId()).isEqualTo(escuelaId);
		verify(servicio).solicitarCambio(any(), eq(deportistaId), eq(temporadaId), eq(new AltaLicencia(TipoLicencia.NACIONAL)),
				any());
	}

	@Test
	void transicionarYEfectivizarPasanLicenciaVersionYObservacion() throws Exception {
		when(servicio.transicionar(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId), any(), any()))
				.thenReturn(detalle("FEDERATIVA", "VIGENTE"));
		when(servicio.efectivizarCambio(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId), any(), any()))
				.thenReturn(new LicenciasTemporada(deportistaId, temporadaId, List.of()));
		mvc.perform(json(base + "/" + licenciaId + "/transicion",
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"1\",\"observacion\":\"Falta firma\"}").cookie(admin()))
				.andExpect(status().isOk());
		verify(servicio).transicionar(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId),
				eq(new TransicionLicencia(AccionLicencia.OBSERVAR, "1", "Falta firma")), any());
		mvc.perform(json(base + "/" + licenciaId + "/efectivizar", "{\"versionEsperada\":\"2\"}").cookie(admin()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.licencias").isArray());
		verify(servicio).efectivizarCambio(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId),
				eq(new EfectivizacionCambio("2")), any());
	}

	@Test
	void cancelarPasaVersionMotivoYConfirmacionYExigeConfirmacionExplicita() throws Exception {
		when(servicio.cancelarCambio(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId), any(), any()))
				.thenReturn(new LicenciasTemporada(deportistaId, temporadaId, List.of()));
		String ruta = base + "/" + licenciaId + "/cancelar";
		mvc.perform(json(ruta, "{\"versionEsperada\":\"0\",\"motivo\":\"Desistió\",\"confirmacion\":true}").cookie(admin()))
				.andExpect(status().isOk());
		verify(servicio).cancelarCambio(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId),
				eq(new CancelacionCambio("0", "Desistió", true)), any());
		for (String cuerpo : List.of("{\"versionEsperada\":\"0\",\"motivo\":\"Desistió\"}",
				"{\"versionEsperada\":\"0\",\"motivo\":\"Desistió\",\"confirmacion\":false}",
				"{\"versionEsperada\":\"0\",\"confirmacion\":true}", "{\"versionEsperada\":\"0\",\"motivo\":\" \",\"confirmacion\":true}",
				"{\"motivo\":\"Desistió\",\"confirmacion\":true}",
				"{\"versionEsperada\":\"0\",\"motivo\":\"" + "x".repeat(501) + "\",\"confirmacion\":true}")) {
			mvc.perform(json(ruta, cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		mvc.perform(json(ruta, "{\"versionEsperada\":\"0\",\"motivo\":\"x\",\"confirmacion\":true}").cookie(familia()))
				.andExpect(status().isForbidden());
		mvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content("{}").cookie(admin()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verify(servicio, org.mockito.Mockito.times(1)).cancelarCambio(any(), any(), any(), any(), any(), any());
	}

	@Test
	void pagarPasaFechaYComprobanteYSoloAdminConCsrf() throws Exception {
		UUID comprobante = UUID.randomUUID();
		when(servicio.registrarPago(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId), any(), any()))
				.thenReturn(detalle("FEDERATIVA", "VIGENTE"));
		String ruta = base + "/" + licenciaId + "/pago";
		mvc.perform(json(ruta, "{\"fechaPago\":\"2026-03-01\",\"comprobanteId\":\"" + comprobante + "\"}").cookie(admin()))
				.andExpect(status().isCreated()).andExpect(header().string("Location", base));
		verify(servicio).registrarPago(any(), eq(deportistaId), eq(temporadaId), eq(licenciaId),
				eq(new RegistroPago(java.time.LocalDate.of(2026, 3, 1), comprobante)), any());
		for (String cuerpo : List.of("{\"comprobanteId\":\"" + comprobante + "\"}", "{\"fechaPago\":\"2026-03-01\"}",
				"{\"fechaPago\":\"" + java.time.LocalDate.now().plusDays(2) + "\",\"comprobanteId\":\"" + comprobante + "\"}")) {
			mvc.perform(json(ruta, cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		mvc.perform(json(ruta, "{\"fechaPago\":\"2026-03-01\",\"comprobanteId\":\"" + comprobante + "\"}").cookie(familia()))
				.andExpect(status().isForbidden());
		mvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content("{}").cookie(admin()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verify(servicio, org.mockito.Mockito.times(1)).registrarPago(any(), any(), any(), any(), any(), any());
	}

	@Test
	void cuerposInvalidosDan400SinLlegarAlServicio() throws Exception {
		for (String cuerpo : List.of("{}", "{\"tipo\":\"PROMOCIONAL\"}", "{\"tipo\":\"REGIONAL\"}",
				"{\"tipo\":\"SOLO_SEGURO\"}")) {
			mvc.perform(json(base, cuerpo).cookie(admin())).andExpect(status().isBadRequest());
			mvc.perform(json(base + "/cambio", cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		for (String cuerpo : List.of("{}", "{\"accion\":\"VENCER\",\"versionEsperada\":\"0\"}", "{\"accion\":\"SOLICITAR\"}",
				"{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"01\"}",
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"observacion\":\"" + "x".repeat(501) + "\"}")) {
			mvc.perform(json(base + "/" + licenciaId + "/transicion", cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		for (String cuerpo : List.of("{}", "{\"versionEsperada\":\"-1\"}")) {
			mvc.perform(json(base + "/" + licenciaId + "/efectivizar", cuerpo).cookie(admin()))
					.andExpect(status().isBadRequest());
		}
		mvc.perform(json(base + "/no-es-uuid/transicion", "{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}").cookie(admin()))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(servicio);
	}

	@Test
	void losErroresDelServicioConservanSuCodigo() throws Exception {
		when(servicio.efectivizarCambio(any(), any(), any(), any(), any(), any()))
				.thenThrow(LicenciaAdminService.pagoIncompleto());
		mvc.perform(json(base + "/" + licenciaId + "/efectivizar", "{\"versionEsperada\":\"2\"}").cookie(admin()))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PAGO_LICENCIA_INCOMPLETO"));
		when(servicio.registrar(any(), any(), any(), any(), any())).thenThrow(EmpadronamientoAdminService.deshabilitado());
		mvc.perform(json(base, "{\"tipo\":\"NACIONAL\"}").cookie(admin())).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
	}

	@Test
	void sinSesionDa401YUnaFamiliaDa403SinLlegarAlServicio() throws Exception {
		for (Cookie sesion : new Cookie[] { null, familia() }) {
			int esperado = sesion == null ? 401 : 403;
			for (MockHttpServletRequestBuilder pedido : List.of(get(base), json(base, "{\"tipo\":\"NACIONAL\"}"),
					json(base + "/cambio", "{\"tipo\":\"NACIONAL\"}"),
					json(base + "/" + licenciaId + "/transicion", "{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}"),
					json(base + "/" + licenciaId + "/efectivizar", "{\"versionEsperada\":\"0\"}"))) {
				mvc.perform(sesion == null ? pedido : pedido.cookie(sesion)).andExpect(status().is(esperado));
			}
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void sinTokenCsrfLasEscriturasDan403() throws Exception {
		for (String ruta : List.of(base, base + "/cambio", base + "/" + licenciaId + "/transicion",
				base + "/" + licenciaId + "/efectivizar")) {
			mvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content("{}").cookie(admin()))
					.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void noHayBorradoNiEdicionParcial() throws Exception {
		mvc.perform(conCsrf(delete(base + "/" + licenciaId)).cookie(admin())).andExpect(status().is4xxClientError());
		mvc.perform(conCsrf(patch(base + "/" + licenciaId)).cookie(admin())).andExpect(status().is4xxClientError());
		mvc.perform(conCsrf(delete(base)).cookie(admin())).andExpect(status().isMethodNotAllowed());
		verifyNoInteractions(servicio);
	}
}
