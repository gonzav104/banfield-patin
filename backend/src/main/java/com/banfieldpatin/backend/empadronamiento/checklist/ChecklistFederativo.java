package com.banfieldpatin.backend.empadronamiento.checklist;

import java.util.List;
import java.util.UUID;

import com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento;

/**
 * Checklist federativo de un deportista en una temporada (RF-12, U22-2), calculado en cada lectura. No escribe estados:
 * {@code desactualizado} señala un trámite {@code LISTO_PARA_PRESENTAR} cuyo checklist dejó de estar completo e
 * {@code incidencia}, uno ya {@code PRESENTADO} o {@code EMPADRONADO} en esa situación (se conservan su estado e historial).
 * {@code estadoTramite} es {@code null} sin trámite abierto.
 */
public record ChecklistFederativo(UUID deportistaId, UUID temporadaId, int anio, boolean completo,
		EstadoEmpadronamiento estadoTramite, boolean desactualizado, boolean incidencia, List<String> avisos,
		List<RequisitoFederativo> requisitos) {

	/** La vigencia del apto de esa temporada usa la regla provisional de U21 ({@code ReglaVigenciaApto}, confirmada para 2026 y 2027). */
	public static final String AVISO_REGLA_APTO_PROVISIONAL = "REGLA_VIGENCIA_APTO_PROVISIONAL";
	public static final String AVISO_MATRICULA_NO_NUMERICA = "MATRICULA_MEDICO_NO_NUMERICA";
	/** El formulario pide un correo «uno por persona»; el club usa el institucional para todos (sujeto a aceptación federativa). */
	public static final String AVISO_CORREO_COMPARTIDO = "CORREO_INSTITUCIONAL_COMPARTIDO";

	public ChecklistFederativo {
		avisos = List.copyOf(avisos);
		requisitos = List.copyOf(requisitos);
	}
}
