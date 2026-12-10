package com.banfieldpatin.backend.empadronamiento;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración del empadronamiento federativo (banfield.empadronamiento.*).
 *
 * <p>{@code habilitado}: control efectivo del backend para el trámite (U22-1) y las licencias (U22-3). Con {@code false} (valor
 * por defecto) toda escritura responde 503 {@code EMPADRONAMIENTO_DESHABILITADO} antes de leer o bloquear nada; las lecturas
 * siguen disponibles. No se habilita sin V31, V32 y {@code autorizar-runtime-u22-1.sql} y {@code -u22-3.sql} aplicados.
 *
 * <p>{@code lockTimeout}: espera máxima del bloqueo de fila del trámite (100 ms a 30 s; por defecto 3 s) antes de responder
 * 409 {@code CONFLICTO_CONCURRENCIA}.
 */
@ConfigurationProperties("banfield.empadronamiento")
public record EmpadronamientoPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("PT3S") Duration lockTimeout) {

	static final Duration MINIMO = Duration.ofMillis(100);
	static final Duration MAXIMO = Duration.ofSeconds(30);

	public EmpadronamientoPropiedades {
		if (lockTimeout == null || lockTimeout.compareTo(MINIMO) < 0 || lockTimeout.compareTo(MAXIMO) > 0) {
			throw new IllegalStateException("banfield.empadronamiento.lock-timeout debe estar entre 100 ms y 30 s");
		}
	}
}
