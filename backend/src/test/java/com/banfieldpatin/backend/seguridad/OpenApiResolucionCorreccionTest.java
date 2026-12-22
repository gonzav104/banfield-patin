package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos.Resultado;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.usuarios.Rol;

class OpenApiResolucionCorreccionTest extends BaseOpenApiWebMvc {
	private static final String RUTA = "/api/admin/solicitudes-familiares";

	@Test
	void publicaElContratoDeCorreccionesSinCambiarLosCatalogosDeC3NiC4() throws Exception {
		var arbol = arbol();
		var esquemas = arbol.path("components").path("schemas");
		var resolucion = esquemas.path("SolicitudAdminResolucionCorreccion");
		assertThat(resolucion.path("properties").propertyNames()).containsExactlyInAnyOrder("accion", "versionEsperada",
				"versionDeportistaEsperada", "confirmado", "motivoCodigo", "motivoDetalle");
		assertThat(resolucion.path("properties").path("accion").path("enum").toString())
				.contains("APROBAR", "OBSERVAR", "RECHAZAR").doesNotContain("CONFIRMAR", "CREAR_Y_VINCULAR");
		assertThat(resolucion.path("properties").path("versionDeportistaEsperada").path("type").asString()).isEqualTo("string");
		assertThat(esquemas.path("SolicitudAdminResolucion").path("properties").path("accion").path("enum").toString())
				.doesNotContain("APROBAR");
		assertThat(esquemas.path("SolicitudAdminResolucionC4").path("properties").path("accion").path("enum").toString())
				.doesNotContain("APROBAR");
		assertThat(esquemas.path("SolicitudAdminDetalleCorreccion").path("properties").propertyNames())
				.contains("identidad", "contacto", "coincidencias", "versionDeportista", "deportistaActivo", "vinculoActivo");

		var post = arbol.path("paths").path(RUTA + "/{id}/resolucion").path("post");
		assertThat(post.path("requestBody").toString()).contains("SolicitudAdminResolucionCorreccion");
		assertThat(post.path("responses").path("200").toString()).contains("SolicitudAdminResultadoCorreccion");
		assertThat(post.path("responses").path("409").toString()).contains("VINCULO_NO_ACTIVO", "CUIL_DUPLICADO");
		assertThat(post.path("responses").path("503").toString()).contains("AUTOSERVICIO_CORRECCIONES_DESHABILITADO");
		assertThat(arbol.path("paths").path(RUTA + "/{id}").path("get").path("responses").path("200").toString())
				.contains("SolicitudAdminDetalleCorreccion");
		assertThat(arbol.path("paths").path(RUTA).path("get").path("parameters").toString())
				.contains("CORRECCION_IDENTIDAD", "CORRECCION_CONTACTO");
	}

	@Test
	void publicaElContratoDeCorreccionesDeAdultos() throws Exception {
		var arbol = arbol();
		var esquemas = arbol.path("components").path("schemas");
		assertThat(esquemas.path("SolicitudAdminResolucionCorreccionAdulto").path("properties").propertyNames())
				.containsExactlyInAnyOrder("accion", "versionEsperada", "versionTutorEsperada", "confirmado", "motivoCodigo",
						"motivoDetalle");
		assertThat(esquemas.path("SolicitudAdminDetalleCorreccionAdulto").path("properties").propertyNames()).contains(
				"tutorId", "nombreAdulto", "apellidoAdulto", "versionTutor", "adultoActivo", "verificacion", "familiaActiva",
				"solicitanteHabilitado", "identidad", "coincidencias");
		var post = arbol.path("paths").path(RUTA + "/{id}/resolucion").path("post");
		assertThat(post.path("requestBody").toString()).contains("SolicitudAdminResolucionCorreccionAdulto");
		assertThat(post.path("responses").path("200").toString()).contains("SolicitudAdminResultadoCorreccionAdulto");
		assertThat(post.path("responses").path("409").toString()).contains("ADULTO_NO_ELEGIBLE", "TUTOR_DUPLICADO");
		assertThat(arbol.path("paths").path(RUTA + "/{id}").path("get").path("responses").path("200").toString())
				.contains("SolicitudAdminDetalleCorreccionAdulto");
		assertThat(arbol.path("paths").path(RUTA).path("get").path("parameters").toString())
				.contains("CORRECCION_IDENTIDAD_ADULTO");
		assertThat(arbol.path("paths").path(RUTA).path("get").path("parameters").toString())
				.contains("TODAS", "Si se omite, ALTA_DEPORTISTA");
	}

	@Test
	void despachaPorTipoPersistidoYLasPropiedadesDeCorreccionNoAlcanzanAOtrosTipos() throws Exception {
		var id = UUID.randomUUID();
		var otro = UUID.randomUUID();
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var sesion = sesion(Rol.ADMIN);
		when(resolucionResponsabilidad.tipo(any(), eq(id))).thenReturn(Optional.of(Tipo.CORRECCION_CONTACTO));
		when(resolucionCorreccion.resolver(any(), eq(id), any()))
				.thenReturn(new Resultado(id, Estado.APROBADA, "1", otro, "2", List.of("partido"), 0));
		var aprobar = "{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"1\",\"confirmado\":true}";
		mvc.perform(post(RUTA + "/{id}/resolucion", id).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(aprobar)).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.camposAplicados[0]").value("partido"))
				.andExpect(jsonPath("$.resultadoVigenciaId").doesNotHaveJsonPath());
		for (var tipo : List.of(Tipo.ALTA_DEPORTISTA, Tipo.RESPONSABILIDAD)) {
			when(resolucionResponsabilidad.tipo(any(), eq(otro))).thenReturn(Optional.of(tipo));
			for (String cuerpo : List.of(aprobar,
					"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"confirmado\":true}",
					"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"confirmado\":null}",
					"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"versionDeportistaEsperada\":null}",
						"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"versionTutorEsperada\":null}")) {
				mvc.perform(post(RUTA + "/{id}/resolucion", otro).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
						.contentType("application/json").content(cuerpo)).andExpect(status().isBadRequest())
						.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
			}
		}
		// The athlete corrections reject the adult revision.
		mvc.perform(post(RUTA + "/{id}/resolucion", id).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(aprobar.replace("}", ",\"versionTutorEsperada\":\"0\"}")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
		verifyNoInteractions(solicitudesAdminService);
		verify(resolucionCorreccion, times(1)).resolver(any(), eq(id), any());
	}
}
