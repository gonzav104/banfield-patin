package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OpenApiListadoFamiliasTest extends BaseOpenApiWebMvc {

	@Test
	void theMembersAreOptionalAndCarryNothingButTheirName() throws Exception {
		var api = arbol();
		var parameters = api.path("paths").path("/api/admin/familias/listado").path("get").path("parameters");
		var schemas = api.path("components").path("schemas");

		assertThat(parameters.toString()).contains("\"estado\"", "\"busqueda\"", "\"incluirIntegrantes\"");
		assertThat(parameters).filteredOn(p -> p.path("name").asString().equals("incluirIntegrantes")).singleElement()
				.satisfies(p -> assertThat(p.path("required").asBoolean()).isFalse());
		assertThat(schemas.path("FamiliaAdminResumen").path("properties").propertyNames()).containsExactlyInAnyOrder("id",
				"nombreReferencia", "activa", "cantidadTutores", "cantidadDeportistasActivos", "tutores", "deportistas");
		assertThat(schemas.path("FamiliaAdminResumen").path("required").toString()).doesNotContain("tutores", "deportistas");
		assertThat(schemas.path("IntegranteFamilia").path("properties").propertyNames())
				.containsExactlyInAnyOrder("nombre", "apellido");
	}
}
