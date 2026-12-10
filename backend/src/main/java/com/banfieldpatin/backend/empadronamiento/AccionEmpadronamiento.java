package com.banfieldpatin.backend.empadronamiento;

import static com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento.EMPADRONADO;
import static com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento.LISTO_PARA_PRESENTAR;
import static com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento.OBSERVADO;
import static com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento.PENDIENTE;
import static com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento.PRESENTADO;

/**
 * Transiciones que ADMIN puede pedir sobre un trámite (diseño U22 §3.1). Cada acción tiene un único origen y un único
 * destino; V31 repite la misma tabla en la base como segunda línea de defensa.
 *
 * <ul>
 * <li>{@link #MARCAR_LISTO} y {@link #REGISTRAR_PRESENTACION} exigen el checklist completo ({@link RequisitosEmpadronamiento}).</li>
 * <li>{@link #REGISTRAR_PRESENTACION} registra el envío; {@link #REGISTRAR_CONFIRMACION}, la confirmación federativa.</li>
 * <li>{@link #REGISTRAR_OBSERVACION} exige una observación.</li>
 * </ul>
 */
public enum AccionEmpadronamiento {
	MARCAR_LISTO(PENDIENTE, LISTO_PARA_PRESENTAR),
	VOLVER_A_PENDIENTE(LISTO_PARA_PRESENTAR, PENDIENTE),
	REGISTRAR_PRESENTACION(LISTO_PARA_PRESENTAR, PRESENTADO),
	REGISTRAR_CONFIRMACION(PRESENTADO, EMPADRONADO),
	REGISTRAR_OBSERVACION(PRESENTADO, OBSERVADO),
	RETOMAR(OBSERVADO, PENDIENTE);

	private final EstadoEmpadronamiento origen;
	private final EstadoEmpadronamiento destino;

	AccionEmpadronamiento(EstadoEmpadronamiento origen, EstadoEmpadronamiento destino) {
		this.origen = origen;
		this.destino = destino;
	}

	public EstadoEmpadronamiento origen() {
		return origen;
	}

	public EstadoEmpadronamiento destino() {
		return destino;
	}

	/** Si la acción exige el checklist federativo completo en el momento de ejecutarla. */
	public boolean exigeRequisitos() {
		return destino == LISTO_PARA_PRESENTAR || destino == PRESENTADO;
	}

	public boolean exigeObservacion() {
		return destino == OBSERVADO;
	}

	public boolean aplicaA(EstadoEmpadronamiento actual) {
		return origen == actual;
	}
}
