package com.banfieldpatin.backend.licencias;

import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * Implementación por defecto mientras no existan los pagos (U22-7a): ninguna licencia figura pagada, así que ningún cambio
 * de licencia se hace efectivo. Falla cerrado a propósito; U22-7a la reemplaza.
 */
@Component
public class PagosNoRegistrados implements PagosLicencia {

	@Override
	public boolean pagoCompleto(UUID escuelaId, UUID licenciaId) {
		return false;
	}
}
