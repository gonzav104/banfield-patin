package com.banfieldpatin.backend.licencias.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

/**
 * Pago único y completo de una licencia (U22-7a): la fecha en que se pagó y el comprobante, un documento
 * {@code COMPROBANTE_PAGO_LICENCIA} del deportista. El importe no se informa: es el congelado en la licencia.
 */
public record RegistroPago(@NotNull @PastOrPresent LocalDate fechaPago, @NotNull UUID comprobanteId) {
}
