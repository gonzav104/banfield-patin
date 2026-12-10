package com.banfieldpatin.backend.licencias;

import java.util.UUID;

/**
 * Si una licencia tiene su pago único y completo confirmado. Hacer efectivo el cambio Federativa -> Nacional lo exige
 * («No sustituir prematuramente la licencia vigente mientras la nueva esté pendiente de pago o confirmación»).
 * Los pagos llegan en U22-7a; hasta entonces responde {@link PagosNoRegistrados}.
 */
public interface PagosLicencia {

	boolean pagoCompleto(UUID escuelaId, UUID licenciaId);
}
