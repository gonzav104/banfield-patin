package com.banfieldpatin.backend.lbf;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** Revisiones sanitizadas. No se admite una plantilla de otra temporada como alternativa. */
enum PlantillaAnual {
	APM_2026("apm", "LBF APM 2026", 10, 4, null, "7a4a224a031d431c3f703dc7fd2bad39d47290b85e4244722855e9d661128447"),
	NACIONAL_2026("nacional", "LBF_Modelo_Intermedia", 13, 8,
			new MapaPlantilla("LBF_Modelo_Intermedia", "E6", "E7", "E8", "E9", "E11", 12, 13, 8, 21, 22,
					new MapaPlantilla.Columnas("A", "B", "C", "D", "E", "F", "G", "H")),
			"cf2a16b3fc1fc649f1ee2e49d6ada963ba2a0bef4592c7ca06a800df0395996a");

	private final String recurso;
	final String hoja;
	final int primeraFila;
	final int capacidadInicial;
	/** Nulo en APM, que no usa la edición selectiva. */
	final MapaPlantilla mapa;
	final String huella;

	PlantillaAnual(String nombre, String hoja, int primeraFila, int capacidadInicial, MapaPlantilla mapa, String huella) {
		this.recurso = "/lbf/2026/" + nombre + ".xlsx";
		this.hoja = hoja;
		this.primeraFila = primeraFila;
		this.capacidadInicial = capacidadInicial;
		this.mapa = mapa;
		this.huella = huella;
	}

	static PlantillaAnual para(int temporada, TipoCompetencia tipo) {
		if (temporada != 2026) {
			throw new IllegalArgumentException("No hay plantilla aprobada para la temporada.");
		}
		return switch (tipo) {
			case APM -> APM_2026;
			case NACIONAL -> NACIONAL_2026;
		};
	}

	byte[] abrir() throws IOException {
		try (var entrada = PlantillaAnual.class.getResourceAsStream(recurso)) {
			if (entrada == null) {
				throw new IOException("Plantilla no disponible.");
			}
			byte[] contenido = entrada.readAllBytes();
			byte[] resumen = MessageDigest.getInstance("SHA-256").digest(contenido);
			if (!huella.equals(HexFormat.of().formatHex(resumen))) {
				throw new IOException("La plantilla no corresponde a la revisión aprobada.");
			}
			return contenido;
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
