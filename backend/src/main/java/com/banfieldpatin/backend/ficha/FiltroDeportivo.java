package com.banfieldpatin.backend.ficha;

import java.util.UUID;

/** Filtros del listado que dependen de una temporada. {@code temporadaId} nulo significa la temporada activa. */
public record FiltroDeportivo(UUID temporadaId, String categoria, String divisional) {

	public FiltroDeportivo {
		// Como se guardan los textos deportivos: recortados y con los espacios internos colapsados.
		categoria = categoria == null ? "" : categoria.strip().replaceAll("\\s+", " ");
		divisional = divisional == null ? "" : divisional.strip().replaceAll("\\s+", " ");
	}

	/** Si hace falta resolver una temporada para filtrar (o para validar la pedida). */
	boolean necesitaTemporada() {
		return temporadaId != null || !categoria.isEmpty() || !divisional.isEmpty();
	}
}
