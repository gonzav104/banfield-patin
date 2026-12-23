package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** What U10 adds to the competitions is optional: a client that does not know it keeps working. */
class OpenApiCompetenciasTest extends BaseOpenApiWebMvc {

	@Test
	void theNewParametersAreOptional() throws Exception {
		var paths = arbol().path("paths");
		var family = paths.path("/api/familia/competencias").path("get").path("parameters");
		var admin = paths.path("/api/admin/competencias").path("get").path("parameters");

		assertThat(family).filteredOn(p -> p.path("name").asString().equals("situacion")).singleElement().satisfies(p -> {
			assertThat(p.path("required").asBoolean()).isFalse();
			assertThat(p.path("schema").toString()).contains("PENDIENTES", "RESPONDIDAS", "CERRADAS", "HISTORIAL");
		});
		assertThat(admin).filteredOn(p -> p.path("name").asString().equals("tipo")).singleElement()
				.satisfies(p -> assertThat(p.path("required").asBoolean()).isFalse());
		assertThat(admin).filteredOn(p -> p.path("name").asString().equals("incluirConvocatoria")).singleElement()
				.satisfies(p -> assertThat(p.path("required").asBoolean()).isFalse());
	}

	@Test
	void theNewFieldsAreOptionalAndCarryOnlyCounts() throws Exception {
		var schemas = arbol().path("components").path("schemas");

		assertThat(schemas.path("CompetenciasDeFamilia").path("required").toString()).doesNotContain("resumen");
		assertThat(schemas.path("CompetenciaRespuesta").path("required").toString()).doesNotContain("convocatoria");
		assertThat(schemas.path("ResumenCompetenciasFamilia").path("properties").propertyNames()).containsExactlyInAnyOrder(
				"pendientes", "respondidas", "cerradas", "historial", "respuestasPendientes");
		assertThat(schemas.path("TotalesConvocatoria").path("properties").propertyNames()).containsExactlyInAnyOrder(
				"convocados", "participa", "noParticipa", "sinResponder", "desconvocados");
	}
}
