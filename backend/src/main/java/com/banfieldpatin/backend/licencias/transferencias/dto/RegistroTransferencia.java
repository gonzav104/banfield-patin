package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/**
 * Marca de que el importe cobrado de una licencia se transfirió a la federación (U22-7b): la fecha de la transferencia y una
 * nota opcional (por ejemplo, la referencia a la carpeta del comprobante). El importe no se informa: es el del pago.
 */
public record RegistroTransferencia(@NotNull @PastOrPresent LocalDate fechaTransferencia, @Size(max = 500) String nota) {

	@Override
	public String toString() {
		return "RegistroTransferencia[fechaTransferencia=" + fechaTransferencia + ", nota=" + (nota == null ? "null" : "***") + "]";
	}
}
