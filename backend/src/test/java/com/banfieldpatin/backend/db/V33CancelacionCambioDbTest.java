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
 * V33 con los roles reales: el runtime cancela una solicitud de cambio Federativa -> Nacional solo si sigue pendiente (no
 * presentada) y con motivo; la cancelada es terminal y se conserva con su motivo en el historial, la Federativa sigue vigente
 * y el cambio puede volver a pedirse. Las concesiones de u22-3 alcanzan: V33 no agrega ninguna.
 */
@Tag("db")
class V33CancelacionCambioDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void unaSolicitudPendienteSeCancelaConMotivoYElCambioPuedeVolverAPedirse() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v33");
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
		flyway.target("32").load().migrate();
		conceder(url, "c1", "u22-1", "u22-3");
		assertThat(flyway.target("33").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v33");
		var admin = datos.admin(escuela, "u22-v33@admin.invalid", true);
		var dep = datos.deportista(escuela, "20593301", "Persona", "Sintética");
		var temporada = datos.temporada(escuela, 2027, true);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		var federativa = registrar(runtime, escuela, dep, temporada, "FEDERATIVA", admin);
		var nacional = pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", federativa, admin);
		// Sin motivo no se cancela.
		for (String motivo : java.util.Arrays.asList(null, "  ")) {
			assertThatThrownBy(() -> cancelar(runtime, nacional, 1, admin, motivo))
					.hasMessageContaining("ck_licencia_cancelada_con_motivo");
		}
		cancelar(runtime, nacional, 1, admin, "El entrenador desistió");
		assertThat(vigentes(owner, dep, temporada)).containsExactly(federativa + ":FEDERATIVA");
		// La cancelada es terminal: ni estados ni situaciones.
		assertThatThrownBy(() -> estado(runtime, nacional, "SOLICITADA", 2, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		for (String situacion : List.of("PENDIENTE_REEMPLAZO", "VIGENTE", "REEMPLAZADA")) {
			assertThatThrownBy(() -> situacion(runtime, nacional, situacion, 2, admin)).as(situacion)
					.hasMessageContaining("U22_");
		}
		assertThat(owner.sql("""
				SELECT coalesce(situacion_anterior, '-') || '>' || situacion_nueva || ':' || coalesce(observacion, '')
				FROM gestion_patin.licencia_historial WHERE licencia_id = :id ORDER BY secuencia
				""").param("id", nacional).query(String.class).list())
				.containsExactly("->PENDIENTE_REEMPLAZO:", "PENDIENTE_REEMPLAZO>CANCELADA:El entrenador desistió");

		// El cambio se vuelve a pedir; una solicitud ya presentada (SOLICITADA) no se cancela.
		var otraNacional = pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", federativa, admin);
		estado(runtime, otraNacional, "SOLICITADA", 1, admin, null);
		assertThatThrownBy(() -> cancelar(runtime, otraNacional, 2, admin, "Tarde"))
				.hasMessageContaining("U22_CANCELACION_NO_PERMITIDA");
		// Tampoco la vigente ni una ya cancelada.
		assertThatThrownBy(() -> cancelar(runtime, federativa, 1, admin, "x")).hasMessageContaining("U22_TRANSICION_INVALIDA");
		assertThatThrownBy(() -> cancelar(runtime, nacional, 2, admin, "x")).hasMessageContaining("U22_TRANSICION_INVALIDA");
		// Y el cambio sigue completándose como en V32.
		estado(runtime, otraNacional, "APROBADA", 2, admin, null);
		assertThatThrownBy(() -> cancelar(runtime, otraNacional, 3, admin, "Aprobada")).hasMessageContaining("U22_CANCELACION_NO_PERMITIDA");
		try (Connection c = fuente(url, RUNTIME, CLAVE).getConnection()) {
			c.setAutoCommit(false);
			var tx = JdbcClient.create(new SingleConnectionDataSource(c, true));
			situacion(tx, federativa, "REEMPLAZADA", 1, admin);
			situacion(tx, otraNacional, "VIGENTE", 3, admin);
			c.commit();
		}
		assertThat(vigentes(owner, dep, temporada)).containsExactly(otraNacional + ":NACIONAL");
		assertThat(owner.sql("SELECT count(*) FROM gestion_patin.licencia WHERE deportista_id = :d").param("d", dep)
				.query(Long.class).single()).isEqualTo(3);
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

	private static void abrirTramite(JdbcClient db, UUID escuela, UUID dep, UUID temporada, UUID actor) {
		db.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a)
				""").param("e", escuela).param("d", dep).param("t", temporada).param("a", actor).update();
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
