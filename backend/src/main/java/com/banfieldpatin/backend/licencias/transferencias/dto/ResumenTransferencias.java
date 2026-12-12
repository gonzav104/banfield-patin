package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.util.List;
import java.util.UUID;

/**
 * Totales de una temporada (U22-7b), cada licencia contada una vez: recaudado (pagos registrados, incluidas las licencias ya
 * reemplazadas), pendiente de cobro (licencias vigentes sin pago), pendiente del cambio (el importe de las solicitudes de cambio a
 * Nacional todavía en reemplazo y sin pago: se informa aparte, no se suma a lo adeudado por la licencia que rige porque esa se deja de
 * cobrar si el cambio se hace efectivo, y tampoco se oculta), transferido (marcas vigentes) y pendiente de transferir (recaudado sin
 * marca vigente). Importes con dos decimales.
 */
public record ResumenTransferencias(UUID temporadaId, String recaudado, String pendienteCobro, String pendienteCambio,
		String transferido, String pendienteTransferir, List<LicenciaTransferencia> licencias) {
}
