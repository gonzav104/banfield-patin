package com.banfieldpatin.backend.empadronamiento.checklist;

/**
 * Estado individual de un requisito del checklist federativo (U22-2). {@code NO_APLICA} no cuenta para completarlo; cualquier
 * otro estado distinto de {@code CUMPLIDO} lo deja incompleto.
 */
public enum EstadoRequisitoFederativo {
	CUMPLIDO, FALTA, VENCIDO, OBSERVADO, EN_REVISION, NO_APLICA
}
