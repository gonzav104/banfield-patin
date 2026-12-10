package com.banfieldpatin.backend.licencias;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** La licencia está pagada cuando tiene su único pago registrado (V34), que siempre es por el importe completo. */
@Component
class PagosLicenciaJdbc implements PagosLicencia {

	private final JdbcClient jdbc;

	PagosLicenciaJdbc(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean pagoCompleto(UUID escuelaId, UUID licenciaId) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.pago_licencia WHERE escuela_id = :escuela AND licencia_id = :licencia)
				""").param("escuela", escuelaId).param("licencia", licenciaId).query(Boolean.class).single();
	}
}
