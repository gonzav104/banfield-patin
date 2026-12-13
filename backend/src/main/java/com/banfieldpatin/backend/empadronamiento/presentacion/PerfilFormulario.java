package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;

import tools.jackson.databind.json.JsonMapper;

/**
 * Formulario federativo de un año, como dato versionado ({@code resources/federacion/<trámite>-<año>.json}): rótulos,
 * secciones y constantes. Un año sin perfil no se prepara: el formulario cambia de un año a otro.
 */
record PerfilFormulario(String formulario, String url, String idFormulario, Map<String, String> constantes, Map<String, String> licencias,
		List<Seccion> secciones) {

	record Seccion(String titulo, String cuando, List<Campo> campos) {
	}

	record Campo(String clave, String rotulo, Boolean opcional, String tipo) {
		boolean obligatorio() {
			return !Boolean.TRUE.equals(opcional);
		}
	}

	static Optional<PerfilFormulario> de(TramiteFederativo tramite, int anio) {
		var recurso = new ClassPathResource("federacion/" + tramite.perfil() + "-" + anio + ".json");
		if (!recurso.exists()) {
			return Optional.empty();
		}
		try (var entrada = recurso.getInputStream()) {
			return Optional.of(JsonMapper.shared().readValue(entrada, PerfilFormulario.class));
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}
}
