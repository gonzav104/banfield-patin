package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.banfieldpatin.backend.modulos.EstadoModulo;
import com.banfieldpatin.backend.modulos.Modulos;
import com.banfieldpatin.backend.usuarios.Rol;

/** M14: the published contract and the access rules of GET /api/modulos. */
class OpenApiModulosTest extends BaseOpenApiWebMvc {

	@Test
	void theContractIsAReadWithoutParametersAndAClosedStateVocabulary() throws Exception {
		var tree = arbol();
		var operation = tree.path("paths").path("/api/modulos").path("get");

		assertThat(tree.path("paths").path("/api/modulos").size()).isEqualTo(1);
		assertThat(operation.path("parameters").size()).isZero();
		assertThat(operation.path("responses").propertyNames()).contains("200", "401", "403");
		var states = tree.path("components").path("schemas").path("Modulos").path("properties").path("modulos")
				.path("additionalProperties").path("enum");
		assertThat(states.toString()).isEqualTo("[\"ACTIVO\",\"CONSULTA\"]");
	}

	@Test
	void onlyAFullSessionReadsItAndTheAnswerIsNeverCached() throws Exception {
		mvc.perform(get("/api/modulos")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/modulos").cookie(new jakarta.servlet.http.Cookie(COOKIE,
				tokens.emitirMfaPendiente(UUID.randomUUID(), UUID.randomUUID())))).andExpect(status().isForbidden());
		verifyNoInteractions(modulos);

		when(modulos.consultar(any())).thenReturn(new Modulos(Map.of("competencias", EstadoModulo.CONSULTA)));
		mvc.perform(get("/api/modulos").cookie(new jakarta.servlet.http.Cookie(COOKIE,
				tokens.emitir(UUID.randomUUID(), Rol.ADMIN, UUID.randomUUID(), null))))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.modulos.competencias").value("CONSULTA"));
	}
}
