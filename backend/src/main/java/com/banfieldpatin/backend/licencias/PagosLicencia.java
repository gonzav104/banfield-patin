package com.banfieldpatin.backend.licencias;

import java.util.UUID;

/**
 * Si una licencia tiene su pago único y completo confirmado. Hacer efectivo el cambio Federativa -> Nacional lo exige
 * («No sustituir prematuramente la licencia vigente mientras la nueva esté pendiente de pago o confirmación»).
 * Como un pago siempre es por el importe completo (V34), una licencia con pago registrado está pagada y ya no se cancela.
 */
public interface PagosLicencia {

	boolean pagoCompleto(UUID escuelaId, UUID licenciaId);
}
