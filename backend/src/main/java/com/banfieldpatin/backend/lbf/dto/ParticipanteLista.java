package com.banfieldpatin.backend.lbf.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.AdvertenciaCompetencia;
import com.banfieldpatin.backend.deportistas.EnmascaradoDni;
import com.banfieldpatin.backend.lbf.CategoriaCompetencia;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Un confirmado tal como irá a la lista. {@code categoria} es la definitiva: el ajuste si existe y, si no, la calculada.
 * {@code version} es la del ajuste ("0" si nunca hubo uno). Las advertencias informan y nunca impiden exportar.
 */
public record ParticipanteLista(UUID convocatoriaId, String apellido, String nombre, @JsonIgnore String dni,
		LocalDate fechaNacimiento, String rama, String divisional, String numeroCorredor,
		CategoriaCompetencia categoriaCalculada, CategoriaCompetencia categoriaAjustada, CategoriaCompetencia categoria,
		String version, List<AdvertenciaCompetencia> advertencias) {
	/** Es un listado: la respuesta nunca lleva el DNI completo, que solo sirve para escribir la planilla. */
	@JsonProperty("dniEnmascarado")
	public String dniEnmascarado() {
		return EnmascaradoDni.de(dni);
	}

	/** Los datos personales no se imprimen nunca (logs, excepciones). */
	@Override
	public String toString() {
		return "ParticipanteLista[convocatoriaId=" + convocatoriaId + "]";
	}
}
