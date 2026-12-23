package com.banfieldpatin.backend.ficha;

import java.util.UUID;

/** Filtros del listado que dependen de una temporada. {@code temporadaId} nulo significa la temporada activa. */
public record FiltroDeportivo(UUID temporadaId, String categoria, String divisional) {

	public FiltroDeportivo {
		categoria = categoria == null ? "" : categoria.strip();
		divisional = divisional == null ? "" : divisional.strip();
	}
}
