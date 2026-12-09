package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * U21-BIS C5 activation rehearsal: from the pre-C5 database (V25) each migration V26..V29 is applied followed by its grant
 * script, as the schema owner and in the documented order, and the result is checked with the real runtime and resolution
 * logins. The migration target stops at V29, so later migrations do not affect this test.
 */
@Tag("db")
class ActivacionC5DbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String ESQUEMA = "gestion_patin.";

	private static final String CREAR = "c5_crear_solicitud(uuid,uuid,uuid,uuid,text,jsonb,uuid,text,integer,integer,integer)";
	private static final String CAMBIAR = "c5_transicionar_solicitud(uuid,uuid,uuid,uuid,bigint,text,jsonb)";
	private static final String CREAR_ADULTO = "c5_crear_solicitud_adulto(uuid,uuid,uuid,uuid,jsonb,uuid,text,integer,integer,integer)";
	private static final String CAMBIAR_ADULTO = "c5_transicionar_solicitud_adulto(uuid,uuid,uuid,uuid,bigint,text,jsonb)";
	private static final String RESOLVER = "c5_resolver_solicitud_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)";
	private static final String RESOLVER_ADULTO = "c5_resolver_solicitud_adulto_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)";

	private String url;
	private JdbcClient datos;
	private JdbcClient runtime;
	private JdbcClient resolucion;

	@Test
	void migrarYAutorizarPasoAPasoDejaSoloLosPermisosNecesarios() throws Exception {
		String bd = PostgresDescartable.crearBase("c5act");
		try {
			probar(bd);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = fuente(PostgresDescartable.url(), PostgresDescartable.usuario(), PostgresDescartable.clave())
					.getConnection(); var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private void probar(String bd) throws Exception {
		url = PostgresDescartable.urlDeBase(bd);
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
		flyway.target("25").load().migrate();
		conceder("c1", "c2a", "c2b", "c3a", "c3a1", "c3b", "c4", "c4-t2");
		datos = JdbcClient.create(superusuario);
		runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		resolucion = JdbcClient.create(fuente(url, RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE));
		var runtimeAntes = permisos(RUNTIME);
		var resolucionAntes = permisos(RolResolucionPrueba.ROL);

		// Each step: nothing new is usable after the migration alone; its script opens what it documents.
		migrar(flyway, "26");
		noPuedeEjecutar(RUNTIME, CREAR, CAMBIAR);
		conceder("c5");
		puedeEjecutar(RUNTIME, CREAR, CAMBIAR);
		migrar(flyway, "27");
		noPuedeEjecutar(RolResolucionPrueba.ROL, RESOLVER);
		conceder("c5-resolucion");
		puedeEjecutar(RolResolucionPrueba.ROL, RESOLVER);
		migrar(flyway, "28");
		noPuedeEjecutar(RUNTIME, CREAR_ADULTO, CAMBIAR_ADULTO);
		denegado(runtime, "SELECT count(*) FROM gestion_patin.solicitud_correccion_adulto");
		conceder("c5-adultos");
		puedeEjecutar(RUNTIME, CREAR_ADULTO, CAMBIAR_ADULTO);
		migrar(flyway, "29");
		noPuedeEjecutar(RolResolucionPrueba.ROL, RESOLVER_ADULTO);
		conceder("c5-adultos-resolucion");
		puedeEjecutar(RolResolucionPrueba.ROL, RESOLVER_ADULTO);
		flyway.load().validate();

		assertThat(nuevos(runtimeAntes, permisos(RUNTIME))).containsExactlyInAnyOrder(
				"funcion " + CREAR + " EXECUTE", "funcion " + CAMBIAR + " EXECUTE",
				"funcion " + CREAR_ADULTO + " EXECUTE", "funcion " + CAMBIAR_ADULTO + " EXECUTE",
				"relacion solicitud_correccion SELECT", "relacion solicitud_correccion_adulto SELECT");
		assertThat(nuevos(resolucionAntes, permisos(RolResolucionPrueba.ROL))).containsExactlyInAnyOrder(
				"funcion " + RESOLVER + " EXECUTE", "funcion " + RESOLVER_ADULTO + " EXECUTE");

		usarConLosRolesReales();
		comprobarDenegaciones();

		// Repeating the C5 scripts neither fails nor changes the effective grants.
		var runtimeFinal = permisos(RUNTIME);
		var resolucionFinal = permisos(RolResolucionPrueba.ROL);
		conceder("c5", "c5-resolucion", "c5-adultos", "c5-adultos-resolucion");
		assertThat(permisos(RUNTIME)).isEqualTo(runtimeFinal);
		assertThat(permisos(RolResolucionPrueba.ROL)).isEqualTo(resolucionFinal);
	}

	private void usarConLosRolesReales() {
		var f = new DatosDb(datos);
		var escuela = f.escuela("c5-activacion");
		var familia = f.familia(escuela, "Sintética", true);
		var cuenta = f.usuarioFamilia(escuela, familia, "c5act@familia.invalid");
		var admin = f.admin(escuela, "c5act@admin.invalid", true);
		var deportista = f.deportista(escuela, "30300001", "Persona", "Sintética");
		f.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		var adulto = f.tutor(escuela, familia, "Adulta", "Sintética");

		var identidad = pedirDeDeportista(escuela, familia, cuenta, deportista, "CORRECCION_IDENTIDAD",
				"{\"nombre\":\"Corregida\"}");
		var contacto = pedirDeDeportista(escuela, familia, cuenta, deportista, "CORRECCION_CONTACTO",
				"{\"partido\":\"Lomas\"}");
		var deAdulto = runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,'{"nombre":"Corregida"}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", adulto)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
		assertThat(runtime.sql("""
				SELECT gestion_patin.c5_transicionar_solicitud(:e,:f,:u,:id,0,CAST(NULL AS text),CAST(NULL AS jsonb))
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("id", contacto).query(String.class)
				.single()).isEqualTo("OK");
		assertThat(runtime.sql("""
				SELECT gestion_patin.c5_transicionar_solicitud_adulto(:e,:f,:u,:id,0,'CORRECCION_IDENTIDAD_ADULTO',
				    '{"apellido":"Nueva"}'::jsonb)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("id", deAdulto).query(String.class)
				.single()).isEqualTo("OK");
		assertThat(runtime.sql("SELECT count(*) FROM gestion_patin.solicitud_correccion").query(Long.class).single())
				.isEqualTo(2);
		assertThat(runtime.sql("SELECT apellido FROM gestion_patin.solicitud_correccion_adulto").query(String.class).single())
				.isEqualTo("Nueva");

		assertThat(resolucion.sql("""
				SELECT codigo FROM gestion_patin.c5_resolver_solicitud_admin(:e,:u,:id,0,0,'APROBAR',NULL,NULL)
				""").param("e", escuela).param("u", admin).param("id", identidad).query(String.class).single())
				.isEqualTo("OK");
		assertThat(resolucion.sql("""
				SELECT codigo FROM gestion_patin.c5_resolver_solicitud_adulto_admin(:e,:u,:id,1,0,'APROBAR',NULL,NULL)
				""").param("e", escuela).param("u", admin).param("id", deAdulto).query(String.class).single())
				.isEqualTo("OK");
		assertThat(datos.sql("""
				SELECT (SELECT nombre FROM gestion_patin.deportista WHERE id=:d) || '|'
				    || (SELECT apellido FROM gestion_patin.tutor WHERE id=:t)
				""").param("d", deportista).param("t", adulto).query(String.class).single()).isEqualTo("Corregida|Nueva");
	}

	private UUID pedirDeDeportista(UUID escuela, UUID familia, UUID cuenta, UUID deportista, String tipo, String propuesta) {
		return runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,:tipo,CAST(:p AS jsonb),:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("d", deportista).param("tipo", tipo)
				.param("p", propuesta).param("k", UUID.randomUUID()).query(UUID.class).single();
	}

	private void comprobarDenegaciones() {
		for (String tabla : List.of("solicitud_correccion", "solicitud_correccion_clave", "solicitud_correccion_adulto",
				"solicitud_correccion_adulto_clave")) {
			for (var cliente : List.of(runtime, resolucion)) {
				denegado(cliente, "UPDATE " + ESQUEMA + tabla + " SET escuela_id=escuela_id");
				denegado(cliente, "DELETE FROM " + ESQUEMA + tabla);
				denegado(cliente, "TRUNCATE " + ESQUEMA + tabla + " CASCADE");
				denegado(cliente, "INSERT INTO " + ESQUEMA + tabla + " DEFAULT VALUES");
			}
			denegado(resolucion, "SELECT count(*) FROM " + ESQUEMA + tabla);
		}
		denegado(runtime, "SELECT count(*) FROM gestion_patin.solicitud_correccion_clave");
		denegado(runtime, "SELECT count(*) FROM gestion_patin.solicitud_correccion_adulto_clave");
		denegado(runtime, "UPDATE gestion_patin.solicitud_familiar SET estado='APROBADA'");
		for (String sql : List.of("SELECT count(*) FROM gestion_patin.tutor", "SELECT count(*) FROM gestion_patin.documento",
				"UPDATE gestion_patin.deportista SET nombre=nombre",
				"UPDATE gestion_patin.solicitud_familiar SET estado=estado")) {
			denegado(resolucion, sql);
		}
		String argumentos = "(gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),0,0,'APROBAR',NULL,NULL)";
		denegado(runtime, "SELECT * FROM gestion_patin.c5_resolver_solicitud_admin" + argumentos);
		denegado(runtime, "SELECT * FROM gestion_patin.c5_resolver_solicitud_adulto_admin" + argumentos);
		noPuedeEjecutar(RolResolucionPrueba.ROL, CREAR, CAMBIAR, CREAR_ADULTO, CAMBIAR_ADULTO);
		// The internal helpers belong to the owner only.
		for (String interna : List.of("c5_vinculo_activo(uuid,uuid,uuid)",
				"c5_huella_de_clave(uuid,uuid,uuid,uuid,timestamptz)", "c5_claves_protegidas(uuid,uuid,timestamptz)",
				"c5_correcciones_abiertas(uuid,uuid)")) {
			noPuedeEjecutar(RUNTIME, interna);
			noPuedeEjecutar(RolResolucionPrueba.ROL, interna);
		}
	}

	/** Grants on functions, relations and columns of the application schemas that reach the role, directly or by PUBLIC. */
	private Set<String> permisos(String rol) {
		return new TreeSet<>(datos.sql("""
				WITH otorgados AS (
				    SELECT 'funcion ' || p.proname || '(' || (SELECT coalesce(string_agg(t::regtype::text, ',' ORDER BY n), '')
				               FROM unnest(CAST(p.proargtypes AS oid[])) WITH ORDINALITY AS a(t, n)) || ')' AS objeto,
				           coalesce(p.proacl, acldefault('f', p.proowner)) AS acl
				    FROM pg_proc p WHERE p.pronamespace::regnamespace::text LIKE 'gestion_patin%'
				    UNION ALL
				    SELECT 'relacion ' || c.relname, c.relacl FROM pg_class c
				    WHERE c.relnamespace::regnamespace::text LIKE 'gestion_patin%'
				    UNION ALL
				    SELECT 'columna ' || c.relname || '.' || a.attname, a.attacl FROM pg_attribute a
				    JOIN pg_class c ON c.oid = a.attrelid
				    WHERE c.relnamespace::regnamespace::text LIKE 'gestion_patin%'
				)
				SELECT o.objeto || ' ' || x.privilege_type FROM otorgados o CROSS JOIN LATERAL aclexplode(o.acl) x
				WHERE x.grantee IN (0, CAST(CAST(:rol AS regrole) AS oid))
				""").param("rol", rol).query(String.class).list());
	}

	private static Set<String> nuevos(Set<String> antes, Set<String> despues) {
		assertThat(despues).containsAll(antes);
		var nuevos = new TreeSet<>(despues);
		nuevos.removeAll(antes);
		return nuevos;
	}

	private void puedeEjecutar(String rol, String... funciones) {
		for (String funcion : funciones) {
			assertThat(privilegio(rol, funcion)).as(rol + " " + funcion).isTrue();
		}
	}

	private void noPuedeEjecutar(String rol, String... funciones) {
		for (String funcion : funciones) {
			assertThat(privilegio(rol, funcion)).as(rol + " " + funcion).isFalse();
		}
	}

	private boolean privilegio(String rol, String funcion) {
		return datos.sql("SELECT has_function_privilege(:rol, to_regprocedure(:f), 'EXECUTE')").param("rol", rol)
				.param("f", ESQUEMA + funcion).query(Boolean.class).single();
	}

	private static void denegado(JdbcClient cliente, String sql) {
		assertThatThrownBy(() -> {
			if (sql.startsWith("SELECT")) {
				cliente.sql(sql).query().listOfRows();
			} else {
				cliente.sql(sql).update();
			}
		}).as(sql).isInstanceOfSatisfying(DataAccessException.class, e ->
				assertThat(((SQLException) e.getMostSpecificCause()).getSQLState()).as(sql).isEqualTo("42501"));
	}

	private static void migrar(FluentConfiguration flyway, String version) {
		assertThat(flyway.target(version).load().migrate().migrationsExecuted).as("V" + version).isEqualTo(1);
	}

	private void conceder(String... cortes) throws Exception {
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
