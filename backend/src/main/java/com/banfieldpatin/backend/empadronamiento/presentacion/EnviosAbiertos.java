package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;

/**
 * Mientras un envío está {@code EN_ENVIO} o {@code INCIERTO} no se sabe si la federación lo recibió: ni se inicia otro ni se
 * transiciona el trámite a mano. Lo llaman las transiciones dentro de su transacción, con la fila del trámite ya bloqueada.
 */
public final class EnviosAbiertos {

	private EnviosAbiertos() {
	}

	static ExcepcionNegocio pendiente() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "ENVIO_FEDERATIVO_PENDIENTE",
				"Hay un envío a la federación sin resolver para este trámite.");
	}

	public static void exigirNinguno(JdbcClient jdbc, UUID escuela, UUID deportistaId, UUID temporadaId,
			TramiteFederativo tramite) {
		boolean abierto = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.envio_federativo
				               WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t AND tramite = :tramite
				                 AND estado IN ('EN_ENVIO', 'INCIERTO'))
				""").param("e", escuela).param("d", deportistaId).param("t", temporadaId).param("tramite", tramite.name())
				.query(Boolean.class).single();
		if (abierto) {
			throw pendiente();
		}
	}
}
