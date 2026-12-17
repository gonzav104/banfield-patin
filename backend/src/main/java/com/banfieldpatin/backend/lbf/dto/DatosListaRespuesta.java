package com.banfieldpatin.backend.lbf.dto;

import java.util.List;
import java.util.UUID;

/** Cabecera propia y responsables vigentes de una competencia; {@code version} "0" si la cabecera no se cargó. */
public record DatosListaRespuesta(UUID competenciaId, String organizador, String categoriaEncabezado, String version,
		List<ResponsableRespuesta> responsables) {
}
