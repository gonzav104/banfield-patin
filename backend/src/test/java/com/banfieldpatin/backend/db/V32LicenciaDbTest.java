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
 * V32 con los roles reales en una base propia: el runtime registra licencias solo con {@code autorizar-runtime-u22-3.sql};
 * la base garantiza una sola licencia vigente por deportista y temporada, solo Federativa y Nacional en altas nuevas, el
 * cambio Federativa -> Nacional sin sustitución prematura y sin quedar a medias, historial inmutable, y que el trámite de
 * empadronamiento solo se abra con licencia competitiva vigente.
 */
@Tag("db")
class V32LicenciaDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void unaSolaLicenciaVigenteYElCambioANacionalSoloSeHaceEfectivoCompleto() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v32");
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
		flyway.target("31").load().migrate();
		conceder(url, "c1", "u22-1");
		assertThat(flyway.target("32").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v32");
		var admin = datos.admin(escuela, "u22-v32@admin.invalid", true);
		var familia = datos.familia(escuela, "Sintética", true);
		var cuenta = datos.usuarioFamilia(escuela, familia, "u22-v32@familia.invalid");
		var dep = datos.deportista(escuela, "20592201", "Persona", "Sintética");
		var temporada = datos.temporada(escuela, 2027, true);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		// Sin el script de U22-3 el runtime no lee licencias: tampoco puede abrir un trámite.
		assertThatThrownBy(() -> registrar(runtime, escuela, dep, temporada, "FEDERATIVA", admin))
				.satisfies(e -> denegado((Throwable) e));
		assertThatThrownBy(() -> abrirTramite(runtime, escuela, dep, temporada, admin)).satisfies(e -> denegado((Throwable) e));
		conceder(url, "u22-3");

		// El trámite competitivo exige licencia vigente.
		assertThatThrownBy(() -> abrirTramite(runtime, escuela, dep, temporada, admin))
				.hasMessageContaining("U22_LICENCIA_REQUERIDA");

		// Altas: solo Federativa o Nacional, en PENDIENTE, por un ADMIN activo; REGIONAL y PROMOCIONAL quedan por compatibilidad.
		assertThatThrownBy(() -> registrar(runtime, escuela, dep, temporada, "FEDERATIVA", cuenta))
				.hasMessageContaining("U22_ACTOR_NO_ADMIN");
		for (String tipo : List.of("REGIONAL", "PROMOCIONAL")) {
			assertThatThrownBy(() -> registrar(runtime, escuela, dep, temporada, tipo, admin)).hasMessageContaining("U22_ALTA_INVALIDA");
		}
		assertThatThrownBy(() -> owner.sql("""
				INSERT INTO gestion_patin.licencia (escuela_id, deportista_id, temporada_id, tipo, situacion, estado, actualizado_por)
				VALUES (:e, :d, :t, 'FEDERATIVA', 'VIGENTE', 'APROBADA', :a)
				""").param("e", escuela).param("d", dep).param("t", temporada).param("a", admin).update())
				.hasMessageContaining("U22_ALTA_INVALIDA");
		// Carrera de altas: quien insertó segundo no ve la fila de quien confirmó primero; el índice único decide y
		// ON CONFLICT DO NOTHING no inserta nada (el servicio responde 409), sin error del trigger.
		var carrera = datos.deportista(escuela, "20592203", "Carrera", "Sintética");
		try (Connection segunda = fuente(url, RUNTIME, CLAVE).getConnection()) {
			segunda.setAutoCommit(false);
			var tx = JdbcClient.create(new SingleConnectionDataSource(segunda, true));
			assertThat(tx.sql("SELECT count(*) FROM gestion_patin.licencia WHERE deportista_id = :d").param("d", carrera)
					.query(Long.class).single()).isZero();
			registrar(runtime, escuela, carrera, temporada, "FEDERATIVA", admin);
			assertThat(tx.sql("""
					INSERT INTO gestion_patin.licencia (escuela_id, deportista_id, temporada_id, tipo, situacion, actualizado_por)
					VALUES (:e, :d, :t, 'NACIONAL', 'VIGENTE', :a)
					ON CONFLICT (deportista_id, temporada_id) WHERE situacion = 'VIGENTE' DO NOTHING RETURNING id
					""").param("e", escuela).param("d", carrera).param("t", temporada).param("a", admin).query(UUID.class)
					.list()).isEmpty();
			segunda.commit();
		}
		// Una licencia de otra temporada no habilita el trámite de esta.
		var otraTemporada = datos.temporada(escuela, 2028, false);
		assertThatThrownBy(() -> abrirTramite(runtime, escuela, carrera, otraTemporada, admin))
				.hasMessageContaining("U22_LICENCIA_REQUERIDA");

		var federativa = registrar(runtime, escuela, dep, temporada, "FEDERATIVA", admin);
		assertThatThrownBy(() -> registrar(runtime, escuela, dep, temporada, "NACIONAL", admin))
				.hasMessageContaining("uq_licencia_vigente");

		// Con licencia vigente se abre el trámite (sin exigir pago ni aprobación de la licencia).
		abrirTramite(runtime, escuela, dep, temporada, admin);

		// Estados: PENDIENTE -> SOLICITADA -> APROBADA; OBSERVADA con motivo; VENCIDA no se alcanza.
		assertThatThrownBy(() -> estado(runtime, federativa, "APROBADA", 1, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		assertThatThrownBy(() -> estado(runtime, federativa, "SOLICITADA", 2, admin, null)).hasMessageContaining("U22_VERSION_INVALIDA");
		estado(runtime, federativa, "SOLICITADA", 1, admin, null);
		assertThatThrownBy(() -> estado(runtime, federativa, "OBSERVADA", 2, admin, " "))
				.hasMessageContaining("ck_licencia_observada_con_motivo");
		estado(runtime, federativa, "OBSERVADA", 2, admin, "Falta firma");
		estado(runtime, federativa, "SOLICITADA", 3, admin, null);
		assertThatThrownBy(() -> estado(runtime, federativa, "VENCIDA", 4, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		estado(runtime, federativa, "APROBADA", 4, admin, null);
		assertThat(owner.sql("SELECT fecha_solicitud IS NOT NULL AND fecha_aprobacion IS NOT NULL FROM gestion_patin.licencia WHERE id = :id")
				.param("id", federativa).query(Boolean.class).single()).isTrue();

		// Cambio: solo a Nacional y desde una Federativa vigente; uno en curso por vez.
		assertThatThrownBy(() -> pedirCambio(runtime, escuela, dep, temporada, "FEDERATIVA", federativa, admin))
				.hasMessageContaining("U22_CAMBIO_NO_PERMITIDO");
		var nacional = pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", federativa, admin);
		assertThatThrownBy(() -> pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", federativa, admin))
				.hasMessageContaining("uq_licencia");

		// Sin la nueva aprobada no se sustituye la vigente, en ningún orden.
		assertThatThrownBy(() -> situacion(runtime, federativa, "REEMPLAZADA", 5, admin)).hasMessageContaining("U22_REEMPLAZO_PREMATURO");
		assertThatThrownBy(() -> situacion(runtime, nacional, "VIGENTE", 1, admin)).hasMessageContaining("U22_REEMPLAZO_PREMATURO");
		estado(runtime, nacional, "SOLICITADA", 1, admin, null);
		estado(runtime, nacional, "APROBADA", 2, admin, null);
		// La nueva no pasa a vigente mientras la anterior lo siga siendo (índice y trigger).
		assertThatThrownBy(() -> situacion(runtime, nacional, "VIGENTE", 3, admin)).hasMessageContaining("U22_REEMPLAZO_PREMATURO");
		// El cambio no puede quedar a medias: reemplazar sin activar la nueva falla al confirmar.
		try (Connection c = fuente(url, RUNTIME, CLAVE).getConnection()) {
			c.setAutoCommit(false);
			var tx = JdbcClient.create(new SingleConnectionDataSource(c, true));
			situacion(tx, federativa, "REEMPLAZADA", 5, admin);
			assertThatThrownBy(c::commit).hasMessageContaining("U22_SIN_LICENCIA_VIGENTE");
		}
		assertThat(vigentes(owner, dep, temporada)).containsExactly(federativa + ":FEDERATIVA");

		// Completo y en orden, en una sola transacción: la anterior queda REEMPLAZADA y conservada.
		try (Connection c = fuente(url, RUNTIME, CLAVE).getConnection()) {
			c.setAutoCommit(false);
			var tx = JdbcClient.create(new SingleConnectionDataSource(c, true));
			situacion(tx, federativa, "REEMPLAZADA", 5, admin);
			situacion(tx, nacional, "VIGENTE", 3, admin);
			c.commit();
		}
		assertThat(vigentes(owner, dep, temporada)).containsExactly(nacional + ":NACIONAL");
		assertThat(owner.sql("SELECT count(*) FROM gestion_patin.licencia WHERE deportista_id = :d").param("d", dep)
				.query(Long.class).single()).isEqualTo(2);
		// La reemplazada queda congelada y la Nacional no admite otro cambio.
		assertThatThrownBy(() -> estado(runtime, federativa, "SOLICITADA", 6, admin, null)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		assertThatThrownBy(() -> situacion(runtime, federativa, "VIGENTE", 6, admin)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		assertThatThrownBy(() -> pedirCambio(runtime, escuela, dep, temporada, "NACIONAL", nacional, admin))
				.hasMessageContaining("U22_CAMBIO_NO_PERMITIDO");
		// Identidad inmutable, también para el propietario.
		assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.licencia SET tipo = 'FEDERATIVA', version = version + 1 WHERE id = :id")
				.param("id", nacional).update()).hasMessageContaining("U22_IDENTIDAD_INMUTABLE");

		assertThat(owner.sql("""
				SELECT coalesce(estado_anterior, '-') || '/' || coalesce(situacion_anterior, '-') || '>' || estado_nuevo || '/'
				       || situacion_nueva
				FROM gestion_patin.licencia_historial WHERE licencia_id = :id ORDER BY secuencia
				""").param("id", federativa).query(String.class).list()).containsExactly("-/->PENDIENTE/VIGENTE",
						"PENDIENTE/VIGENTE>SOLICITADA/VIGENTE", "SOLICITADA/VIGENTE>OBSERVADA/VIGENTE",
						"OBSERVADA/VIGENTE>SOLICITADA/VIGENTE", "SOLICITADA/VIGENTE>APROBADA/VIGENTE",
						"APROBADA/VIGENTE>APROBADA/REEMPLAZADA");

		// Un ADMIN de otra escuela no puede ser el actor.
		var otraEscuela = datos.escuela("u22-v32-ajena");
		var otroAdmin = datos.admin(otraEscuela, "u22-v32-ajeno@admin.invalid", true);
		assertThatThrownBy(() -> registrar(runtime, escuela, datos.deportista(escuela, "20592202", "Otra", "Sintética"), temporada,
				"FEDERATIVA", otroAdmin)).hasMessageContaining("U22_ACTOR_NO_ADMIN");

		// El runtime no escribe el historial ni borra; columnas fuera de la concesión tampoco.
		for (String sql : List.of(
				"INSERT INTO gestion_patin.licencia_historial (escuela_id, licencia_id, estado_nuevo, situacion_nueva, actor_id) "
						+ "SELECT escuela_id, licencia_id, 'APROBADA', 'VIGENTE', actor_id FROM gestion_patin.licencia_historial",
				"UPDATE gestion_patin.licencia_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.licencia_historial", "DELETE FROM gestion_patin.licencia",
				"TRUNCATE gestion_patin.licencia", "UPDATE gestion_patin.licencia SET numero = 'x'",
				"UPDATE gestion_patin.licencia SET fecha_aprobacion = current_date",
				"UPDATE gestion_patin.licencia SET tipo = tipo")) {
			assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(e -> denegado((Throwable) e));
		}
		for (String sql : List.of("UPDATE gestion_patin.licencia_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.licencia_historial", "DELETE FROM gestion_patin.licencia",
				"TRUNCATE gestion_patin.licencia_historial CASCADE", "TRUNCATE gestion_patin.licencia CASCADE")) {
			assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("U22_HISTORIAL_INMUTABLE");
		}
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
