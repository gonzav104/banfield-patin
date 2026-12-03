package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos.Resultado;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.usuarios.Rol;

class OpenApiResolucionResponsabilidadTest extends BaseOpenApiWebMvc {
	private static final String RUTA = "/api/admin/solicitudes-familiares";

	@Test
	void publicaContratosC3YC4SinAgregarConfirmarAlCatalogoC3() throws Exception {
		var arbol = arbol();
		var esquema = arbol.path("components").path("schemas");
		assertThat(esquema.path("SolicitudAdminResolucion").path("properties").path("accion").path("enum").toString())
				.doesNotContain("CONFIRMAR");
		assertThat(esquema.path("SolicitudAdminResolucionC4").path("properties").path("accion").path("enum").toString())
				.contains("CONFIRMAR", "OBSERVAR", "RECHAZAR").doesNotContain("CREAR_Y_VINCULAR");
		assertThat(esquema.path("SolicitudAdminResolucion").path("properties").path("motivoDetalle").path("maxLength").asInt())
				.isEqualTo(500);
		var detalleC4 = esquema.path("SolicitudAdminResolucionC4").path("properties").path("motivoDetalle");
		assertThat(detalleC4.has("maxLength")).isFalse();
		assertThat(detalleC4.path("description").asText()).contains("después de recortar");
		var resolucion = arbol.path("paths").path(RUTA + "/{id}/resolucion").path("post");
		assertThat(resolucion.path("requestBody").toString()).contains("SolicitudAdminResolucionC4", "SolicitudAdminResolucion");
		assertThat(resolucion.path("responses").path("409").toString()).contains("RESPONSABILIDAD_YA_VIGENTE");
		assertThat(resolucion.path("responses").path("200").toString()).contains("SolicitudAdminResultadoC4");
	}

	@Test
	void despachaPorTipoPersistidoYNoAdmiteConfirmarSobreC3NiCambiarPersonasEnC4() throws Exception {
		var id = UUID.randomUUID();
		var v = UUID.randomUUID();
		var ruta = RUTA + "/" + id + "/resolucion";
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var sesion = sesion(Rol.ADMIN);
		when(resolucionResponsabilidad.tipo(any(), eq(id))).thenReturn(Optional.of(Tipo.ALTA_DEPORTISTA), Optional.of(Tipo.RESPONSABILIDAD));
		when(resolucionResponsabilidad.resolver(any(), eq(id), any())).thenReturn(new Resultado(id, Estado.APROBADA, "1", v));
		var c = "{\"accion\":\"CONFIRMAR\",\"versionEsperada\":\"0\"}";
		mvc.perform(post(ruta).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(c)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
		mvc.perform(post(ruta).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(c))
				.andExpect(status().isOk()).andExpect(jsonPath("$.resultadoVigenciaId").value(v.toString()))
				.andExpect(jsonPath("$.deportistaId").doesNotHaveJsonPath());
		mvc.perform(post(ruta).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(c.replace("}", ",\"tutorId\":\"" + v + "\"}")))
				.andExpect(status().isBadRequest());
		mvc.perform(post(ruta).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(c.replace("}", ",\"deportistaId\":null}")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
		verifyNoInteractions(solicitudesAdminService);
		verify(resolucionResponsabilidad, times(1)).resolver(any(), eq(id), any());
	}

	@Test
	void longitudDelMotivoSeMideRecortadaSoloParaC4() throws Exception {
		var c3 = UUID.randomUUID();
		var c4 = UUID.randomUUID();
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var sesion = sesion(Rol.ADMIN);
		when(resolucionResponsabilidad.tipo(any(), eq(c3))).thenReturn(Optional.of(Tipo.ALTA_DEPORTISTA));
		when(resolucionResponsabilidad.tipo(any(), eq(c4))).thenReturn(Optional.of(Tipo.RESPONSABILIDAD));
		when(resolucionResponsabilidad.resolver(any(), eq(c4), any())).thenReturn(new Resultado(c4, Estado.OBSERVADA, "1", null));
		var texto = "a".repeat(500);
		var cuerpo = """
				{"accion":"OBSERVAR","versionEsperada":"0","motivoCodigo":"CONTACTE_AL_CLUB","motivoDetalle":"%s"}
				""";
		mvc.perform(post(RUTA + "/{id}/resolucion", c3).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(cuerpo.formatted(texto + " ")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"))
				.andExpect(jsonPath("$.detalles[0].campo").value("motivoDetalle"));
		mvc.perform(post(RUTA + "/{id}/resolucion", c4).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(cuerpo.formatted(" " + texto + " ")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OBSERVADA"));
		mvc.perform(post(RUTA + "/{id}/resolucion", c4).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(cuerpo.formatted(texto + "a ")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"))
				.andExpect(jsonPath("$.detalles[0].campo").value("motivoDetalle"));
		when(resolucionResponsabilidad.tipo(any(), eq(c3))).thenThrow(new ExcepcionNegocio(
				HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrió un error inesperado."));
		mvc.perform(post(RUTA + "/{id}/resolucion", c3).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(cuerpo.formatted(texto + " ")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"));
		verifyNoInteractions(solicitudesAdminService);
		verify(resolucionResponsabilidad, times(1)).resolver(any(), eq(c4), argThat(orden -> texto.equals(orden.motivoDetalle())));
	}
}
