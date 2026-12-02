package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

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
}
