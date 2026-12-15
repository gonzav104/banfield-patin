package com.banfieldpatin.backend.competencias.dto;

import java.util.List;

/** Página de competencias de la familia; con el módulo apagado, {@code habilitado=false} y ningún dato. */
public record CompetenciasDeFamilia(boolean habilitado, List<CompetenciaDeFamilia> contenido, int pagina, int tamanio,
		long totalElementos) {
}
