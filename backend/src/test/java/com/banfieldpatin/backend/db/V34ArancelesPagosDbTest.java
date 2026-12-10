package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * V34 con los roles reales: el runtime configura aranceles y registra pagos solo con {@code autorizar-runtime-u22-7a.sql}; la
 * base congela el importe de la licencia, admite un único pago completo con comprobante válido, no deja cancelar una
 * solicitud pagada ni hacer efectivo un cambio sin pago, y los pagos no se modifican ni se borran.
 */
@Tag("db")
class V34ArancelesPagosDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void elImporteSeCongelaYCadaLicenciaTieneUnSoloPagoCompletoConComprobante() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v34");
		try {
			probar(bd);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = fuente(PostgresDescartable.url(), PostgresDescartable.usuario(), PostgresDescartable.clave()).getConnection();
					var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private void probar(String bd) throws Exception {
		String url = PostgresDescartable.urlDeBase(bd);
		var superusuario = fuente(url, PostgresDescartable.usuario(), PostgresDescartable.clave());
		try (var c = superusuario.getConnection(); var s = c.createStatement()) {
			s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
			s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
		}
		var flyway = Flyway.configure().dataSource(url, MIGRADOR, CLAVE).initSql("SET ROLE " + OWNER)
				.schemas("gestion_patin").defaultSchema("gestion_patin").cleanDisabled(true);
		flyway.target("33").load().migrate();
		conceder(url, "c1", "u22-1", "u22-3");
		assertThat(flyway.target("34").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v34");
		var admin = datos.admin(escuela, "u22-v34@admin.invalid", true);
		var dep = datos.deportista(escuela, "20593401", "Persona", "Sintética");
		var otro = datos.deportista(escuela, "20593402", "Otra", "Persona");
		var temporada = datos.temporada(escuela, 2027, true);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		// Sin las concesiones de u22-7a el runtime no configura aranceles; con ellas, sí (y u22-3 sigue pasando su control).
		assertThatThrownBy(() -> arancel(runtime, escuela, temporada, "FEDERATIVA", "15000", admin)).satisfies(V34ArancelesPagosDbTest::denegado);
		conceder(url, "u22-3", "u22-7a");
		assertThatThrownBy(() -> registrar(runtime, escuela, dep, temporada, "FEDERATIVA", admin))
				.hasMessageContaining("U22_ARANCEL_NO_CONFIGURADO");
		arancel(runtime, escuela, temporada, "FEDERATIVA", "15000", admin);
		arancel(runtime, escuela, temporada, "NACIONAL", "42000.50", admin);
		assertThatThrownBy(() -> arancel(runtime, escuela, temporada, "PROMOCIONAL", "1", admin)).hasMessageContaining("ck_arancel_tipo");
		assertThatThrownBy(() -> arancel(runtime, escuela, temporada, "FEDERATIVA", "1", admin)).hasMessageContaining("uq_arancel_temporada_tipo");
		assertThatThrownBy(() -> runtime.sql("DELETE FROM gestion_patin.arancel_licencia").update()).satisfies(V34ArancelesPagosDbTest::denegado);

		var federativa = registrar(runtime, escuela, dep, temporada, "FEDERATIVA", admin);
		// El nuevo importe del arancel no toca la licencia registrada, y nadie cambia el importe congelado.
		runtime.sql("""
				UPDATE gestion_patin.arancel_licencia SET importe = 16000, version = version + 1, actualizado_por = :a
				WHERE temporada_id = :t AND tipo = 'FEDERATIVA'
				""").param("a", admin).param("t", temporada).update();
		assertThat(importe(owner, federativa)).isEqualTo("15000.00");
		assertThatThrownBy(() -> runtime.sql("UPDATE gestion_patin.licencia SET importe = 1 WHERE id = :id").param("id", federativa).update())
				.satisfies(V34ArancelesPagosDbTest::denegado);
		assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.licencia SET importe = 1 WHERE id = :id").param("id", federativa).update())
				.hasMessageContaining("U22_IDENTIDAD_INMUTABLE");

		var nacional = pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", federativa, admin);
		assertThat(importe(owner, nacional)).isEqualTo("42000.50");
		estado(runtime, nacional, "SOLICITADA", 1, admin, null);
		estado(runtime, nacional, "APROBADA", 2, admin, null);
		// Sin pago no se hace efectivo el cambio, ni siquiera en la base.
		assertThatThrownBy(() -> efectivizar(url, federativa, nacional, admin)).hasMessageContaining("U22_PAGO_REQUERIDO");

		// Comprobante: del mismo deportista, del tipo comprobante y vigente; fecha no futura.
		var ajeno = datos.comprobante(escuela, otro, admin);
		assertThatThrownBy(() -> pagar(runtime, escuela, nacional, ajeno, "2026-03-01", admin)).hasMessageContaining("U22_COMPROBANTE_INVALIDO");
		var comprobante = datos.comprobante(escuela, dep, admin);
		assertThatThrownBy(() -> pagar(runtime, escuela, nacional, comprobante, "2999-01-01", admin)).hasMessageContaining("U22_FECHA_PAGO_FUTURA");
		assertThatThrownBy(() -> runtime.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, importe, fecha_pago, comprobante_id, registrado_por)
				VALUES (:e, :l, 1, DATE '2026-03-01', :c, :a)
				""").param("e", escuela).param("l", nacional).param("c", comprobante).param("a", admin).update())
				.satisfies(V34ArancelesPagosDbTest::denegado);
		pagar(runtime, escuela, nacional, comprobante, "2026-03-01", admin);
		assertThat(owner.sql("SELECT importe::text FROM gestion_patin.pago_licencia WHERE licencia_id = :l").param("l", nacional)
				.query(String.class).single()).isEqualTo("42000.50");
		assertThatThrownBy(() -> pagar(runtime, escuela, nacional, datos.comprobante(escuela, dep, admin), "2026-03-01", admin))
				.hasMessageContaining("uq_pago_licencia");
		assertThatThrownBy(() -> pagar(runtime, escuela, federativa, comprobante, "2026-03-01", admin)).hasMessageContaining("uq_pago_comprobante");
		assertThatThrownBy(() -> runtime.sql("UPDATE gestion_patin.pago_licencia SET fecha_pago = DATE '2026-01-01'").update())
				.satisfies(V34ArancelesPagosDbTest::denegado);
		assertThatThrownBy(() -> runtime.sql("DELETE FROM gestion_patin.pago_licencia").update()).satisfies(V34ArancelesPagosDbTest::denegado);
		for (String sql : List.of("UPDATE gestion_patin.pago_licencia SET fecha_pago = DATE '2026-01-01'",
				"DELETE FROM gestion_patin.pago_licencia", "TRUNCATE gestion_patin.pago_licencia",
				"DELETE FROM gestion_patin.arancel_licencia")) {
			assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("U22_HISTORIAL_INMUTABLE");
		}

		// Con pago, el cambio se hace efectivo; una solicitud pagada no se cancela.
		efectivizar(url, federativa, nacional, admin);
		assertThat(vigentes(owner, dep, temporada)).containsExactly(nacional + ":NACIONAL");
		var otraFederativa = registrar(runtime, escuela, otro, temporada, "FEDERATIVA", admin);
		var otraNacional = pedirCambio(runtime, escuela, otro, temporada, "NACIONAL", otraFederativa, admin);
		pagar(runtime, escuela, otraNacional, datos.comprobante(escuela, otro, admin), "2026-03-01", admin);
		assertThatThrownBy(() -> cancelar(runtime, otraNacional, 1, admin, "Desistió")).hasMessageContaining("U22_CANCELACION_NO_PERMITIDA");
	}

	private static void arancel(JdbcClient db, UUID escuela, UUID temporada, String tipo, String importe, UUID actor) {
		db.sql("""
				INSERT INTO gestion_patin.arancel_licencia (escuela_id, temporada_id, tipo, importe, actualizado_por)
				VALUES (:e, :t, :tipo, CAST(:importe AS numeric), :a)
				""").param("e", escuela).param("t", temporada).param("tipo", tipo).param("importe", importe).param("a", actor).update();
	}

	private static void pagar(JdbcClient db, UUID escuela, UUID licencia, UUID comprobante, String fecha, UUID actor) {
		db.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				VALUES (:e, :l, CAST(:f AS date), :c, :a)
				""").param("e", escuela).param("l", licencia).param("f", fecha).param("c", comprobante).param("a", actor).update();
	}

	private static String importe(JdbcClient db, UUID licencia) {
		return db.sql("SELECT importe::text FROM gestion_patin.licencia WHERE id = :id").param("id", licencia).query(String.class).single();
	}

	private static void efectivizar(String url, UUID federativa, UUID nacional, UUID actor) throws Exception {
		try (Connection c = fuente(url, RUNTIME, CLAVE).getConnection()) {
			c.setAutoCommit(false);
			var tx = JdbcClient.create(new SingleConnectionDataSource(c, true));
			situacion(tx, federativa, "REEMPLAZADA", 1, actor);
			situacion(tx, nacional, "VIGENTE", 3, actor);
			c.commit();
		}
	}

	private static void cancelar(JdbcClient db, UUID id, long version, UUID actor, String motivo) {
		db.sql("""
				UPDATE gestion_patin.licencia SET situacion = 'CANCELADA', observaciones = :o, version = :v, actualizado_por = :a
				WHERE id = :id
				""").param("o", motivo).param("v", version).param("a", actor).param("id", id).update();
	}

	private static UUID registrar(JdbcClient db, UUID escuela, UUID dep, UUID temporada, String tipo, UUID actor) {
		return db.sql("""
				INSERT INTO gestion_patin.licencia (escuela_id, deportista_id, temporada_id, tipo, situacion, actualizado_por)
				VALUES (:e, :d, :t, :tipo, 'VIGENTE', :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("t", temporada).param("tipo", tipo).param("a", actor)
				.query(UUID.class).single();
	}

	private static UUID pedirCambio(JdbcClient db, UUID escuela, UUID dep, UUID temporada, String tipo, UUID vigente,
			UUID actor) {
		return db.sql("""
				INSERT INTO gestion_patin.licencia
				    (escuela_id, deportista_id, temporada_id, tipo, situacion, reemplaza_a, actualizado_por)
				VALUES (:e, :d, :t, :tipo, 'PENDIENTE_REEMPLAZO', :r, :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("t", temporada).param("tipo", tipo).param("r", vigente)
				.param("a", actor).query(UUID.class).single();
	}

	private static void estado(JdbcClient db, UUID id, String estado, long version, UUID actor, String observacion) {
		db.sql("""
				UPDATE gestion_patin.licencia SET estado = :s, version = :v, actualizado_por = :a, observaciones = :o
				WHERE id = :id
				""").param("s", estado).param("v", version).param("a", actor).param("o", observacion).param("id", id).update();
	}

	private static void situacion(JdbcClient db, UUID id, String situacion, long version, UUID actor) {
		db.sql("UPDATE gestion_patin.licencia SET situacion = :s, version = :v, actualizado_por = :a WHERE id = :id")
				.param("s", situacion).param("v", version).param("a", actor).param("id", id).update();
	}

	private static List<String> vigentes(JdbcClient db, UUID dep, UUID temporada) {
		return db.sql("""
				SELECT id || ':' || tipo FROM gestion_patin.licencia
				WHERE deportista_id = :d AND temporada_id = :t AND situacion = 'VIGENTE'
				""").param("d", dep).param("t", temporada).query(String.class).list();
	}

	private static void denegado(Throwable e) {
		assertThat(((SQLException) ((DataAccessException) e).getMostSpecificCause()).getSQLState()).isEqualTo("42501");
	}

	private static void conceder(String url, String... cortes) throws Exception {
		try (var c = fuente(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : cortes) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
	}

	private static DriverManagerDataSource fuente(String url, String usuario, String clave) {
		return new DriverManagerDataSource(url, usuario, clave);
	}
}
