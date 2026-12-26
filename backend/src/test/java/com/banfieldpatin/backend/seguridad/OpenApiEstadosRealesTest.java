package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.deportistas.dto.DeportistaDetalle;
import com.banfieldpatin.backend.familias.dto.FamiliaDetalle;
import com.banfieldpatin.backend.familias.dto.FamiliaResumen;
import com.banfieldpatin.backend.familias.invitaciones.EstadoInvitacion;
import com.banfieldpatin.backend.familias.invitaciones.dto.InvitacionCreadaRespuesta;
import com.banfieldpatin.backend.familias.tutores.dto.TutorRespuesta;
import com.banfieldpatin.backend.temporadas.EstadoDeportivo;
import com.banfieldpatin.backend.temporadas.dto.DeportistaTemporadaRespuesta;
import com.banfieldpatin.backend.temporadas.dto.TemporadaRespuesta;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.usuarios.dto.UsuarioActualRespuesta;

import jakarta.servlet.http.Cookie;

/**
 * Los codigos de exito que declara la especificacion ({@link OpenApiRutasTest#CREAN} y {@link OpenApiRutasTest#SIN_CONTENIDO})
 * son los que los controladores devuelven de verdad: cada una de esas rutas se invoca por HTTP (cadena de seguridad real,
 * servicios simulados) y se comprueba el estado y el header Location. Es lo que impide que un {@code ResponseEntity.created}
 * quede documentado como 200, o al reves.
 */
class OpenApiEstadosRealesTest extends BaseOpenApiWebMvc {

	private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder pedido, Cookie... cookies) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		pedido.cookie(xsrf);
		for (Cookie cookie : cookies) {
			pedido.cookie(cookie);
		}
		return pedido.header("X-XSRF-TOKEN", xsrf.getValue());
	}

	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder pedido, String cuerpo) {
		return pedido.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
	}

	@Test
	void postFamiliasResponde201ConLocation() throws Exception {
		when(familiaAdminService.crear(any(), any(), any())).thenReturn(new FamiliaDetalle(ID, "Familia Prueba", true, List.of(), "0"));

		mvc.perform(conCsrf(json(post("/api/admin/familias"), "{\"nombreReferencia\":\"Familia Prueba\"}"), sesion(Rol.ADMIN)))
				.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/admin/familias/" + ID));
	}

	@Test
	void postTutoresResponde201ConLocation() throws Exception {
		when(tutorAdminService.crear(any(), any(), any(), any())).thenReturn(
				new TutorRespuesta(ID, ID, "Ana", "Prueba", null, null, null, null, true, "0", "VERIFICADO", null, "ADMIN"));

		mvc.perform(conCsrf(json(post("/api/admin/familias/" + ID + "/tutores"), "{\"nombre\":\"Ana\",\"apellido\":\"Prueba\",\"versionFamiliaEsperada\":\"0\"}"),
				sesion(Rol.ADMIN))).andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/admin/tutores/" + ID));
	}

	@Test
	void postDeportistasResponde201ConLocation() throws Exception {
		when(deportistaAdminService.crear(any(), any(), any())).thenReturn(new DeportistaDetalle(ID, "Ana", "Prueba", "10000001",
				null, null, null, null, null, null, null, null, null, null, true, "0"));

		mvc.perform(conCsrf(json(post("/api/admin/deportistas"),
				"{\"dni\":\"10000001\",\"nombre\":\"Ana\",\"apellido\":\"Prueba\"}"), sesion(Rol.ADMIN)))
				.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/admin/deportistas/" + ID));
	}

	@Test
	void postTemporadasResponde201ConLocation() throws Exception {
		when(temporadaAdminService.crear(any(), any(), any())).thenReturn(new TemporadaRespuesta(ID, 2027, false));

		mvc.perform(conCsrf(json(post("/api/admin/temporadas"), "{\"anio\":2027}"), sesion(Rol.ADMIN)))
				.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/admin/temporadas/" + ID));
	}

	@Test
	void postDeportistaTemporadaResponde201ConLocationDelPar() throws Exception {
		when(deportistaTemporadaAdminService.crear(any(), any(), any(), any())).thenReturn(
				new DeportistaTemporadaRespuesta(ID, ID, ID, 2027, null, null, null, null, EstadoDeportivo.ACTIVO, "0"));

		mvc.perform(conCsrf(json(post("/api/admin/deportistas/" + ID + "/temporadas"), "{\"temporadaId\":\"" + ID + "\"}"),
				sesion(Rol.ADMIN))).andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/admin/deportistas/" + ID + "/temporadas/" + ID));
	}

	@Test
	void postInvitacionesResponde201ConLocationYSinCache() throws Exception {
		when(invitacionAdminService.crear(any(), any(), any())).thenReturn(new InvitacionCreadaRespuesta(ID,
				EstadoInvitacion.PENDIENTE, "t", "e", Instant.parse("2030-01-01T00:00:00Z"), new FamiliaResumen(ID, "F"), null));

		mvc.perform(conCsrf(json(post("/api/admin/invitaciones"), "{\"nuevaFamilia\":{\"nombreReferencia\":\"Familia Prueba\"}}"),
				sesion(Rol.ADMIN))).andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/admin/invitaciones/" + ID))
				.andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
	}

	@Test
	void postRegistroResponde201SinLocation() throws Exception {
		when(registroPorInvitacionService.registrar(any(), any())).thenReturn(
				new UsuarioActualRespuesta(ID, "Ana", "Prueba", "ana@example.test", Rol.FAMILIA, ID, ID));

		mvc.perform(conCsrf(json(post("/api/auth/registro/invitacion"),
				"{\"token\":\"abc\",\"nombre\":\"Ana\",\"apellido\":\"Prueba\",\"email\":\"ana@example.test\","
						+ "\"password\":\"Una-Clave-Larga-1\"}")))
				.andExpect(status().isCreated()).andExpect(header().doesNotExist("Location"));
	}

	@Test
	void postAdultoDeLaFamiliaResponde201SinLocation() throws Exception {
		when(adultosFamiliaService.crear(any(), any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.familias.adultos.dto.AdultoDeFamilia(ID, "Ana", "Prueba", null, null, null, null,
						"DECLARADO", null, false, false, false, true, true, "0"));

		mvc.perform(conCsrf(json(post("/api/familia/tutores"), "{\"nombre\":\"Ana\",\"apellido\":\"Prueba\"}"),
				sesion(Rol.FAMILIA)).header("Idempotency-Key", java.util.UUID.randomUUID().toString()))
				.andExpect(status().isCreated()).andExpect(header().doesNotExist("Location"));
	}

	@Test
	void lasSolicitudesResponden201ConLocation200PorReenvioY204AlCancelar() throws Exception {
		var r = new com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.ResultadoAlta(ID,
				com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado.PENDIENTE);
		when(solicitudesFamiliaService.crear(any(), any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaService.AltaHttp(201, r),
				new com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaService.AltaHttp(200, r));
		String ruta = "/api/familia/solicitudes/deportistas";
		String cuerpo = """
				{"datos":{"dni":"20599001","nombre":"Ana","apellido":"Prueba"},"relacionDeclarada":"Tutor"}
				""";
		mvc.perform(conCsrf(json(post(ruta), cuerpo), sesion(Rol.FAMILIA)).header("Idempotency-Key", ID.toString()))
				.andExpect(status().isCreated()).andExpect(header().string("Location", ruta + "/" + ID));
		mvc.perform(conCsrf(json(post(ruta), cuerpo), sesion(Rol.FAMILIA)).header("Idempotency-Key", ID.toString()))
				.andExpect(status().isOk()).andExpect(header().doesNotExist("Location"));
		mvc.perform(conCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ruta + "/" + ID)
				.param("versionEsperada", "0"), sesion(Rol.FAMILIA))).andExpect(status().isNoContent());
	}

	@Test
	void postLogoutResponde204() throws Exception {
		mvc.perform(conCsrf(post("/api/auth/logout"), sesion(Rol.ADMIN))).andExpect(status().isNoContent());
	}

	@Test
	void postReiniciarMfaResponde204() throws Exception {
		mvc.perform(conCsrf(post("/api/admin/usuarios/" + ID + "/mfa/reiniciar"), sesion(Rol.ADMIN)))
				.andExpect(status().isNoContent());
	}

	@Test
	void abrirUnEmpadronamientoResponde201ConLocationDelTramite() throws Exception {
		when(empadronamientoAdminService.abrir(any(), any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.empadronamiento.dto.EmpadronamientoDetalle(ID, ID, ID, "PENDIENTE", "0", null, null,
						null, null, null, List.of()));
		String ruta = "/api/admin/deportistas/" + ID + "/temporadas/" + ID + "/empadronamiento";
		mvc.perform(conCsrf(post(ruta), sesion(Rol.ADMIN))).andExpect(status().isCreated())
				.andExpect(header().string("Location", ruta));
	}

	@Test
	void registrarLaTransferenciaALaFederacionResponde201ConLocation() throws Exception {
		when(transferenciaFederacionService.registrar(any(), any(), any(), any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.licencias.transferencias.dto.TransferenciasLicencia(ID, ID, ID, "FEDERATIVA", "VIGENTE",
						"1000.00", null, null, List.of()));
		String ruta = "/api/admin/deportistas/" + ID + "/temporadas/" + ID + "/licencias/" + ID + "/transferencia-federacion";
		mvc.perform(conCsrf(post(ruta), sesion(Rol.ADMIN)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.content("{\"fechaTransferencia\":\"2026-01-10\"}")).andExpect(status().isCreated())
				.andExpect(header().string("Location", ruta));
	}

	@Test
	void abrirLaPresentacionDelAptoResponde201ConLocation() throws Exception {
		when(presentacionAptoAdminService.abrir(any(), any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.empadronamiento.apto.dto.PresentacionAptoDetalle(ID, ID, ID, "PENDIENTE", "0", null,
						null, null, null, null, null, null, null, null, List.of()));
		String ruta = "/api/admin/deportistas/" + ID + "/temporadas/" + ID + "/apto-presentacion";
		mvc.perform(conCsrf(post(ruta), sesion(Rol.ADMIN))).andExpect(status().isCreated())
				.andExpect(header().string("Location", ruta));
	}

	@Test
	void registrarYPedirCambioDeLicenciaResponden201ConLocationDeLaColeccion() throws Exception {
		var licencia = new com.banfieldpatin.backend.licencias.dto.LicenciaDetalle(ID, ID, ID, "FEDERATIVA", "PENDIENTE", "VIGENTE",
				null, "1000.00", null, "0", null, null, null, null, null, List.of());
		when(licenciaAdminService.registrar(any(), any(), any(), any(), any())).thenReturn(licencia);
		when(licenciaAdminService.solicitarCambio(any(), any(), any(), any(), any())).thenReturn(licencia);
		when(licenciaAdminService.registrarPago(any(), any(), any(), any(), any(), any())).thenReturn(licencia);
		String ruta = "/api/admin/deportistas/" + ID + "/temporadas/" + ID + "/licencias";
		for (String destino : List.of(ruta, ruta + "/cambio")) {
			mvc.perform(conCsrf(post(destino), sesion(Rol.ADMIN)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
					.content("{\"tipo\":\"NACIONAL\"}")).andExpect(status().isCreated()).andExpect(header().string("Location", ruta));
		}
		mvc.perform(conCsrf(post(ruta + "/" + ID + "/pago"), sesion(Rol.ADMIN)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.content("{\"fechaPago\":\"2026-01-10\",\"comprobanteId\":\"" + ID + "\"}")).andExpect(status().isCreated())
				.andExpect(header().string("Location", ruta));
	}

	@Test
	void crearUnaCompetenciaResponde201ConLocation() throws Exception {
		when(competencias.crear(any(), any(), any())).thenReturn(
				new com.banfieldpatin.backend.competencias.dto.CompetenciaRespuesta(ID, ID, 2027, "Copa",
						com.banfieldpatin.backend.competencias.TipoCompetencia.APM, "San Pedro", java.time.LocalDate.parse("2027-05-10"),
						java.time.Instant.parse("2027-05-01T12:00:00Z"), null,
						com.banfieldpatin.backend.competencias.EstadoCompetencia.BORRADOR, "0", null));
		mvc.perform(conCsrf(json(post("/api/admin/competencias"), "{\"temporadaId\":\"" + ID + "\",\"nombre\":\"Copa\","
				+ "\"tipo\":\"APM\",\"lugar\":\"San Pedro\",\"fecha\":\"2027-05-10\","
				+ "\"fechaLimiteConfirmacion\":\"2027-05-01T12:00:00Z\"}"), sesion(Rol.ADMIN)))
				.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/admin/competencias/" + ID));
	}

	@Test
	void lasRutasProbadasSonExactamenteLasQueLaEspecificacionDeclaraComo201Y204() {
		// Cada 201/204 tiene cobertura: MVC para servicios simulados; carga real aislada en PostgreSQL para el motor documental.
		assertThat(OpenApiRutasTest.CREAN).containsExactlyInAnyOrder("POST /api/admin/lista-buena-fe/plantillas", "POST /api/familia/deportistas/{id}/documentos", "POST /api/admin/deportistas/{id}/comprobantes-pago", "POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo", "POST /api/familia/tutores/{id}/documentos", "POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo", "POST /api/admin/familias",
				"POST /api/admin/familias/{familiaId}/tutores", "POST /api/admin/deportistas", "POST /api/admin/invitaciones",
				"POST /api/auth/registro/invitacion", "POST /api/admin/temporadas", "POST /api/admin/competencias",
				"POST /api/admin/deportistas/{deportistaId}/temporadas",
				"POST /api/admin/deportistas/{deportistaId}/vinculos-tutores", "POST /api/familia/tutores", "POST /api/familia/solicitudes/deportistas", "POST /api/familia/solicitudes/responsabilidades", "POST /api/familia/solicitudes/correcciones",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias", "POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/cambio",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/pago",
				"POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion");
		assertThat(OpenApiRutasTest.SIN_CONTENIDO).containsExactlyInAnyOrder("POST /api/auth/logout",
				"POST /api/admin/usuarios/{id}/mfa/reiniciar", "DELETE /api/familia/solicitudes/deportistas/{id}", "DELETE /api/familia/solicitudes/responsabilidades/{id}", "DELETE /api/familia/solicitudes/correcciones/{id}");
		assertThat(OpenApiConfig.RUTAS.entrySet().stream().filter(e -> e.getValue().exito() == 201).map(java.util.Map.Entry::getKey))
				.containsExactlyInAnyOrderElementsOf(OpenApiRutasTest.CREAN);
		assertThat(OpenApiConfig.RUTAS.entrySet().stream().filter(e -> e.getValue().exito() == 204).map(java.util.Map.Entry::getKey))
				.containsExactlyInAnyOrderElementsOf(OpenApiRutasTest.SIN_CONTENIDO);
	}
    @Test
    void laCarga201YRepeticion200TienenCoberturaHttpRealEnLaSuitePg() throws Exception {
        // Sin inicializar la clase: la suite normal no arranca Docker. La suite db ejecuta el caso real.
        Class<?> tipo=Class.forName("com.banfieldpatin.backend.db.CargaDocumentalHttpDbTest",false,getClass().getClassLoader());
        var metodo=tipo.getDeclaredMethod("cargaConfirmadaVisiblePorD1YRepeticionSinDuplicado");
        assertThat(tipo.getAnnotation(org.junit.jupiter.api.Tag.class).value()).isEqualTo("db");
        assertThat(metodo.isAnnotationPresent(org.junit.jupiter.api.Test.class)).isTrue();
        assertThat(metodo.isAnnotationPresent(org.junit.jupiter.api.Disabled.class)).isFalse();
        assertThat(tipo.isAnnotationPresent(org.junit.jupiter.api.Disabled.class)).isFalse();
    }

}
