package com.banfieldpatin.backend.licencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** El pago registrado de una licencia: importe completo, fecha, comprobante y quién lo registró. */
public record PagoLicencia(String importe, LocalDate fechaPago, UUID comprobanteId, UUID registradoPor, Instant registradoEn) {
}
