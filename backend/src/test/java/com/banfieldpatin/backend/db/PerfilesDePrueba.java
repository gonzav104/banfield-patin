package com.banfieldpatin.backend.db;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Las pruebas usan la temporada del año en curso y el repositorio solo trae los formularios publicados (2026). Para que no
 * venzan con el calendario, se copian en el classpath de pruebas con el año en curso; no cambia qué años admite producción.
 */
final class PerfilesDePrueba {

	private PerfilesDePrueba() {
	}

	static void paraElAnio(int anio) {
		try {
			Path destino = Path.of(PerfilesDePrueba.class.getResource("/").toURI()).resolve("federacion");
			Files.createDirectories(destino);
			for (String tramite : new String[] { "empadronamiento", "apto" }) {
				if (PerfilesDePrueba.class.getResource("/federacion/" + tramite + "-" + anio + ".json") != null) {
					continue;
				}
				try (var origen = PerfilesDePrueba.class.getResourceAsStream("/federacion/" + tramite + "-2026.json")) {
					Files.copy(origen, destino.resolve(tramite + "-" + anio + ".json"));
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		} catch (URISyntaxException ex) {
			throw new IllegalStateException(ex);
		}
	}
}
