package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Marca de que el importe cobrado de una licencia se transfirió a la federación (U22-7b): la fecha de la transferencia y una
 * nota opcional (por ejemplo, la referencia a la carpeta del comprobante). El importe no se informa: es el del pago.
 * La fecha futura la rechaza el servicio contra la fecha de la base, no contra el reloj de la JVM.
 */
public record RegistroTransferencia(@NotNull LocalDate fechaTransferencia, @Size(max = 500) String nota) {

	@Override
	public String toString() {
		return "RegistroTransferencia[fechaTransferencia=" + fechaTransferencia + ", nota=" + (nota == null ? "null" : "***") + "]";
	}
}
