package com.banfieldpatin.backend.lbf.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.AdvertenciaCompetencia;
import com.banfieldpatin.backend.lbf.CategoriaCompetencia;

/**
 * Un confirmado tal como irá a la lista. {@code categoria} es la definitiva: el ajuste si existe y, si no, la calculada.
 * {@code version} es la del ajuste ("0" si nunca hubo uno). Las advertencias informan y nunca impiden exportar.
 */
public record ParticipanteLista(UUID convocatoriaId, String apellido, String nombre, String dni,
		LocalDate fechaNacimiento, String rama, String divisional, String numeroCorredor,
		CategoriaCompetencia categoriaCalculada, CategoriaCompetencia categoriaAjustada, CategoriaCompetencia categoria,
		String version, List<AdvertenciaCompetencia> advertencias) {
}
