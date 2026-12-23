package com.banfieldpatin.backend.familias.vinculos;

import java.util.UUID;

/** Fila de {@link FamiliaDeportistaRepository#nombresActivosPorFamilia}: sin ningun otro dato personal. */
public record NombreDeportista(UUID familiaId, String nombre, String apellido) {

	@Override
	public String toString() {
		return "NombreDeportista[familiaId=" + familiaId + "]";
	}
}
