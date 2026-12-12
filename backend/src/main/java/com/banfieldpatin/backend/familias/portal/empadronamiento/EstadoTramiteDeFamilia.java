package com.banfieldpatin.backend.familias.portal.empadronamiento;

/**
 * Estado del trámite de empadronamiento tal como lo ve la FAMILIA: los del club más {@code SIN_INICIAR}, que significa que
 * todavía no hay un trámite abierto para esa temporada (no es un estado guardado).
 */
public enum EstadoTramiteDeFamilia {
	SIN_INICIAR, PENDIENTE, LISTO_PARA_PRESENTAR, PRESENTADO, EMPADRONADO, OBSERVADO
}
