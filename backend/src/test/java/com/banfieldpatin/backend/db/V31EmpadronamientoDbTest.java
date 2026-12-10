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
 * V31 con los roles reales (propietario, migrador y runtime) en una base propia: el runtime abre y transiciona solo con
 * {@code autorizar-runtime-u22-1.sql}, el historial lo escribe el trigger y nadie puede modificarlo ni borrarlo, la base
 * rechaza transiciones fuera de la tabla, saltos de versión y actores que no son ADMIN activos de la escuela.
 */
@Tag("db")
class V31EmpadronamientoDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void runtimeTransicionaSoloPorLaViaAutorizadaYElHistorialEsInmutable() throws Exception {
		String bd = PostgresDescartable.crearBase("u22");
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
		flyway.target("30").load().migrate();
		conceder(url, "c1");
		assertThat(flyway.target("31").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v31");
		var admin = datos.admin(escuela, "u22@admin.invalid", true);
		var inactivo = datos.admin(escuela, "u22-inactivo@admin.invalid", false);
		var familia = datos.familia(escuela, "Sintética", true);
		var cuenta = datos.usuarioFamilia(escuela, familia, "u22@familia.invalid");
		var dep = datos.deportista(escuela, "20591201", "Persona", "Sintética");
		var temporada = datos.temporada(escuela, 2027, true);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		assertThatThrownBy(() -> abrir(runtime, escuela, dep, temporada, admin)).satisfies(e -> denegado((Throwable) e));
		conceder(url, "u22-1");

		// Solo un ADMIN activo de la escuela puede ser el actor.
		for (UUID actor : List.of(cuenta, inactivo)) {
			assertThatThrownBy(() -> abrir(runtime, escuela, dep, temporada, actor)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		}
		var id = abrir(runtime, escuela, dep, temporada, admin);
		assertThat(fila(runtime, id)).isEqualTo("PENDIENTE:0");

		// Transiciones fuera de la tabla y saltos de versión se rechazan aunque el runtime pueda escribir.
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 1, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		assertThatThrownBy(() -> cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 2, admin, null))
				.hasMessageContaining("U22_VERSION_INVALIDA");
		cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 1, admin, null);
		cambiar(runtime, id, "PRESENTADO", 2, admin, null);
		assertThatThrownBy(() -> cambiar(runtime, id, "OBSERVADO", 3, admin, null))
				.hasMessageContaining("ck_empadronamiento_observado_con_motivo");
		assertThatThrownBy(() -> cambiar(runtime, id, "OBSERVADO", 3, admin, "   "))
				.hasMessageContaining("ck_empadronamiento_observado_con_motivo");
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 3, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		var adminAjeno = datos.admin(datos.escuela("u22-v31-ajena"), "u22-ajeno@admin.invalid", true);
		assertThatThrownBy(() -> cambiar(runtime, id, "EMPADRONADO", 3, adminAjeno, null))
				.hasMessageContaining("U22_ACTOR_NO_ADMIN");
		cambiar(runtime, id, "EMPADRONADO", 3, admin, "Confirmado");
		for (String destino : List.of("PENDIENTE", "OBSERVADO", "PRESENTADO", "LISTO_PARA_PRESENTAR")) {
			assertThatThrownBy(() -> cambiar(runtime, id, destino, 4, admin, "x")).hasMessageContaining("U22_TRANSICION_INVALIDA");
		}
		assertThat(fila(runtime, id)).isEqualTo("EMPADRONADO:3");
		assertThat(runtime.sql("""
				SELECT fecha_presentacion IS NOT NULL AND fecha_confirmacion IS NOT NULL
				FROM gestion_patin.empadronamiento WHERE id = :id
				""").param("id", id).query(Boolean.class).single()).isTrue();
		assertThat(runtime.sql("""
				SELECT coalesce(estado_anterior, '-') || '>' || estado_nuevo || ':' || coalesce(observacion, '')
				FROM gestion_patin.empadronamiento_historial WHERE empadronamiento_id = :id ORDER BY secuencia
				""").param("id", id).query(String.class).list()).containsExactly("->PENDIENTE:",
						"PENDIENTE>LISTO_PARA_PRESENTAR:", "LISTO_PARA_PRESENTAR>PRESENTADO:", "PRESENTADO>EMPADRONADO:Confirmado");

		// Los caminos de vuelta (LISTO -> PENDIENTE y OBSERVADO -> PENDIENTE) también los acepta la base.
		var otro = datos.deportista(escuela, "20591202", "Otra", "Sintética");
		var id2 = abrir(runtime, escuela, otro, temporada, admin);
		cambiar(runtime, id2, "LISTO_PARA_PRESENTAR", 1, admin, null);
		cambiar(runtime, id2, "PENDIENTE", 2, admin, null);
		cambiar(runtime, id2, "LISTO_PARA_PRESENTAR", 3, admin, null);
		cambiar(runtime, id2, "PRESENTADO", 4, admin, null);
		cambiar(runtime, id2, "OBSERVADO", 5, admin, "Falta firma");
		cambiar(runtime, id2, "PENDIENTE", 6, admin, null);
		assertThat(fila(runtime, id2)).isEqualTo("PENDIENTE:6");
		// El alta nace PENDIENTE y la identidad del trámite no cambia, tampoco para el propietario.
		assertThatThrownBy(() -> owner.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, estado, actualizado_por)
				VALUES (:e, :d, :t, 'EMPADRONADO', :a)
				""").param("e", escuela).param("d", datos.deportista(escuela, "20591203", "Otra", "Sintética"))
				.param("t", temporada).param("a", admin).update()).hasMessageContaining("U22_ALTA_INVALIDA");
		var otraTemporada = datos.temporada(escuela, 2028, false);
		assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.empadronamiento SET temporada_id = :t, version = version + 1 WHERE id = :id")
				.param("t", otraTemporada).param("id", id2).update()).hasMessageContaining("U22_IDENTIDAD_INMUTABLE");

		// El runtime no escribe el historial ni borra nada; columnas fuera de la concesión tampoco.
		for (String sql : List.of(
				"INSERT INTO gestion_patin.empadronamiento_historial (escuela_id, empadronamiento_id, estado_nuevo, actor_id) "
						+ "SELECT escuela_id, empadronamiento_id, 'EMPADRONADO', actor_id FROM gestion_patin.empadronamiento_historial",
				"UPDATE gestion_patin.empadronamiento_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.empadronamiento_historial",
				"DELETE FROM gestion_patin.empadronamiento",
				"TRUNCATE gestion_patin.empadronamiento_historial",
				"UPDATE gestion_patin.empadronamiento SET fecha_confirmacion = now()",
				"UPDATE gestion_patin.empadronamiento SET deportista_id = deportista_id")) {
			assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(e -> denegado((Throwable) e));
		}
		// Ni siquiera el propietario puede reescribir o borrar el historial o el trámite.
		for (String sql : List.of("UPDATE gestion_patin.empadronamiento_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.empadronamiento_historial", "DELETE FROM gestion_patin.empadronamiento",
				"TRUNCATE gestion_patin.empadronamiento_historial CASCADE", "TRUNCATE gestion_patin.empadronamiento CASCADE")) {
			assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("U22_HISTORIAL_INMUTABLE");
		}
		assertThat(owner.sql("SELECT count(*) FROM gestion_patin.empadronamiento_historial").query(Long.class).single())
				.isEqualTo(11);
	}

	private static UUID abrir(JdbcClient runtime, UUID escuela, UUID dep, UUID temporada, UUID actor) {
		return runtime.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("t", temporada).param("a", actor).query(UUID.class).single();
	}

	private static void cambiar(JdbcClient runtime, UUID id, String estado, long version, UUID actor, String observacion) {
		runtime.sql("""
				UPDATE gestion_patin.empadronamiento SET estado = :s, version = :v, actualizado_por = :a, observaciones = :o
				WHERE id = :id
				""").param("s", estado).param("v", version).param("a", actor).param("o", observacion).param("id", id).update();
	}

	private static String fila(JdbcClient runtime, UUID id) {
		return runtime.sql("SELECT estado || ':' || version FROM gestion_patin.empadronamiento WHERE id = :id")
				.param("id", id).query(String.class).single();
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
