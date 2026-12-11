package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Una marca de transferencia, vigente o anulada. Solo ADMIN la ve. */
public record TransferenciaDetalle(UUID id, String estado, String version, String importe, LocalDate fechaTransferencia,
		String nota, UUID registradoPor, Instant registradoEn, String motivoAnulacion, UUID anuladoPor, Instant anuladoEn) {
}
