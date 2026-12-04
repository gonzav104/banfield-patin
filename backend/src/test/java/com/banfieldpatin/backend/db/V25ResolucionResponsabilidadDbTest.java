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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("db")
class V25ResolucionResponsabilidadDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String DETALLE = "gestion_patin.c4_consultar_solicitud_admin(uuid,uuid,uuid)";
	private static final String RESOLVER = "gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text)";
	private static final String TABLA = "gestion_patin.solicitud_responsabilidad_resultado";

	@Test
	void aplicaV25SobreV24PobladaSinPermisosIntermediosYNiegaAlRuntime() throws Exception {
		String bd = PostgresDescartable.crearBase("c4t2");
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
			RolResolucionPrueba.crear(c);
		}
		var flyway = Flyway.configure().dataSource(url, MIGRADOR, CLAVE).initSql("SET ROLE " + OWNER)
				.schemas("gestion_patin").defaultSchema("gestion_patin").cleanDisabled(true);
		flyway.target("24").load().migrate();
		try (var c = fuente(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : new String[] {"c1", "c2a", "c2b", "c3a", "c3a1", "c3b", "c4"}) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
		var datos = JdbcClient.create(superusuario);
		var f = new DatosDb(datos);
		var escuela = f.escuela("migracion-t2");
		var familia = f.familia(escuela, "Sintética", true);
		var tutor = f.tutor(escuela, familia, "Persona", "Sintética");
		var cuenta = f.usuarioFamilia(escuela, familia, "t2@familia.invalid");
		var admin = f.admin(escuela, "t2@admin.invalid", true);
		var dep = f.deportista(escuela, "20597875", "Persona", "Sintética");
		f.vinculo(escuela, familia, dep, "ACTIVO", true, admin);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		var dedicado = JdbcClient.create(fuente(url, RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE));
		var solicitud = runtime.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor)
				.param("d", dep).param("k", UUID.randomUUID()).query(UUID.class).single();

		assertThat(flyway.target("25").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();
		for (String funcion : new String[] {DETALLE, RESOLVER}) {
			assertThat(datos.sql("""
					SELECT p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
					    AND p.proowner='banfield_schema_owner'::regrole
					    AND NOT EXISTS (SELECT 1 FROM aclexplode(p.proacl) a WHERE a.grantee=0)
					FROM pg_proc p WHERE p.oid=to_regprocedure(:f)
					""").param("f", funcion).query(Boolean.class).single()).isTrue();
		}
		sinPermiso(() -> detalle(dedicado, escuela, admin, solicitud));
		sinPermiso(() -> resolver(dedicado, escuela, admin, solicitud));
		try (var c = fuente(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c4-t2.sql")));
		}
		sinPermiso(() -> detalle(runtime, escuela, admin, solicitud));
		sinPermiso(() -> resolver(runtime, escuela, admin, solicitud));
		sinPermiso(() -> resolver(dedicado, escuela, cuenta, solicitud));

		assertThat(datos.sql("""
				SELECT count(*) FROM pg_proc p CROSS JOIN LATERAL aclexplode(p.proacl) a
				WHERE p.oid IN (to_regprocedure(:lectura),to_regprocedure(:resolucion))
				  AND a.grantee='banfield_resolucion_admin'::regrole AND a.privilege_type='EXECUTE' AND NOT a.is_grantable
				""").param("lectura", DETALLE).param("resolucion", RESOLVER).query(Long.class).single()).isEqualTo(2);
		for (var conexion : new JdbcClient[] {runtime, dedicado}) {
			sinPermiso(() -> conexion.sql("SELECT count(*) FROM " + TABLA).query(Long.class).single());
			sinPermiso(() -> conexion.sql("DELETE FROM " + TABLA).update());
		}
		assertThat(detalle(dedicado, escuela, admin, solicitud)).isEqualTo(tutor);

		// Inyectar un fallo del evento de resolución, después de la inserción de vigencia y su propio evento V16.
		datos.sql("""
				ALTER TABLE gestion_patin.auditoria ADD CONSTRAINT prueba_fallo_t2
				CHECK (accion <> 'SOLICITUD_RESPONSABILIDAD_APROBADA') NOT VALID
				""").update();
		assertThatThrownBy(() -> resolver(dedicado, escuela, admin, solicitud)).isInstanceOf(DataAccessException.class);
		assertThat(datos.sql("SELECT count(*) FROM " + TABLA).query(Long.class).single()).isZero();
		assertThat(datos.sql("SELECT count(*) FROM gestion_patin.tutor_deportista").query(Long.class).single()).isZero();
		assertThat(datos.sql("SELECT estado || ':' || version FROM gestion_patin.solicitud_familiar WHERE id=:s")
				.param("s", solicitud).query(String.class).single()).isEqualTo("PENDIENTE:0");
		assertThat(datos.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE accion LIKE 'VIGENCIA_TUTOR_%' OR recurso_id=:s")
				.param("s", solicitud).query(Long.class).single()).isZero();
		datos.sql("ALTER TABLE gestion_patin.auditoria DROP CONSTRAINT prueba_fallo_t2").update();
		assertThat(resolver(dedicado, escuela, admin, solicitud)).isEqualTo("OK");
		assertThat(datos.sql("SELECT count(*) FROM " + TABLA).query(Long.class).single()).isEqualTo(1);
		assertThat(datos.sql("SELECT detalle->>'vigenciaId' FROM gestion_patin.auditoria WHERE recurso_id=:s")
				.param("s", solicitud).query(String.class).single()).isNotBlank();
	}

	private static UUID detalle(JdbcClient c, UUID escuela, UUID admin, UUID solicitud) {
		return c.sql("SELECT tutor_id FROM gestion_patin.c4_consultar_solicitud_admin(:e,:u,:s)")
				.param("e", escuela).param("u", admin).param("s", solicitud).query(UUID.class).single();
	}

	private static String resolver(JdbcClient c, UUID escuela, UUID admin, UUID solicitud) {
		return c.sql("SELECT codigo FROM gestion_patin.c4_resolver_solicitud_admin(:e,:u,:s,0,'CONFIRMAR',NULL,NULL)")
				.param("e", escuela).param("u", admin).param("s", solicitud).query(String.class).single();
	}

	private static void sinPermiso(org.assertj.core.api.ThrowableAssert.ThrowingCallable llamada) {
		assertThatThrownBy(llamada).isInstanceOfSatisfying(DataAccessException.class, e ->
				assertThat(((SQLException) e.getMostSpecificCause()).getSQLState()).isEqualTo("42501"));
	}

	private static DriverManagerDataSource fuente(String url, String usuario, String clave) {
		return new DriverManagerDataSource(url, usuario, clave);
	}
}
