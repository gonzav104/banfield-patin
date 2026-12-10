package com.banfieldpatin.backend.empadronamiento;

import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * Implementación por defecto mientras no exista el checklist federativo (U22-2): ningún trámite puede marcarse listo ni
 * presentarse. Falla cerrado a propósito; no presume requisitos que todavía no se evalúan. U22-2 la reemplaza.
 */
@Component
public class RequisitosNoEvaluables implements RequisitosEmpadronamiento {

	@Override
	public boolean completos(UUID escuelaId, UUID deportistaId, UUID temporadaId) {
		return false;
	}
}
