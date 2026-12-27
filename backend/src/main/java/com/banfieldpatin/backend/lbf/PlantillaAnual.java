package com.banfieldpatin.backend.lbf;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/** Revisiones sanitizadas. No se admite una plantilla de otra temporada como alternativa. */
enum PlantillaAnual {
	APM_2026("apm",
			new MapaPlantilla("LBF APM 2026", "D6", null, "D7", "D8", null, 9, 11, 25, 38, 36,
					new MapaPlantilla.Columnas("A", "B", "C", "E", "D", "G", "H", "E", "F")),
			"ec1e839f641160235dd0ca87b23caf8d6eb9c6fa3de35197d4d88add907bfda2"),
	NACIONAL_2026("nacional",
			new MapaPlantilla("LBF_Modelo_Intermedia", "E6", "E7", "E8", "E9", "E11", 12, 13, 8, 21, 22,
					new MapaPlantilla.Columnas("A", "B", "C", "D", "E", "F", "G", "H", null)),
			"cf2a16b3fc1fc649f1ee2e49d6ada963ba2a0bef4592c7ca06a800df0395996a");

	private final String recurso;
	final MapaPlantilla mapa;
	final String huella;

	PlantillaAnual(String nombre, MapaPlantilla mapa, String huella) {
		this.recurso = "/lbf/2026/" + nombre + ".xlsx";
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
