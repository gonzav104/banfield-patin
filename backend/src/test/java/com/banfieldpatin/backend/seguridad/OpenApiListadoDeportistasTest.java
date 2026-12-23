package com.banfieldpatin.backend.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The admin athlete list keeps the page fields and adds the season filters, their options and the module flags. */
class OpenApiListadoDeportistasTest extends BaseOpenApiWebMvc {

	@Test
	void theListPublishesTheFiltersAndTheAddedFields() throws Exception {
		var api = arbol();
		var parameters = api.path("paths").path("/api/admin/deportistas").path("get").path("parameters").toString();
		var schemas = api.path("components").path("schemas");

		assertThat(api.path("paths").path("/api/admin/deportistas").path("get").path("responses").propertyNames())
				.contains("404");

		assertThat(parameters).contains("\"temporadaId\"", "\"categoria\"", "\"divisional\"", "\"incluirEstados\"", "\"estado\"", "\"busqueda\"");
		assertThat(schemas.path("ListadoDeportistas").path("properties").propertyNames()).contains("contenido", "pagina",
				"tamanio", "totalElementos", "temporadaId", "categorias", "divisionales", "modulos");
		assertThat(schemas.path("DeporteDeTemporada").path("properties").propertyNames())
				.containsExactlyInAnyOrder("categoria", "rama", "divisional", "numeroCorredor");
		assertThat(schemas.path("DeportistaResumen").path("properties").propertyNames()).contains("deportivo", "estadoDni",
				"apto", "empadronamiento").doesNotContain("dni", "edad", "fechaNacimiento");
		// The birth date stays in the individual sheet.
		assertThat(schemas.path("DeportistaDetalle").path("properties").propertyNames()).contains("fechaNacimiento");
	}
}
