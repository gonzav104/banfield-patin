package com.banfieldpatin.backend.inicio;

import java.util.List;
import java.util.UUID;

/**
 * What the family can act on, grouped by athlete (RF-24). {@code habilitado=false} means every source module is off, so the
 * screen must not claim that everything is up to date.
 */
public record PendientesFamilia(boolean habilitado, List<DeportistaPendiente> deportistas) {

	public record DeportistaPendiente(UUID deportistaId, String nombre, String apellido, List<Tarea> tareas) {
	}

	/** {@code referencia} is the document type, the apto state or the competition name; never a reason written by ADMIN. */
	public record Tarea(Tipo tipo, String referencia) {
	}

	public enum Tipo {
		DOCUMENTO_FALTANTE, DOCUMENTO_OBSERVADO, APTO_PENDIENTE, COMPETENCIA_SIN_RESPONDER
	}
}
