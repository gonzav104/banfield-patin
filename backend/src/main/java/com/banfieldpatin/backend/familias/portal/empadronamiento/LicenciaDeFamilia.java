package com.banfieldpatin.backend.familias.portal.empadronamiento;

import java.time.LocalDate;

/**
 * Una licencia de la temporada para la FAMILIA: lista CERRADA de campos. {@code importe} es el valor congelado al registrarla
 * (puede ser {@code null} si no tenía arancel). {@code pagada} y {@code fechaPago} salen del pago completo registrado por el
 * club. NO incluye el comprobante, quién lo registró, las observaciones ni el historial internos, la versión ni ningún total
 * del club.
 */
public record LicenciaDeFamilia(String tipo, String estado, String situacion, String importe, boolean pagada,
		LocalDate fechaPago) {
}
