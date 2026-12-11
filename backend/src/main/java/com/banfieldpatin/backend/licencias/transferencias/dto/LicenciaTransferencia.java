package com.banfieldpatin.backend.licencias.transferencias.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Una licencia en el resumen de la temporada: {@code COBRO_PENDIENTE} (sin pago), {@code TRANSFERENCIA_PENDIENTE} (pagada, sin
 * marca vigente) o {@code TRANSFERIDA}.
 */
public record LicenciaTransferencia(UUID licenciaId, UUID deportistaId, String nombre, String apellido, String tipo,
		String situacion, String importe, String estado, LocalDate fechaPago, UUID transferenciaId,
		LocalDate fechaTransferencia, String version) {
}
