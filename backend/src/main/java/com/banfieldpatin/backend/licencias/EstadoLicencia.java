package com.banfieldpatin.backend.licencias;

/** Estados de V1. {@code VENCIDA} existe en la base y ninguna transición la alcanza (no hay regla aprobada). */
public enum EstadoLicencia {
	PENDIENTE, SOLICITADA, APROBADA, OBSERVADA, VENCIDA
}
