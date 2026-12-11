package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * V39 con los roles reales: el runtime registra y anula la marca de transferencia solo con {@code autorizar-runtime-u22-7b.sql};
 * la base exige actor ADMIN, licencia pagada, fecha válida, una vigente por licencia, anulación terminal con motivo y versión, y
 * copia el importe del pago. Nadie borra ni reescribe una marca.
 */
@Tag("db")
class V39TransferenciaFederacionDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void runtimeTransfiereSoloPorLaViaAutorizadaYLaBaseExigeLasReglas() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v39");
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
		flyway.target("38").load().migrate();
		conceder(url, "c1", "u22-1", "u22-3", "u22-7a", "u22-4");
		assertThat(flyway.target("39").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v39");
		var admin = datos.admin(escuela, "u22-v39@admin.invalid", true);
		var cuenta = datos.usuarioFamilia(escuela, datos.familia(escuela, "Sintética", true), "u22-v39@familia.invalid");
		var dep = datos.deportista(escuela, "20593901", "Persona", "Sintética");
		var otro = datos.deportista(escuela, "20593902", "Otra", "Sintética");
		var temporada = datos.temporada(escuela, 2027, true);
		var pagada = datos.licenciaVigente(escuela, dep, temporada, "FEDERATIVA", admin);
		var impaga = datos.licenciaVigente(escuela, otro, temporada, "FEDERATIVA", admin);
		owner.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				VALUES (:e, :l, DATE '2026-03-01', :c, :a)
				""").param("e", escuela).param("l", pagada).param("c", datos.comprobante(escuela, dep, admin)).param("a", admin)
				.update();
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		assertThatThrownBy(() -> registrar(runtime, escuela, pagada, "2026-03-05", admin)).satisfies(e -> denegado((Throwable) e));
		conceder(url, "u22-7b");

		assertThatThrownBy(() -> registrar(runtime, escuela, pagada, "2026-03-05", cuenta)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		assertThatThrownBy(() -> registrar(runtime, escuela, impaga, "2026-03-05", admin))
				.hasMessageContaining("U22_TRANSFERENCIA_SIN_PAGO");
		for (String fecha : List.of("2026-02-28", "2099-01-01")) {
			assertThatThrownBy(() -> registrar(runtime, escuela, pagada, fecha, admin))
					.hasMessageContaining("U22_FECHA_TRANSFERENCIA_INVALIDA");
		}
		// Un ADMIN inactivo o de otra escuela no registra; desde otra escuela la licencia no tiene pago (el trigger filtra por escuela).
		var inactivo = datos.admin(escuela, "u22-v39-baja@admin.invalid", false);
		var otraEscuela = datos.escuela("u22-v39-otra");
		var adminAjeno = datos.admin(otraEscuela, "u22-v39@otra.invalid", true);
		assertThatThrownBy(() -> registrar(runtime, escuela, pagada, "2026-03-05", inactivo)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		assertThatThrownBy(() -> registrar(runtime, escuela, pagada, "2026-03-05", adminAjeno)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		assertThatThrownBy(() -> registrar(runtime, otraEscuela, pagada, "2026-03-05", adminAjeno))
				.hasMessageContaining("U22_TRANSFERENCIA_SIN_PAGO");
		var id = registrar(runtime, escuela, pagada, "2026-03-05", admin);
		assertThat(runtime.sql("SELECT importe::text || '|' || estado || '|' || version FROM gestion_patin.transferencia_federacion WHERE id = :id")
				.param("id", id).query(String.class).single()).isEqualTo("1000.00|VIGENTE|0");
		// Una sola vigente por licencia.
		assertThatThrownBy(() -> registrar(runtime, escuela, pagada, "2026-03-06", admin))
				.hasMessageContaining("uq_transferencia_vigente_por_licencia");

		// Anulación: solo VIGENTE -> ANULADA, con motivo, versión siguiente y actor ADMIN; el resto no cambia.
		assertThatThrownBy(() -> anular(runtime, id, 1, null, admin)).hasMessageContaining("ck_transferencia_anulacion");
		assertThatThrownBy(() -> anular(runtime, id, 1, "   ", admin)).hasMessageContaining("ck_transferencia_anulacion");
		assertThatThrownBy(() -> anular(runtime, id, 2, "Error", admin)).hasMessageContaining("U22_VERSION_INVALIDA");
		assertThatThrownBy(() -> anular(runtime, id, 1, "Error", cuenta)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		anular(runtime, id, 1, "Fecha equivocada", admin);
		assertThat(runtime.sql("SELECT estado || '|' || (anulado_en IS NOT NULL) FROM gestion_patin.transferencia_federacion WHERE id = :id")
				.param("id", id).query(String.class).single()).isEqualTo("ANULADA|true");
		assertThatThrownBy(() -> runtime.sql("""
				UPDATE gestion_patin.transferencia_federacion SET estado = 'VIGENTE', version = 2, anulado_por = :a WHERE id = :id
				""").param("a", admin).param("id", id).update()).hasMessageContaining("U22_TRANSICION_INVALIDA");
		var segunda = registrar(runtime, escuela, pagada, "2026-03-07", admin);
		assertThat(segunda).isNotEqualTo(id);

		// El runtime no escribe el importe, las fechas de registro o anulación ni otras columnas, ni borra; el propietario tampoco
		// cambia lo registrado ni borra.
		for (String sql : List.of("UPDATE gestion_patin.transferencia_federacion SET importe = 1",
				"UPDATE gestion_patin.transferencia_federacion SET fecha_transferencia = DATE '2026-03-08'",
				"UPDATE gestion_patin.transferencia_federacion SET nota = 'x'",
				"UPDATE gestion_patin.transferencia_federacion SET anulado_en = now()",
				"INSERT INTO gestion_patin.transferencia_federacion (escuela_id, licencia_id, fecha_transferencia, registrado_por, importe) "
						+ "SELECT escuela_id, licencia_id, fecha_transferencia, registrado_por, 1 FROM gestion_patin.transferencia_federacion",
				"DELETE FROM gestion_patin.transferencia_federacion", "TRUNCATE gestion_patin.transferencia_federacion")) {
			assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(e -> denegado((Throwable) e));
		}
		assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.transferencia_federacion SET nota = 'x', version = version + 1, anulado_por = registrado_por WHERE id = :id")
				.param("id", segunda).update()).hasMessageContaining("U22_IDENTIDAD_INMUTABLE");
		for (String sql : List.of("DELETE FROM gestion_patin.transferencia_federacion",
				"TRUNCATE gestion_patin.transferencia_federacion CASCADE")) {
			assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("U22_HISTORIAL_INMUTABLE");
		}
		// Ni siquiera el propietario da de alta una marca ya anulada o con otro importe.
		assertThatThrownBy(() -> owner.sql("""
				INSERT INTO gestion_patin.transferencia_federacion (escuela_id, licencia_id, fecha_transferencia, registrado_por, estado,
				    motivo_anulacion, anulado_por, anulado_en)
				VALUES (:e, :l, DATE '2026-03-05', :a, 'ANULADA', 'x', :a, now())
				""").param("e", escuela).param("l", pagada).param("a", admin).update()).hasMessageContaining("U22_ALTA_INVALIDA");
		assertThat(owner.sql("SELECT count(*) FROM gestion_patin.transferencia_federacion").query(Long.class).single()).isEqualTo(2);
	}

	private static UUID registrar(JdbcClient runtime, UUID escuela, UUID licencia, String fecha, UUID actor) {
		return runtime.sql("""
				INSERT INTO gestion_patin.transferencia_federacion (escuela_id, licencia_id, fecha_transferencia, registrado_por)
				VALUES (:e, :l, CAST(:f AS date), :a) RETURNING id
				""").param("e", escuela).param("l", licencia).param("f", fecha).param("a", actor).query(UUID.class).single();
	}

	private static void anular(JdbcClient runtime, UUID id, long version, String motivo, UUID actor) {
		runtime.sql("""
				UPDATE gestion_patin.transferencia_federacion
				SET estado = 'ANULADA', motivo_anulacion = :m, version = :v, anulado_por = :a WHERE id = :id
				""").param("m", motivo).param("v", version).param("a", actor).param("id", id).update();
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
