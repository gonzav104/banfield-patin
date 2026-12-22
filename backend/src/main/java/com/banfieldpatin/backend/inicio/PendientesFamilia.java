package com.banfieldpatin.backend.inicio;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.documentos.EstadoRequisito;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.familias.portal.empadronamiento.EstadoTramiteDeFamilia;

/**
 * What the family can act on, grouped by athlete (RF-24). {@code habilitado=false} means every source of tasks is off, so
 * the screen must not claim that everything is up to date. {@code estados} has one entry per linked athlete, with or without
 * tasks.
 */
public record PendientesFamilia(boolean habilitado, List<DeportistaPendiente> deportistas, List<EstadoDeportista> estados) {

	public record DeportistaPendiente(UUID deportistaId, String nombre, String apellido, List<Tarea> tareas) {
	}

	/**
	 * Where one athlete stands. {@code null} means «not available» (module off, no active season or no sports data in it),
	 * never «nothing missing». {@code estadoDni} covers only the two sides of the athlete's DNI: the worst of both.
	 */
	public record EstadoDeportista(UUID deportistaId, EstadoRequisito estadoDni, EstadoApto apto,
			EstadoTramiteDeFamilia empadronamiento) {
	}

	/** {@code referencia} is the document type, the apto state or the competition name; never a reason written by ADMIN. */
	public record Tarea(Tipo tipo, String referencia) {
	}

	public enum Tipo {
		DOCUMENTO_FALTANTE, DOCUMENTO_OBSERVADO, APTO_PENDIENTE, COMPETENCIA_SIN_RESPONDER
	}
}
