package com.banfieldpatin.backend.licencias;

/**
 * Lugar de la licencia en su temporada: una sola {@link #VIGENTE} por deportista y temporada; una
 * {@link #PENDIENTE_REEMPLAZO} mientras el cambio Federativa -> Nacional no se hace efectivo; {@link #REEMPLAZADA} la
 * anterior, que se conserva con su historial; {@link #CANCELADA} una solicitud de cambio que ADMIN canceló antes de presentarla
 * (U22-3b), también conservada.
 */
public enum SituacionLicencia {
	VIGENTE, PENDIENTE_REEMPLAZO, REEMPLAZADA, CANCELADA
}
