package com.banfieldpatin.backend.empadronamiento;

import java.util.UUID;

/**
 * Puerto del checklist federativo (RF-12). Marcar listo y registrar la presentación lo consultan en la misma transacción
 * que la transición. La implementación es el checklist federativo de U22-2 ({@code ChecklistFederativoService}).
 */
public interface RequisitosEmpadronamiento {

	/**
	 * Códigos de los requisitos obligatorios incumplidos del deportista en esa temporada; vacío solo si el checklist está
	 * completo. Se evalúa con los datos actuales en cada llamada.
	 */
	java.util.List<String> incumplidos(UUID escuelaId, UUID deportistaId, UUID temporadaId);
}
