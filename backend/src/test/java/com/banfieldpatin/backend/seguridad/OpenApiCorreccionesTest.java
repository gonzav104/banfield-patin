package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.familias.solicitudes.SolicitudesCorreccionesService.AltaHttp;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.ResultadoAlta;
import com.banfieldpatin.backend.usuarios.Rol;

class OpenApiCorreccionesTest extends BaseOpenApiWebMvc {
	private static final String RUTA = "/api/familia/solicitudes/correcciones";

	@Test
	void documentaLasOperacionesYCuerposCerradosSinPropiedadesDeValidacion() throws Exception {
		var documento = arbol();
		var alta = documento.path("paths").path(RUTA).path("post").path("responses");
		for (String codigo : new String[] {"200", "201", "400", "404", "409", "429", "503"}) {
			assertThat(alta.has(codigo)).as("POST %s", codigo).isTrue();
		}
		var esquemas = documento.path("components").path("schemas");
		assertThat(esquemas.path("SolicitudCorreccionAlta").path("properties").propertyNames())
				.containsExactlyInAnyOrder("deportistaId", "tutorId", "tipo", "identidad", "contacto");
		assertThat(esquemas.path("SolicitudCorreccionAlta").path("properties").path("tipo").path("enum").toString())
				.contains("CORRECCION_IDENTIDAD_ADULTO");
		assertThat(esquemas.path("SolicitudCorreccionResumen").path("properties").propertyNames())
				.contains("deportista", "adulto");
		assertThat(esquemas.path("SolicitudCorreccionDetalle").path("properties").propertyNames())
				.contains("deportistaId", "deportista", "tutorId", "adulto", "identidad", "contacto");
		assertThat(esquemas.path("SolicitudCorreccionCambio").path("properties").propertyNames())
				.containsExactlyInAnyOrder("identidad", "contacto", "versionEsperada");
		assertThat(esquemas.path("SolicitudCorreccionCambio").path("properties").path("versionEsperada").path("type").asString())
				.isEqualTo("string");
		assertThat(esquemas.path("SolicitudCorreccionIdentidad").path("properties").propertyNames())
				.containsExactlyInAnyOrder("nombre", "apellido", "dni", "cuil", "fechaNacimiento");
		assertThat(esquemas.path("SolicitudCorreccionIdentidadPropuesta").path("properties").propertyNames())
				.containsExactlyInAnyOrder("nombre", "apellido", "dniEnmascarado", "cuilPropuesto", "fechaNacimiento");
	}

	@Test
	void exigeFamiliaCsrfYClaveYResponde201ConLocation200SinLocationY204AlRetirar() throws Exception {
		var id = UUID.randomUUID();
		var alta = new ResultadoAlta(id, Estado.PENDIENTE);
		when(solicitudesCorreccionesService.crear(any(), any(), any(), any()))
				.thenReturn(new AltaHttp(201, alta), new AltaHttp(200, alta));
		var cuerpo = """
				{"deportistaId":"%s","tipo":"CORRECCION_CONTACTO","contacto":{}}
				""".formatted(id);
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
