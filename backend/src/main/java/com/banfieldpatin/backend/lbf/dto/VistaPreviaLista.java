package com.banfieldpatin.backend.lbf.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.TipoCompetencia;

/**
 * Foto de la lista de una competencia cerrada. {@code revision} identifica su contenido (todo menos la fecha de emisión) y
 * cambia ante cualquier cambio de los datos o de la plantilla.
 */
public record VistaPreviaLista(UUID competenciaId, TipoCompetencia formato, int temporada, String institucion,
		String evento, LocalDate fechaEvento, String organizador, String categoriaEncabezado,
		List<ResponsableRespuesta> responsables, List<ParticipanteLista> participantes, List<Faltante> faltantes,
		boolean exportable, String revision) {
}
