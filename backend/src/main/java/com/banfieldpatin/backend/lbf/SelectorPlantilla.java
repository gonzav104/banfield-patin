package com.banfieldpatin.backend.lbf;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

import tools.jackson.databind.json.JsonMapper;

/**
 * Qué plantilla usa una lista (U10-BIS B3): la vigente de su escuela, temporada y tipo de competencia.
 *
 * <ul>
 * <li><b>Bandera apagada:</b> solo la copia de 2026 que trae el sistema, sin consultar las tablas de plantillas.</li>
 * <li><b>Sin ninguna activación:</b> 2026 sigue con esa copia; las demás temporadas no exportan.</li>
 * <li><b>Retirada sin reemplazo:</b> no hay plantilla, tampoco en 2026. Nunca se elige otra en silencio.</li>
 * </ul>
 */
@Component
public class SelectorPlantilla {

	private static final int TEMPORADA_DE_LA_COPIA = 2026;

	/** @param guardada nulo si es la copia que trae el sistema */
	record Elegida(String huella, PlantillasGuardadas.Registro guardada) {
	}

	private final PlantillasGuardadas guardadas;
	private final PlantillasPropiedades propiedades;

	public SelectorPlantilla(JdbcClient jdbc, PlantillasPropiedades propiedades, JsonMapper json) {
		this.guardadas = new PlantillasGuardadas(jdbc, json);
		this.propiedades = propiedades;
	}

	/** Solo mientras no hubo ninguna activación: si después se retiró, no se vuelve a la copia. */
	static boolean usaLaCopia(long versionDeVigencia, int anio) {
		return versionDeVigencia == 0 && anio == TEMPORADA_DE_LA_COPIA;
	}

	/** Vacío si no hay plantilla con qué exportar. */
	Optional<Elegida> elegir(UUID escuela, UUID temporada, int anio, TipoCompetencia tipo) {
		if (propiedades.habilitado()) {
			var vigencia = guardadas.vigencia(escuela, temporada, tipo);
			if (vigencia.version() > 0) {
				return Optional.ofNullable(vigencia.plantilla()).map(id -> guardadas.registro(escuela, id).orElseThrow())
						.map(r -> new Elegida(r.sha(), r));
			}
		}
		return usaLaCopia(0, anio) ? Optional.of(new Elegida(PlantillaAnual.para(anio, tipo).huella, null)) : Optional.empty();
	}
}
