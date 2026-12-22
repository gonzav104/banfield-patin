package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The family tasks publish the competition's public id, so the portal can open it without searching by name. */
class OpenApiPendientesFamiliaTest extends BaseOpenApiWebMvc {

	@Test
	void theTaskPublishesAnOptionalCompetitionId() throws Exception {
		var task = arbol().path("components").path("schemas").path("Tarea");

		assertThat(task.path("properties").path("competenciaId").path("format").asText()).isEqualTo("uuid");
		assertThat(task.path("required").toString()).doesNotContain("competenciaId");
	}
}
