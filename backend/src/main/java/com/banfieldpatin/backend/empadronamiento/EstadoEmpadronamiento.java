package com.banfieldpatin.backend.empadronamiento;

/** Estados del trámite federativo (D7, V1). {@code EMPADRONADO} es terminal en su temporada. */
public enum EstadoEmpadronamiento {
	PENDIENTE, LISTO_PARA_PRESENTAR, PRESENTADO, EMPADRONADO, OBSERVADO
}
