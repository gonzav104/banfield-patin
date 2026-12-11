package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Situación de transferencia de una licencia: su importe, si está pagada (y cuándo), la marca vigente si la hay y todas sus
 * marcas, la más reciente primero (historial).
 */
public record TransferenciasLicencia(UUID licenciaId, UUID deportistaId, UUID temporadaId, String tipo, String situacion,
		String importe, LocalDate fechaPago, TransferenciaDetalle vigente, List<TransferenciaDetalle> historial) {
}
