package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** U21-BIS C5-4: atomic resolution of adult corrections, its grants and its audit, with the deployment's separated roles. */
@Tag("db")
class V29ResolucionCorreccionAdultoDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String RESOLVER =
			"gestion_patin.c5_resolver_solicitud_adulto_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)";

	private record Resolucion(String codigo, String estado, long version, String campos, int documentos) { }

	private String url;
	private JdbcClient datos;
	private JdbcClient runtime;
	private JdbcClient dedicado;
	private UUID escuela;
	private UUID familia;
	private UUID cuenta;
	private UUID admin;

	@Test
	void resuelveEnUnaSolaTransaccionSoloPorElRolDeResolucionSinCambiarLasDemasResoluciones() throws Exception {
		String bd = PostgresDescartable.crearBase("c54r");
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
		flyway.target("28").load().migrate();
		conceder("c1", "c2a", "c2b", "c3a", "c3a1", "c3b", "c4", "c4-t2", "c5", "c5-resolucion", "c5-adultos");
		datos = JdbcClient.create(superusuario);
		runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		dedicado = JdbcClient.create(fuente(url, RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE));
		var f = new DatosDb(datos);
		escuela = f.escuela("c54-resolucion");
		familia = f.familia(escuela, "Sintética", true);
		cuenta = f.usuarioFamilia(escuela, familia, "c54r@familia.invalid");
		admin = f.admin(escuela, "c54r@admin.invalid", true);
		var adulto = f.tutor(escuela, familia, "Persona", "Sintética");
		var solicitud = pedir(adulto, "{\"nombre\":\"Corregida\",\"dni\":\"25999001\"}");
		var deportista = f.deportista(escuela, "30200001", "Persona", "Sintética");
		f.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		var contacto = runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,'CORRECCION_CONTACTO','{"partido":"Lomas"}'::jsonb,
				    :k,repeat('a',64),100,1000,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("d", deportista)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
		var tablas = new String[] {"tutor", "documento", "solicitud_familiar", "auditoria"};
		var antesMigrar = foto(tablas);

		assertThat(flyway.target("29").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();
		assertThat(foto(tablas)).isEqualTo(antesMigrar);
		assertThat(datos.sql("""
				SELECT p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
				    AND p.proowner='banfield_schema_owner'::regrole
				    AND NOT EXISTS (SELECT 1 FROM aclexplode(p.proacl) a WHERE a.grantee=0)
				FROM pg_proc p WHERE p.oid=to_regprocedure(:f)
				""").param("f", RESOLVER).query(Boolean.class).single()).isTrue();
		sinPermiso(() -> resolver(dedicado, admin, solicitud, 0, 0L, "APROBAR", null, null));
		conceder("c5-adultos-resolucion");
		sinPermiso(() -> resolver(runtime, admin, solicitud, 0, 0L, "APROBAR", null, null));
		sinPermiso(() -> resolver(dedicado, cuenta, solicitud, 0, 0L, "APROBAR", null, null));
		assertThat(datos.sql("""
				SELECT string_agg(a.grantee::regrole::text, ',' ORDER BY a.grantee::regrole::text) FROM pg_proc p
				CROSS JOIN LATERAL aclexplode(p.proacl) a
				WHERE p.oid=to_regprocedure(:f) AND a.privilege_type='EXECUTE' AND NOT a.is_grantable
				""").param("f", RESOLVER).query(String.class).single()).isEqualTo("banfield_resolucion_admin,banfield_schema_owner");
		// The dedicated login gained no table access.
		for (String tabla : List.of("tutor", "documento", "solicitud_correccion_adulto")) {
			sinPermiso(() -> dedicado.sql("SELECT count(*) FROM gestion_patin." + tabla).query(Long.class).single());
		}
		// The athlete resolver never reaches an adult request, and this one never reaches an athlete request.
		assertThat(dedicado.sql("""
				SELECT codigo FROM gestion_patin.c5_resolver_solicitud_admin(:e,:u,:id,0,NULL,'RECHAZAR','CONTACTE_AL_CLUB',NULL)
				""").param("e", escuela).param("u", admin).param("id", solicitud).query(String.class).single())
				.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		assertThat(resolver(dedicado, admin, contacto, 0, null, "RECHAZAR", "CONTACTE_AL_CLUB", null).codigo())
				.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		for (var r : List.of(
				resolver(dedicado, admin, solicitud, 0, null, "APROBAR", null, null),
				resolver(dedicado, admin, solicitud, 0, 0L, "RECHAZAR", "CONTACTE_AL_CLUB", null),
				resolver(dedicado, admin, solicitud, 0, null, "OBSERVAR", "CONTACTE_AL_CLUB", "  "),
				resolver(dedicado, admin, solicitud, 0, null, "CONFIRMAR", null, null))) {
			assertThat(r.codigo()).isEqualTo("SOLICITUD_INVALIDA");
		}

		// An open responsibility of the adult, and the accounts and links, must survive the approval untouched.
		datos.sql("""
				INSERT INTO gestion_patin.tutor_deportista
				    (escuela_id, familia_id, deportista_id, tutor_id, creado_por, solicitud_id, huella_solicitud)
				VALUES (:e, :f, :d, :t, :a, gen_random_uuid(), repeat('a', 64))
				""").param("e", escuela).param("f", familia).param("d", deportista).param("t", adulto).param("a", admin)
				.update();
		var accesos = foto("tutor_deportista", "familia_deportista", "usuario");

		// A failure while auditing reverts the adult, the documents and the request.
		documento(adulto, "DNI_TUTOR_FRENTE");
		var antes = foto(tablas);
		datos.sql("""
				ALTER TABLE gestion_patin.auditoria ADD CONSTRAINT prueba_fallo_c54
				CHECK (accion <> 'SOLICITUD_CORRECCION_APROBADA') NOT VALID
				""").update();
		assertThatThrownBy(() -> resolver(dedicado, admin, solicitud, 0, 0L, "APROBAR", null, null))
				.isInstanceOf(DataAccessException.class);
		assertThat(foto(tablas)).isEqualTo(antes);
		datos.sql("ALTER TABLE gestion_patin.auditoria DROP CONSTRAINT prueba_fallo_c54").update();

		assertThat(resolver(dedicado, admin, solicitud, 0, 0L, "APROBAR", null, null))
				.isEqualTo(new Resolucion("OK", "APROBADA", 1, "{dni,nombre}", 1));
		assertThat(datos.sql("""
				SELECT concat_ws('|', nombre, apellido, dni, verificacion, verificado_por, version)
				FROM gestion_patin.tutor WHERE id=:t
				""").param("t", adulto).query(String.class).single())
				.isEqualTo("Corregida|Sintética|25999001|VERIFICADO|" + admin + "|1");
		assertThat(foto("tutor_deportista", "familia_deportista", "usuario")).isEqualTo(accesos);
		assertThat(auditoria(solicitud)).containsExactly("SOLICITUD_CORRECCION_APROBADA|SOLICITUD_CORRECCION");
		assertThat(datos.sql("""
				SELECT detalle::text FROM gestion_patin.auditoria
				WHERE recurso_id=:id AND accion='SOLICITUD_CORRECCION_APROBADA'
				""").param("id", solicitud).query(String.class).single())
				.isEqualTo("{\"campos\": [\"dni\", \"nombre\"], \"tutorId\": \"" + adulto + "\"}");
		assertThat(foto("auditoria")).doesNotContain("25999001", "Corregida");

		// The athlete correction keeps its own audit branch.
		assertThat(dedicado.sql("""
				SELECT codigo FROM gestion_patin.c5_resolver_solicitud_admin(:e,:u,:id,0,NULL,'RECHAZAR','CONTACTE_AL_CLUB',NULL)
				""").param("e", escuela).param("u", admin).param("id", contacto).query(String.class).single()).isEqualTo("OK");
		assertThat(datos.sql("""
				SELECT detalle::text FROM gestion_patin.auditoria
				WHERE recurso_id=:id AND accion='SOLICITUD_CORRECCION_RECHAZADA'
				""").param("id", contacto).query(String.class).single()).isEqualTo("{\"motivoCodigo\": \"CONTACTE_AL_CLUB\"}");
	}

	private UUID pedir(UUID tutor, String propuesta) {
		return runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,CAST(:p AS jsonb),:k,repeat('a',64),100,1000,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor).param("p", propuesta)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
	}

	private Resolucion resolver(JdbcClient c, UUID actor, UUID solicitud, long version, Long versionTutor, String accion,
			String codigo, String detalle) {
		return c.sql("""
				SELECT codigo, estado, version, campos::text AS campos, documentos
				FROM gestion_patin.c5_resolver_solicitud_adulto_admin(:e,:u,:s,:v,:vt,:a,:c,:d)
				""").param("e", escuela).param("u", actor).param("s", solicitud).param("v", version)
				.param("vt", versionTutor, Types.BIGINT).param("a", accion).param("c", codigo, Types.VARCHAR)
				.param("d", detalle, Types.VARCHAR)
				.query((r, n) -> new Resolucion(r.getString("codigo"), r.getString("estado"), r.getLong("version"),
						r.getString("campos"), r.getInt("documentos")))
				.single();
	}

	private void documento(UUID tutor, String tipo) {
		var id = UUID.randomUUID();
		datos.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,tutor_id,tipo,nombre_original,storage_key,mime_type,
				    tamanio_bytes,estado,cargado_por,revisado_por,revisado_en)
				VALUES (:id,:e,:t,:tipo,'sintetico.pdf',:k,'application/pdf',1,'APROBADO',:u,:a,now())
				""").param("id", id).param("e", escuela).param("t", tutor).param("tipo", tipo).param("k", id.toString())
				.param("u", cuenta).param("a", admin).update();
	}

	private List<String> auditoria(UUID recurso) {
		return datos.sql("""
				SELECT concat_ws('|', accion, recurso_tipo) FROM gestion_patin.auditoria WHERE recurso_id=:id ORDER BY id
				""").param("id", recurso).query(String.class).list();
	}

	private String foto(String... tablas) {
		var texto = new StringBuilder();
		for (String tabla : tablas) {
			texto.append(datos.sql("SELECT coalesce(string_agg(row_to_json(t)::text, E'\\n' ORDER BY row_to_json(t)::text), '') "
					+ "FROM gestion_patin." + tabla + " t").query(String.class).single()).append('\n');
		}
		return texto.toString();
	}

	private static void sinPermiso(org.assertj.core.api.ThrowableAssert.ThrowingCallable llamada) {
		assertThatThrownBy(llamada).isInstanceOfSatisfying(DataAccessException.class, e ->
				assertThat(((SQLException) e.getMostSpecificCause()).getSQLState()).isEqualTo("42501"));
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
