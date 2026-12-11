package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.util.List;
import java.util.UUID;

/**
 * Totales de una temporada (U22-7b), cada licencia contada una vez: recaudado (pagos registrados, incluidas las licencias ya
 * reemplazadas), pendiente de cobro (licencias vigentes sin pago; un cambio en reemplazo sin pago figura en el detalle pero no suma hasta hacerse efectivo), transferido (marcas vigentes) y pendiente de
 * transferir (recaudado sin marca vigente). Importes con dos decimales.
 */
public record ResumenTransferencias(UUID temporadaId, String recaudado, String pendienteCobro, String transferido,
		String pendienteTransferir, List<LicenciaTransferencia> licencias) {
}
