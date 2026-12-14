package com.banfieldpatin.backend.competencias.dto;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.competencias.MotivoOmision;

/** Resultado de convocar: cada deportista pedido aparece en una sola lista. */
public record ConvocatoriaResultado(List<UUID> convocados, List<UUID> reconvocados, List<UUID> yaConvocados,
		List<Omitido> omitidos) {

	public record Omitido(UUID deportistaId, String nombre, String apellido, MotivoOmision motivo) {
	}
}
