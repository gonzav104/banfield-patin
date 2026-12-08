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

@Tag("db")
class V28SolicitudesCorreccionAdultoDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String CREAR = "gestion_patin.c5_crear_solicitud_adulto(uuid,uuid,uuid,uuid,jsonb,uuid,text,integer,integer,integer)";
	private static final String CAMBIAR = "gestion_patin.c5_transicionar_solicitud_adulto(uuid,uuid,uuid,uuid,bigint,text,jsonb)";

	@Test
	void migraDesdeV27PobladaConservaFilasYSoloConcedeLasViasAutorizadas() throws Exception {
		String bd = PostgresDescartable.crearBase("c54");
		try {
			probarMigracion(bd);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = fuente(PostgresDescartable.url(), PostgresDescartable.usuario(), PostgresDescartable.clave()).getConnection();
					var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private void probarMigracion(String bd) throws Exception {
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
		flyway.target("27").load().migrate();
		conceder(url, "c1", "c2a", "c2b", "c3a", "c3a1", "c4", "c5");
		var admin = JdbcClient.create(superusuario);
		var datos = new DatosDb(admin);
		var escuela = datos.escuela("c54-migracion");
		var familia = datos.familia(escuela, "Sintética", true);
		var cuenta = datos.usuarioFamilia(escuela, familia, "c54@familia.invalid");
		var tutor = datos.tutor(escuela, familia, "Persona", "Sintética");
		var dep = datos.deportista(escuela, "20598999", "Persona", "Sintética");
		var club = datos.admin(escuela, "c54@admin.invalid", true);
		datos.vinculo(escuela, familia, dep, "ACTIVO", true, club);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,'CORRECCION_CONTACTO','{}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("d", dep)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
		var antes = filas(admin);

		assertThat(flyway.target("28").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();
		assertThat(filas(admin)).isEqualTo(antes);
		for (String funcion : List.of(CREAR, CAMBIAR)) {
			assertThat(privilegio(admin, funcion)).as(funcion).isFalse();
		}
		assertThatThrownBy(() -> crear(runtime, escuela, familia, cuenta, tutor)).satisfies(e -> denegado((Throwable) e));
		conceder(url, "c5-adultos");
		var id = crear(runtime, escuela, familia, cuenta, tutor);

		for (String sql : List.of(
				"INSERT INTO gestion_patin.solicitud_correccion_adulto (solicitud_id,escuela_id,familia_id,tutor_id,nombre) "
						+ "SELECT gen_random_uuid(),escuela_id,familia_id,tutor_id,nombre FROM gestion_patin.solicitud_correccion_adulto",
				"UPDATE gestion_patin.solicitud_correccion_adulto SET nombre='X'",
				"DELETE FROM gestion_patin.solicitud_correccion_adulto",
				"TRUNCATE gestion_patin.solicitud_correccion_adulto CASCADE",
				"SELECT * FROM gestion_patin.solicitud_correccion_adulto_clave",
				"DELETE FROM gestion_patin.solicitud_correccion_adulto_clave")) {
			assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(e -> denegado((Throwable) e));
		}
		assertThat(runtime.sql("SELECT tipo FROM gestion_patin.solicitud_correccion_adulto WHERE solicitud_id=:id")
				.param("id", id).query(String.class).single()).isEqualTo("CORRECCION_IDENTIDAD_ADULTO");
		// The athlete's functions never reach an adult request.
		assertThat(runtime.sql("""
				SELECT gestion_patin.c5_transicionar_solicitud(:e,:f,:u,:id,0,CAST(NULL AS text),CAST(NULL AS jsonb))
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("id", id).query(String.class).single())
				.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		// The physical limits do not depend on the application configuration.
		assertThatThrownBy(() -> runtime.sql("""
				SELECT * FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,'{}'::jsonb,:k,repeat('a',64),101,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor).param("k", UUID.randomUUID())
				.query().listOfRows()).hasMessageContaining("C5");
		// An approved adult correction has no resulting athlete; any other approved request still needs one.
		try (var c = superusuario.getConnection(); var s = c.createStatement()) {
			s.execute("SET session_replication_role = replica");
			String aprobar = "UPDATE gestion_patin.solicitud_familiar SET estado='APROBADA', resuelta_por='" + club
					+ "', resuelta_en=now() WHERE tipo=";
			assertThat(s.executeUpdate(aprobar + "'CORRECCION_IDENTIDAD_ADULTO'")).isOne();
			assertThatThrownBy(() -> s.executeUpdate(aprobar + "'CORRECCION_CONTACTO'"))
					.hasMessageContaining("ck_solicitud_resolucion");
		}
		assertThat(runtime.sql("""
				SELECT gestion_patin.c5_transicionar_solicitud_adulto(:e,:f,:u,:id,0,CAST(NULL AS text),CAST(NULL AS jsonb))
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("id", id).query(String.class).single())
				.isEqualTo("ESTADO_INCOMPATIBLE");
	}

	private static UUID crear(JdbcClient runtime, UUID e, UUID f, UUID u, UUID t) {
		return runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,'{"nombre":"Otra"}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", e).param("f", f).param("u", u).param("t", t).param("k", UUID.randomUUID()).query(UUID.class).single();
	}

	private static String filas(JdbcClient admin) {
		var texto = new StringBuilder();
		for (String tabla : List.of("solicitud_familiar", "solicitud_correccion", "solicitud_correccion_clave", "tutor",
				"deportista", "familia_deportista")) {
			texto.append(admin.sql("SELECT coalesce(string_agg(row_to_json(t)::text, E'\\n' ORDER BY row_to_json(t)::text), '') FROM gestion_patin."
					+ tabla + " t").query(String.class).single()).append('\n');
		}
		return texto.toString();
	}

	private static boolean privilegio(JdbcClient admin, String funcion) {
		return admin.sql("""
				SELECT EXISTS (SELECT 1 FROM pg_proc p, aclexplode(coalesce(p.proacl, acldefault('f', p.proowner))) a
				WHERE p.oid=to_regprocedure(:nombre) AND a.grantee=0 AND a.privilege_type='EXECUTE')
				""").param("nombre", funcion).query(Boolean.class).single();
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
