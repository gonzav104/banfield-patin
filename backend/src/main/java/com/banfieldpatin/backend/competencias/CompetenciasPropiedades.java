package com.banfieldpatin.backend.competencias;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de las competencias (banfield.competencias.*).
 *
 * <p>{@code habilitado}: control efectivo del backend. Con {@code false} (valor por defecto) toda escritura responde 503
 * {@code COMPETENCIAS_DESHABILITADAS} antes de leer o bloquear nada; las lecturas ADMIN siguen disponibles y las de FAMILIA responden {@code habilitado=false} sin datos. No se habilita
 * sin V41 y {@code autorizar-runtime-f6.sql} aplicados.
 *
 * <p>{@code lockTimeout}: espera máxima del bloqueo de fila de la competencia (100 ms a 30 s; por defecto 3 s) antes de
 * responder 409 {@code CONFLICTO_CONCURRENCIA}.
 */
@ConfigurationProperties("banfield.competencias")
public record CompetenciasPropiedades(@DefaultValue("false") boolean habilitado,
		@DefaultValue("PT3S") Duration lockTimeout) {

	static final Duration MINIMO = Duration.ofMillis(100);
	static final Duration MAXIMO = Duration.ofSeconds(30);

	public CompetenciasPropiedades {
		if (lockTimeout == null || lockTimeout.compareTo(MINIMO) < 0 || lockTimeout.compareTo(MAXIMO) > 0) {
			throw new IllegalStateException("banfield.competencias.lock-timeout debe estar entre 100 ms y 30 s");
		}
	}
}
