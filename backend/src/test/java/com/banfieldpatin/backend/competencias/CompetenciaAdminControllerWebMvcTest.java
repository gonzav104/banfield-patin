package com.banfieldpatin.backend.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaRespuesta;
import com.banfieldpatin.backend.competencias.dto.TotalesConvocatoria;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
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

@WebMvcTest(controllers = { CompetenciaAdminController.class, ConvocatoriaAdminController.class })
@Import({ SeguridadConfig.class, JwtConfig.class, CookieSesion.class, CookieBearerTokenResolver.class,
		PuntoEntradaJson.class, ManejadorAccesoDenegadoJson.class, ManejadorGlobalErrores.class,
		ServicioTokens.class, RelojConfig.class, SesionVigenteDePrueba.class })
@ActiveProfiles("test")
class CompetenciaAdminControllerWebMvcTest {

	private static final String BASE = "/api/admin/competencias";

	@Autowired
	MockMvc mvc;
	@Autowired
	ServicioTokens tokens;
	@MockitoBean
	CompetenciaAdminService servicio;
	@MockitoBean
	ConvocatoriaAdminService convocatorias;

	private final UUID escuelaId = UUID.randomUUID();
	private final UUID adminId = UUID.randomUUID();
	private final UUID temporadaId = UUID.randomUUID();
	private final UUID id = UUID.randomUUID();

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

	private String cuerpo(String extra) {
		return "{\"temporadaId\":\"" + temporadaId + "\",\"nombre\":\"  Copa Ciudad  \",\"tipo\":\"APM\",\"lugar\":\"San Pedro\","
				+ "\"fecha\":\"2027-05-10\",\"fechaLimiteConfirmacion\":\"2027-05-10T23:59:00-03:00\"" + extra + "}";
	}

	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, String cuerpo) throws Exception {
		return conCsrf(req.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private CompetenciaRespuesta respuesta() {
		return new CompetenciaRespuesta(id, temporadaId, 2027, "Copa Ciudad", TipoCompetencia.APM, "San Pedro",
				LocalDate.parse("2027-05-10"), Instant.parse("2027-05-11T02:59:00Z"), null, EstadoCompetencia.BORRADOR, "0", null);
	}

	@Test
	void crearDa201ConLocationYUsaLaEscuelaYElActorDeLaSesion() throws Exception {
		when(servicio.crear(any(), any(), any())).thenReturn(respuesta());
		mvc.perform(json(post(BASE), cuerpo(",\"descripcion\":\"  \"")).cookie(admin())).andExpect(status().isCreated())
				.andExpect(header().string("Location", BASE + "/" + id)).andExpect(jsonPath("$.estado").value("BORRADOR"))
				.andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.temporadaAnio").value(2027));
		ArgumentCaptor<UsuarioAutenticado> actor = ArgumentCaptor.forClass(UsuarioAutenticado.class);
		ArgumentCaptor<CompetenciaSolicitud> pedido = ArgumentCaptor.forClass(CompetenciaSolicitud.class);
		verify(servicio).crear(actor.capture(), pedido.capture(), any());
		assertThat(actor.getValue().id()).isEqualTo(adminId);
		assertThat(actor.getValue().escuelaId()).isEqualTo(escuelaId);
		assertThat(pedido.getValue()).isEqualTo(new CompetenciaSolicitud(temporadaId, "Copa Ciudad", TipoCompetencia.APM,
				"San Pedro", LocalDate.parse("2027-05-10"), Instant.parse("2027-05-11T02:59:00Z"), null));
	}

	@Test
	void editarListarYConsultarPasanLosDatos() throws Exception {
		when(servicio.actualizar(any(), eq(id), any(), any())).thenReturn(respuesta());
		mvc.perform(json(put(BASE + "/" + id), cuerpo(",\"versionEsperada\":\"3\"")).cookie(admin()))
				.andExpect(status().isOk());
		ArgumentCaptor<CompetenciaActualizacion> pedido = ArgumentCaptor.forClass(CompetenciaActualizacion.class);
		verify(servicio).actualizar(any(), eq(id), pedido.capture(), any());
		assertThat(pedido.getValue().versionEsperada()).isEqualTo(3L);

		when(servicio.listar(any(), eq(temporadaId), eq(EstadoCompetencia.BORRADOR), isNull(), eq(false), any()))
				.thenReturn(new Pagina<>(List.of(respuesta()), 1, 100, 101));
		mvc.perform(get(BASE).param("temporadaId", temporadaId.toString()).param("estado", "BORRADOR").param("page", "1")
				.param("size", "500").cookie(admin())).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido[0].nombre").value("Copa Ciudad"))
				.andExpect(jsonPath("$.contenido[0].convocatoria").doesNotExist());
		ArgumentCaptor<Pageable> pagina = ArgumentCaptor.forClass(Pageable.class);
		verify(servicio).listar(any(), eq(temporadaId), eq(EstadoCompetencia.BORRADOR), isNull(), eq(false), pagina.capture());
		assertThat(pagina.getValue().getPageSize()).isEqualTo(Pagina.TAMANIO_MAXIMO);
		when(servicio.listar(any(), isNull(), isNull(), isNull(), eq(false), any())).thenReturn(new Pagina<>(List.of(), 0, 20, 0));
		mvc.perform(get(BASE).cookie(admin())).andExpect(status().isOk());

		when(servicio.obtener(any(), eq(id))).thenReturn(respuesta());
		mvc.perform(get(BASE + "/" + id).cookie(admin())).andExpect(status().isOk());
		mvc.perform(get(BASE).param("estado", "OTRO").cookie(admin())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
	}

	@Test
	void elListadoFiltraPorTipoYSumaLaConvocatoriaSoloSiSePide() throws Exception {
		when(servicio.listar(any(), isNull(), isNull(), eq(TipoCompetencia.NACIONAL), eq(true), any()))
				.thenReturn(new Pagina<>(List.of(respuesta().con(new TotalesConvocatoria(6, 3, 1, 2, 1))), 0, 20, 1));
		mvc.perform(get(BASE + "?tipo=NACIONAL&incluirConvocatoria=true").cookie(admin())).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido[0].convocatoria.convocados").value(6))
				.andExpect(jsonPath("$.contenido[0].convocatoria.participa").value(3))
				.andExpect(jsonPath("$.contenido[0].convocatoria.noParticipa").value(1))
				.andExpect(jsonPath("$.contenido[0].convocatoria.sinResponder").value(2));
		mvc.perform(get(BASE + "?tipo=REGIONAL").cookie(admin())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
		mvc.perform(get(BASE + "?incluirConvocatoria=true").cookie(familia())).andExpect(status().isForbidden());
	}

	@Test
	void cuerposInvalidosDan400SinLlegarAlServicio() throws Exception {
		String valido = cuerpo("");
		for (String cuerpo : List.of("{}", cuerpo(",\"estado\":\"ABIERTA\""), cuerpo(",\"escuelaId\":\"x\""),
				valido.replace("\"APM\"", "0"), valido.replace("\"APM\"", "\"REGIONAL\""),
				valido.replace("\"San Pedro\"", "7"), valido.replace("\"San Pedro\"", "\"  \""),
				valido.replace("\"2027-05-10\"", "[2027,5,10]"), valido.replace("\"2027-05-10\"", "\"10/05/2027\""),
				valido.replace("\"2027-05-10T23:59:00-03:00\"", "1810000000"),
				valido.replace("\"2027-05-10T23:59:00-03:00\"", "\"2027-05-10T23:59:00\""),
				valido.replace("Copa Ciudad", "Copa\\u0000"), valido.replace("Copa Ciudad", "x".repeat(181)),
				cuerpo(",\"descripcion\":\"" + "x".repeat(2001) + "\""))) {
			mvc.perform(json(post(BASE), cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		for (String cuerpo : List.of(valido, cuerpo(",\"versionEsperada\":3"), cuerpo(",\"versionEsperada\":\"-1\""))) {
			mvc.perform(json(put(BASE + "/" + id), cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio);
	}

	@Test
	void unBloqueoVencidoHablaDeLaCompetenciaYNoDeUnDeportista() throws Exception {
		var id = UUID.randomUUID();
		when(servicio.obtener(any(), eq(id)))
				.thenThrow(new org.springframework.dao.CannotAcquireLockException("bloqueo"));
		mvc.perform(get(BASE + "/" + id).cookie(admin())).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"))
				.andExpect(jsonPath("$.mensaje")
						.value("Otro cambio sobre la misma competencia esta en curso. Reintentá en unos segundos."));
	}

	@Test
	void sinSesion401FamiliaYSinCsrf403() throws Exception {
		for (MockHttpServletRequestBuilder req : List.of(get(BASE), get(BASE + "/" + id), json(post(BASE), cuerpo("")),
				json(put(BASE + "/" + id), cuerpo(",\"versionEsperada\":\"0\"")))) {
			mvc.perform(req).andExpect(status().isUnauthorized());
		}
		for (MockHttpServletRequestBuilder req : List.of(get(BASE), get(BASE + "/" + id), json(post(BASE), cuerpo("")),
				json(put(BASE + "/" + id), cuerpo(",\"versionEsperada\":\"0\"")))) {
			mvc.perform(req.cookie(familia())).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
		}
		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(cuerpo("")).cookie(admin()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		mvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content(cuerpo(",\"versionEsperada\":\"0\""))
				.cookie(admin())).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		verifyNoInteractions(servicio);
	}

	@Test
	void losErroresDelServicioConservanSuCodigo() throws Exception {
		when(servicio.crear(any(), any(), any())).thenThrow(new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE,
				"COMPETENCIAS_DESHABILITADAS", "Apagadas."));
		mvc.perform(json(post(BASE), cuerpo("")).cookie(admin())).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIAS_DESHABILITADAS"));
	}

	private List<MockHttpServletRequestBuilder> escriturasF62() throws Exception {
		String competencia = BASE + "/" + id;
		String version = "{\"versionEsperada\":\"0\"}";
		return List.of(json(post(competencia + "/convocatorias"), "{\"deportistaIds\":[\"" + id + "\"]}"),
				conCsrf(post(competencia + "/convocatorias/todos")),
				json(post(competencia + "/convocatorias/" + id + "/desconvocar"), version),
				json(post(competencia + "/publicar"), version), json(post(competencia + "/cerrar"), version),
				json(post(competencia + "/finalizar"), version),
				json(post(competencia + "/cancelar"), "{\"versionEsperada\":\"0\",\"motivo\":\"Lluvia\"}"));
	}

	private List<String> lecturasF62() {
		return List.of(BASE + "/" + id + "/candidatos", BASE + "/" + id + "/convocatorias", BASE + "/" + id + "/historial");
	}

	@Test
	void convocatoriaYEstadosExigenSesionAdminYCsrf() throws Exception {
		for (String ruta : lecturasF62()) {
			mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
			mvc.perform(get(ruta).cookie(familia())).andExpect(status().isForbidden());
		}
		for (MockHttpServletRequestBuilder req : escriturasF62()) {
			mvc.perform(req).andExpect(status().isUnauthorized());
		}
		for (MockHttpServletRequestBuilder req : escriturasF62()) {
			mvc.perform(req.cookie(familia())).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
		}
		for (String accion : List.of("convocatorias", "convocatorias/todos", "convocatorias/" + id + "/desconvocar",
				"publicar", "cerrar", "finalizar", "cancelar")) {
			mvc.perform(post(BASE + "/" + id + "/" + accion).cookie(admin())).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		}
		verifyNoInteractions(servicio, convocatorias);
	}

	@Test
	void cuerposInvalidosDeConvocatoriaYEstadosDan400() throws Exception {
		String competencia = BASE + "/" + id;
		for (String cuerpo : List.of("{}", "{\"deportistaIds\":[]}", "{\"deportistaIds\":[null]}",
				"{\"deportistaIds\":\"" + id + "\"}", "{\"deportistaIds\":[\"x\"]}",
				"{\"deportistaIds\":[\"" + id + "\"],\"escuelaId\":\"x\"}")) {
			mvc.perform(json(post(competencia + "/convocatorias"), cuerpo).cookie(admin()))
					.andExpect(status().isBadRequest());
		}
		for (String accion : List.of("publicar", "cerrar", "finalizar", "cancelar", "convocatorias/" + id + "/desconvocar")) {
			for (String cuerpo : List.of("{}", "{\"versionEsperada\":1}",
					"{\"versionEsperada\":\"0\",\"estado\":\"ABIERTA\"}")) {
				mvc.perform(json(post(competencia + "/" + accion), cuerpo).cookie(admin())).andExpect(status().isBadRequest());
			}
		}
		for (String cuerpo : List.of("{\"versionEsperada\":\"0\"}", "{\"versionEsperada\":\"0\",\"motivo\":\"  \"}",
				"{\"versionEsperada\":\"0\",\"motivo\":\"" + "x".repeat(501) + "\"}")) {
			mvc.perform(json(post(competencia + "/cancelar"), cuerpo).cookie(admin())).andExpect(status().isBadRequest());
		}
		verifyNoInteractions(servicio, convocatorias);
	}

	@Test
	void conLaBanderaApagadaLasEscriturasResponden503() throws Exception {
		ExcepcionNegocio apagadas = new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "COMPETENCIAS_DESHABILITADAS",
				"Apagadas.");
		when(convocatorias.convocar(any(), any(), any(), any())).thenThrow(apagadas);
		when(convocatorias.convocarTodos(any(), any(), any())).thenThrow(apagadas);
		when(convocatorias.desconvocar(any(), any(), any(), any(), any())).thenThrow(apagadas);
		when(servicio.publicar(any(), any(), anyLong(), any())).thenThrow(apagadas);
		when(servicio.cerrar(any(), any(), anyLong(), any())).thenThrow(apagadas);
		when(servicio.finalizar(any(), any(), anyLong(), any())).thenThrow(apagadas);
		when(servicio.cancelar(any(), any(), anyLong(), any(), any())).thenThrow(apagadas);
		for (MockHttpServletRequestBuilder req : escriturasF62()) {
			mvc.perform(req.cookie(admin())).andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("COMPETENCIAS_DESHABILITADAS"));
		}
	}
}
