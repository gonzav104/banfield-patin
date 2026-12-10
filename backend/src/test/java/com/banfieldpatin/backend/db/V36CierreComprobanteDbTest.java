package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * V36 con los roles reales: el pago bloquea su comprobante (FOR SHARE) hasta confirmar, así ningún cambio del comprobante se
 * intercala entre su validación y el registro del pago; al confirmar, el comprobante vuelve a poder bloquearse.
 */
@Tag("db")
class V36CierreComprobanteDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void elPagoBloqueaSuComprobanteHastaConfirmar() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v36");
		try {
			probar(bd);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = new DriverManagerDataSource(PostgresDescartable.url(), PostgresDescartable.usuario(),
					PostgresDescartable.clave()).getConnection(); var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private void probar(String bd) throws Exception {
		String url = PostgresDescartable.urlDeBase(bd);
		var superusuario = new DriverManagerDataSource(url, PostgresDescartable.usuario(), PostgresDescartable.clave());
		try (var c = superusuario.getConnection(); var s = c.createStatement()) {
			s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
			s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
		}
		Flyway.configure().dataSource(url, MIGRADOR, CLAVE).initSql("SET ROLE " + OWNER).schemas("gestion_patin")
				.defaultSchema("gestion_patin").cleanDisabled(true).load().migrate();
		try (var c = new DriverManagerDataSource(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : new String[] {"c1", "u22-1", "u22-3", "u22-7a"}) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}

		var datos = new DatosDb(JdbcClient.create(superusuario));
		var escuela = datos.escuela("u22-v36");
		var admin = datos.admin(escuela, "u22-v36@admin.invalid", true);
		var dep = datos.deportista(escuela, "20593601", "Persona", "Sintética");
		var temporada = datos.temporada(escuela, 2027, true);
		var licencia = datos.licenciaVigente(escuela, dep, temporada, "FEDERATIVA", admin);
		var comprobante = datos.comprobante(escuela, dep, admin);

		try (var pago = new DriverManagerDataSource(url, RUNTIME, CLAVE).getConnection();
				var otra = superusuario.getConnection()) {
			pago.setAutoCommit(false);
			try (var st = pago.prepareStatement("""
					INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
					VALUES (?, ?, DATE '2026-03-01', ?, ?)""")) {
				st.setObject(1, escuela);
				st.setObject(2, licencia);
				st.setObject(3, comprobante);
				st.setObject(4, admin);
				st.executeUpdate();
			}
			// Con el pago sin confirmar, cualquier cambio del comprobante (su UPDATE toma la fila FOR NO KEY UPDATE) espera.
			assertThatThrownBy(() -> bloquear(otra, comprobante))
					.isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("55P03"));
			pago.commit();
			bloquear(otra, comprobante);
		}
	}

	private static void bloquear(java.sql.Connection c, UUID documento) throws SQLException {
		try (var st = c.prepareStatement("SELECT id FROM gestion_patin.documento WHERE id = ? FOR NO KEY UPDATE NOWAIT")) {
			st.setObject(1, documento);
			st.executeQuery().close();
		}
	}
}
