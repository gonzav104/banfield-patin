package com.banfieldpatin.backend.empadronamiento;

import java.util.UUID;

/**
 * Puerto del checklist federativo (RF-12). Marcar listo y registrar la presentación lo consultan en la misma transacción
 * que la transición. U22-2 aporta la implementación real; hasta entonces {@link RequisitosNoEvaluables} rechaza siempre.
 */
public interface RequisitosEmpadronamiento {

	/** {@code true} solo si todos los requisitos obligatorios del deportista en esa temporada están completos y aprobados. */
	boolean completos(UUID escuelaId, UUID deportistaId, UUID temporadaId);
}
