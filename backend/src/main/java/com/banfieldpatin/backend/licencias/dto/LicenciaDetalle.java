package com.banfieldpatin.backend.licencias.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Una licencia con su importe congelado, su pago ({@code null} si no tiene) y su historial completo, del más antiguo al más
 * reciente.
 */
public record LicenciaDetalle(UUID id, UUID deportistaId, UUID temporadaId, String tipo, String estado, String situacion,
		UUID reemplazaA, String importe, PagoLicencia pago, String version, String observacion, LocalDate fechaSolicitud, LocalDate fechaAprobacion,
		Instant creadoEn, Instant actualizadoEn, List<EntradaHistorialLicencia> historial) {
}
