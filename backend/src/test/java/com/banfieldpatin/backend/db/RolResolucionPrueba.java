package com.banfieldpatin.backend.db;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;

import com.banfieldpatin.backend.compartido.bd.ConexionesResolucionAdmin;

/** Provisionamiento del login aislado solo en PostgreSQL descartable; nunca es el usuario del fixture. */
final class RolResolucionPrueba {
	static final String ROL = ConexionesResolucionAdmin.ROL;
	static final String CLAVE = "solo-resolucion-testcontainers";

	private RolResolucionPrueba() { }

	static void crear(Connection admin) throws SQLException {
		try (var stmt = admin.createStatement()) {
			stmt.execute("""
					DO $$
					BEGIN
					    IF to_regrole('%s') IS NULL THEN
					        CREATE ROLE %s LOGIN NOINHERIT PASSWORD '%s';
					    END IF;
					END;
					$$
					""".formatted(ROL, ROL, CLAVE));
		}
	}

	static void conceder(Connection propietario) throws Exception {
		try (var stmt = propietario.createStatement()) {
			stmt.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c3b.sql")));
		}
	}
}
