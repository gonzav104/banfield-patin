package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.familias.solicitudes.SolicitudesResponsabilidadesService.AltaHttp;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudResponsabilidadDtos.ResultadoAlta;
import com.banfieldpatin.backend.usuarios.Rol;

class OpenApiResponsabilidadesTest extends BaseOpenApiWebMvc {
	private static final String RUTA = "/api/familia/solicitudes/responsabilidades";

	@Test
	void documentaLasOperacionesFamiliaresYLaRepeticionSinCrearOtraSolicitud() throws Exception {
		var rutas = arbol().path("paths");
		var lista = rutas.path(RUTA);
		var detalle = rutas.path(RUTA + "/{id}");
		assertThat(lista.path("get").path("responses").has("200")).isTrue();
		var alta = lista.path("post").path("responses");
		for (String codigo : new String[] {"200", "201", "404", "409", "429", "503"}) {
			assertThat(alta.has(codigo)).as("POST %s", codigo).isTrue();
		}
		assertThat(detalle.path("get").path("responses").has("404")).isTrue();
		assertThat(detalle.path("put").path("responses").has("409")).isTrue();
		assertThat(detalle.path("delete").path("responses").has("204")).isTrue();
		assertThat(rutas.path("/api/familia/solicitudes/deportistas").path("post").path("responses").has("201")).isTrue();
	}

	@Test
	void documentaReferenciasNominalesOpcionalesSoloEnLasLecturasDeC4() throws Exception {
		var esquemas = arbol().path("components").path("schemas");
		for (String nombre : new String[] {"SolicitudResponsabilidadResumen", "SolicitudResponsabilidadDetalle", "SolicitudAdminDetalleC4"}) {
			var esquema = esquemas.path(nombre);
			assertThat(esquema.path("properties").path("referencias").path("$ref").asString())
					.as(nombre).endsWith("/ReferenciasResponsabilidad");
			assertThat(esquema.path("required").toString()).as(nombre).doesNotContain("referencias");
		}
		assertThat(esquemas.path("ReferenciasResponsabilidad").path("properties").propertyNames())
				.containsExactlyInAnyOrder("adulto", "deportista");
		assertThat(esquemas.path("NombreReferenciaResponsabilidad").path("properties").propertyNames())
				.containsExactlyInAnyOrder("nombre", "apellido");
		for (String nombre : new String[] {"SolicitudResponsabilidadResultadoAlta", "SolicitudAdminResultadoC4"}) {
			assertThat(esquemas.path(nombre).path("properties").has("referencias")).as(nombre).isFalse();
		}
	}

	@Test
	void exigeFamiliaCsrfYClaveYResponde201ConLocation200SinLocationY204AlRetirar() throws Exception {
		var id = UUID.randomUUID();
		var alta = new ResultadoAlta(id, Estado.PENDIENTE);
		when(solicitudesResponsabilidadesService.crear(any(), any(), any(), any()))
				.thenReturn(new AltaHttp(201, alta), new AltaHttp(200, alta));
		var cuerpo = """
				{"tutorId":"%s","deportistaId":"%s","tipoDeclarado":"MADRE"}
				""".formatted(id, id);
		mvc.perform(get(RUTA)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA).cookie(sesion(Rol.ADMIN))).andExpect(status().isForbidden());
		mvc.perform(post(RUTA).cookie(sesion(Rol.FAMILIA)).contentType("application/json").content(cuerpo))
				.andExpect(status().isForbidden());
		mvc.perform(conCsrf(post(RUTA).contentType("application/json").content(cuerpo), sesion(Rol.FAMILIA)))
				.andExpect(status().isBadRequest());
		mvc.perform(conCsrf(post(RUTA).contentType("application/json").content(cuerpo), sesion(Rol.FAMILIA))
				.header("Idempotency-Key", id)).andExpect(status().isCreated())
				.andExpect(header().string("Location", RUTA + "/" + id)).andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(conCsrf(post(RUTA).contentType("application/json").content(cuerpo), sesion(Rol.FAMILIA))
				.header("Idempotency-Key", id)).andExpect(status().isOk()).andExpect(header().doesNotExist("Location"));
		mvc.perform(conCsrf(delete(RUTA + "/" + id).param("versionEsperada", "0"), sesion(Rol.FAMILIA)))
				.andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
	}
	private <T extends org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<T>> T conCsrf(
			T peticion, jakarta.servlet.http.Cookie sesion) throws Exception {
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return peticion.cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue());
	}
}
