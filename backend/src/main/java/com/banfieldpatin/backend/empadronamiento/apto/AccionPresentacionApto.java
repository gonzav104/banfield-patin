package com.banfieldpatin.backend.empadronamiento.apto;

import static com.banfieldpatin.backend.empadronamiento.apto.EstadoPresentacionApto.LISTO_PARA_PRESENTAR;
import static com.banfieldpatin.backend.empadronamiento.apto.EstadoPresentacionApto.PENDIENTE;
import static com.banfieldpatin.backend.empadronamiento.apto.EstadoPresentacionApto.PRESENTADO;

/**
 * Transiciones de la presentación del apto (diseño U22 §3.3). V38 repite la tabla en la base. Marcar listo fija el documento
 * preparado; presentar exige que siga siendo el mismo, vigente y aprobado. {@code PRESENTADO} es terminal.
 */
public enum AccionPresentacionApto {
	MARCAR_LISTO(PENDIENTE, LISTO_PARA_PRESENTAR),
	VOLVER_A_PENDIENTE(LISTO_PARA_PRESENTAR, PENDIENTE),
	REGISTRAR_PRESENTACION(LISTO_PARA_PRESENTAR, PRESENTADO);

	private final EstadoPresentacionApto origen;
	private final EstadoPresentacionApto destino;

	AccionPresentacionApto(EstadoPresentacionApto origen, EstadoPresentacionApto destino) {
		this.origen = origen;
		this.destino = destino;
	}

	public EstadoPresentacionApto destino() {
		return destino;
	}

	boolean aplicaA(EstadoPresentacionApto actual) {
		return origen == actual;
	}

	/** Marcar listo y presentar revalidan empadronamiento, deportista activo y apto vigente y aprobado. */
	boolean exigeCondiciones() {
		return destino != PENDIENTE;
	}
}
