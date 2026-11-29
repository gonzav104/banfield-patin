package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("db")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class V23SolicitudesFamiliaresDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String FUNCION =
			"gestion_patin.transicionar_solicitud_deportista(uuid,uuid,uuid,uuid,bigint,jsonb)";

	private String bd;
	private JdbcClient propietario;
	private JdbcClient runtime;
	private DatosDb datos;
	private UUID escuela;
	private UUID familia;
	private UUID solicitante;

	@BeforeAll
	void migrarDesdeV22YCruzarLaV23OriginalConDatos() throws Exception {
		bd = PostgresDescartable.crearBase("c3");
		var admin = fuente(PostgresDescartable.usuario(), PostgresDescartable.clave());
		try (var c = admin.getConnection(); var s = c.createStatement()) {
			s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
			s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
		}
		var flyway = migrador(bd);
		flyway.target("22").load().migrate();
		propietario = JdbcClient.create(admin);
		datos = new DatosDb(propietario);
		escuela = datos.escuela("C3");
		familia = datos.familia(escuela, "C3", true);
		solicitante = datos.usuarioFamilia(escuela, familia, "solicitante@c3.invalid");
		assertThat(flyway.target("23").load().migrate().migrationsExecuted).isEqualTo(1);
		assertThat(funcionDisponible(propietario)).isFalse();
		UUID anterior = propietario.sql("""
				INSERT INTO gestion_patin.solicitud_familiar (escuela_id, familia_id, solicitante_id)
				VALUES (:e, :f, :u) RETURNING id
				""").param("e", escuela).param("f", familia).param("u", solicitante).query(UUID.class).single();
		propietario.sql("""
				INSERT INTO gestion_patin.solicitud_deportista (solicitud_id, escuela_id, familia_id, dni, nombre, apellido, relacion_declarada)
				VALUES (:id, :e, :f, '20598308', 'Caso', 'Sintetico', 'Tutor')
				""").param("id", anterior).param("e", escuela).param("f", familia).update();
		assertThat(flyway.target("23.1").load().migrate().migrationsExecuted).isEqualTo(1);
		assertThat(funcionDisponible(propietario)).isTrue();
		assertThat(propietario.sql("SELECT estado FROM gestion_patin.solicitud_deportista WHERE solicitud_id = :id")
				.param("id", anterior).query(String.class).single()).isEqualTo("PENDIENTE");
		flyway.load().validate();
		try (var c = fuente(MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : new String[] {"c1", "c2a", "c2b", "c3a"}) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
		runtime = JdbcClient.create(fuente(RUNTIME, CLAVE));
	}

	@Test
	void unaBaseV22AvanzaDirectamenteHastaV23Punto1() throws Exception {
		String otra = PostgresDescartable.crearBase("c3_v22");
		try {
			var admin = new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra), PostgresDescartable.usuario(),
					PostgresDescartable.clave());
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
			}
			var flyway = migrador(otra);
			flyway.target("22").load().migrate();
			assertThat(flyway.target("23.1").load().migrate().migrationsExecuted).isEqualTo(2);
			assertThat(funcionDisponible(JdbcClient.create(admin))).isTrue();
			flyway.load().validate();
		} finally {
			PostgresDescartable.eliminarBase(otra);
		}
	}

	@ParameterizedTest(name = "escritor legado: {0}")
	@ValueSource(booleans = {true, false})
	void v232SoportaEscritorLegadoYUsaUnSoloInstanteParaElVencimiento(boolean legado) throws Exception {
		String otra = PostgresDescartable.crearBase("c3_v232");
		try {
			var admin = new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra), PostgresDescartable.usuario(),
					PostgresDescartable.clave());
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
			}
			var flyway = migrador(otra);
			flyway.target("23.1").load().migrate();
			var propietarioOtra = JdbcClient.create(admin);
			var d = new DatosDb(propietarioOtra);
			var e = d.escuela("C3.2 legado");
			var f = d.familia(e, "Legado", true);
			var u = d.usuarioFamilia(e, f, "v232-legado@example.invalid");
			var fa = d.familia(e, "Ajena", true);
			var ua = d.usuarioFamilia(e, fa, "v232-ajeno@example.invalid");
			var id = propietarioOtra.sql("""
					INSERT INTO gestion_patin.solicitud_familiar (escuela_id,familia_id,solicitante_id)
					VALUES (:e,:f,:u) RETURNING id
					""").param("e", e).param("f", f).param("u", u).query(UUID.class).single();
			propietarioOtra.sql("""
					INSERT INTO gestion_patin.solicitud_deportista
					    (solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
					VALUES (:id,:e,:f,'20598309','Caso','Sintetico','Tutor')
					""").param("id", id).param("e", e).param("f", f).update();
			propietarioOtra.sql("""
					INSERT INTO gestion_patin.solicitud_idempotencia
					    (escuela_id,familia_id,solicitante_id,clave,huella,solicitud_id,respuesta_estado,respuesta_http,creada_en)
					SELECT :e,:f,:u,gen_random_uuid(),repeat('a',64),:id,'PENDIENTE',201,
					       CASE WHEN n=0 THEN timestamptz '2020-01-01 00:00:00+00' ELSE now() END
					FROM generate_series(0,101) AS n
					""").param("e", e).param("f", f).param("u", u).param("id", id).update();

			assertThat(flyway.target("23.2").load().migrate().migrationsExecuted).isEqualTo(1);
			flyway.load().validate();
			assertThat(propietarioOtra.sql("""
					SELECT count(*) FROM gestion_patin.solicitud_idempotencia
					WHERE vence_en=creada_en + interval '720 hours' AND solicitud_id=:id AND respuesta_http=201
					""").param("id", id).query(Long.class).single()).isEqualTo(102);
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute("SET ROLE " + OWNER);
				for (String corte : new String[] {"c1", "c2a", "c2b", "c3a", "c3a1"}) {
					stmt.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
				}
			}
			var jr = JdbcClient.create(new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra), RUNTIME, CLAVE));
			if (legado) {
				assertThat(jr.sql("""
						INSERT INTO gestion_patin.solicitud_idempotencia
						    (escuela_id,familia_id,solicitante_id,clave,huella,solicitud_id,respuesta_estado,respuesta_http)
						VALUES (:e,:f,:u,gen_random_uuid(),repeat('a',64),:id,'PENDIENTE',201)
						RETURNING vence_en = creada_en + interval '720 hours'
						""").param("e", e).param("f", f).param("u", u).param("id", id).query(Boolean.class).single()).isTrue();
				return;
			}
			var clave = propietarioOtra.sql("SELECT clave FROM gestion_patin.solicitud_idempotencia WHERE creada_en < '2021-01-01'")
					.query(UUID.class).single();
			assertThat(prepararAlta(jr, e, f, ua, clave)).isEmpty();
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				String ddl = propietarioOtra.sql("""
						SELECT pg_get_functiondef('gestion_patin.preparar_alta_solicitud(uuid,uuid,uuid,uuid)'::regprocedure)
						""").query(String.class).single();
				stmt.execute("SET ROLE " + OWNER);
				stmt.execute("CREATE SEQUENCE gestion_patin.reloj_prueba");
				// Antes, justo al vencer y luego un retroceso. La tercera lectura no debe ocurrir.
				stmt.execute(ddl.replace("clock_timestamp()", """
						CASE nextval('gestion_patin.reloj_prueba')
						WHEN 2 THEN timestamptz '2020-01-31 00:00:00Z'
						ELSE timestamptz '2020-01-30 23:59:59.999999Z' END
						"""));
			}
			assertThat(prepararAlta(jr, e, f, u, clave)).containsExactly(201);
			assertThat(jr.sql("SELECT count(*) FROM gestion_patin.solicitud_idempotencia").query(Long.class).single())
					.isEqualTo(102);
			assertThat(prepararAlta(jr, e, f, u, clave)).hasSize(1).containsNull();
			assertThat(propietarioOtra.sql("SELECT last_value FROM gestion_patin.reloj_prueba").query(Long.class).single())
					.isEqualTo(2);
			assertThat(jr.sql("SELECT count(*) FROM gestion_patin.solicitud_idempotencia").query(Long.class).single())
					.isEqualTo(101);
			assertThat(jr.sql("SELECT count(*) FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id")
					.param("id", id).query(Long.class).single()).isOne();
			falla("42501", () -> jr.sql("DELETE FROM gestion_patin.solicitud_idempotencia").update());
		} finally {
			PostgresDescartable.eliminarBase(otra);
		}
	}

	@Test
	void migraV233YRevocaLaResolucionAlRolComunSinPerderTrazabilidad() throws Exception {
		String otra = PostgresDescartable.crearBase("c3_v233");
		try {
			var admin = new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra), PostgresDescartable.usuario(),
					PostgresDescartable.clave());
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
			}
			var flyway = migrador(otra);
			flyway.target("23.2").load().migrate();
			var jo = JdbcClient.create(admin);
			var d = new DatosDb(jo);
			var e = d.escuela("Resolución C3-B");
			var eAjena = d.escuela("Resolución ajena");
			var f = d.familia(e, "Solicitante", true);
			var fAjena = d.familia(e, "Otra familia", true);
			var u = d.usuarioFamilia(e, f, "v233-familia@example.invalid");
			var a = d.admin(e, "v233-admin@example.invalid", true);
			var aAjeno = d.admin(eAjena, "v233-admin-ajeno@example.invalid", true);
			var id = jo.sql("""
					INSERT INTO gestion_patin.solicitud_familiar(escuela_id,familia_id,solicitante_id)
					VALUES(:e,:f,:u) RETURNING id
					""").param("e", e).param("f", f).param("u", u).query(UUID.class).single();
			jo.sql("""
					INSERT INTO gestion_patin.solicitud_deportista(solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
					VALUES(:id,:e,:f,'20598310','Caso','Sintético','Tutor')
					""").param("id", id).param("e", e).param("f", f).update();
			assertThat(flyway.target("23.3").load().migrate().migrationsExecuted).isOne();
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				RolResolucionPrueba.crear(c);
				stmt.execute("SET ROLE " + OWNER);
				for (String corte : new String[]{"c1", "c2a", "c2b", "c3a", "c3a1"}) {
					stmt.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
				}
				// Simula una V23.3 que ya recibió la concesión del candidato anterior.
				stmt.execute("""
						GRANT EXECUTE ON FUNCTION
						    gestion_patin.resolver_solicitud_deportista_admin(uuid,uuid,uuid,bigint,text,text,text,uuid)
						    TO banfield_runtime
						""");
			}
			assertThat(flyway.target("23.4").load().migrate().migrationsExecuted).isOne();
			flyway.load().validate();
			var jr = JdbcClient.create(new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra), RUNTIME, CLAVE));
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute("SET ROLE " + OWNER);
				RolResolucionPrueba.conceder(c);
			}
			var jd = JdbcClient.create(new DriverManagerDataSource(PostgresDescartable.urlDeBase(otra),
					RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE));
			falla("42501", () -> jr.sql("UPDATE gestion_patin.solicitud_familiar SET version=1").update());
			falla("42501", () -> jr.sql("DELETE FROM gestion_patin.solicitud_deportista").update());
			var atleta = d.deportista(e, "20598310", "Existente", "Sintético");
			var vinculoAjeno = d.vinculo(e, fAjena, atleta, "ACTIVO", true, a);
			var vinculoPropio = d.vinculo(e, f, atleta, "ACTIVO", false, a);
			assertThat(jr.sql("SELECT pg_has_role(session_user, :rol, 'MEMBER')")
					.param("rol", RolResolucionPrueba.ROL).query(Boolean.class).single()).isFalse();
			falla("42501", () -> jr.sql("SET ROLE " + RolResolucionPrueba.ROL).update());
			falla("42501", () -> aprobarComoRuntime(jr, e, a, id, vinculoPropio));
			falla("42501", () -> jr.sql("SELECT gestion_patin.bloquear_solicitud_deportista_admin(:e,:a,:id)")
					.param("e", e).param("a", a).param("id", id).query(Boolean.class).single());
			// Aun con un UPDATE directo concedido por error, el trigger excluye el login común.
			try (var c = admin.getConnection(); var stmt = c.createStatement()) {
				stmt.execute("GRANT UPDATE ON gestion_patin.solicitud_familiar TO banfield_runtime");
			}
			falla("42501", () -> jr.sql("""
					UPDATE gestion_patin.solicitud_familiar SET estado='APROBADA',
					    resuelta_por=:a, resuelta_en=now(), resultado_deportista_id=:d WHERE id=:id
					""").param("a", a).param("d", atleta).param("id", id).update());
			assertThat(aprobarComoRuntime(jd, e, u, id, vinculoPropio)).isFalse();
			assertThat(aprobarComoRuntime(jd, e, aAjeno, id, vinculoPropio)).isFalse();
			assertThat(aprobarComoRuntime(jd, e, a, id, vinculoAjeno)).isFalse();
			assertThat(aprobarComoRuntime(jd, e, a, id, vinculoPropio)).isTrue();
			assertThat(aprobarComoRuntime(jd, e, a, id, vinculoPropio)).isFalse();
			assertThat(jo.sql("""
					SELECT count(*) FROM gestion_patin.auditoria
					WHERE recurso_id=:id AND accion='SOLICITUD_DEPORTISTA_APROBADA' AND usuario_id=:a
					  AND detalle=jsonb_build_object('deportistaId',CAST(:d AS uuid))
					""").param("id", id).param("a", a).param("d", atleta).query(Long.class).single()).isOne();
			assertThat(jo.sql("SELECT resultado_deportista_id FROM gestion_patin.solicitud_familiar WHERE id=:id")
					.param("id", id).query(UUID.class).single()).isEqualTo(atleta);
			assertThat(jo.sql("SELECT count(*) FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id")
					.param("id", id).query(Long.class).single()).isZero();
			falla("23503", () -> jo.sql("DELETE FROM gestion_patin.familia_deportista WHERE id=:v")
					.param("v", vinculoPropio).update());
		} finally {
			PostgresDescartable.eliminarBase(otra);
		}
	}

	private static boolean aprobarComoRuntime(JdbcClient jdbc, UUID e, UUID u, UUID id, UUID vinculo) {
		return jdbc.sql("""
				SELECT gestion_patin.resolver_solicitud_deportista_admin(:e,:u,:id,0,'APROBADA',NULL,NULL,:v)
				""").param("e", e).param("u", u).param("id", id).param("v", vinculo).query(Boolean.class).single();
	}

	private static java.util.List<Integer> prepararAlta(JdbcClient jdbc, UUID e, UUID f, UUID u, UUID k) {
		return jdbc.sql("SELECT respuesta_http FROM gestion_patin.preparar_alta_solicitud(:e,:f,:u,:k)")
				.param("e", e).param("f", f).param("u", u).param("k", k)
				.query((rs, n) -> rs.getObject(1, Integer.class)).list();
	}

	private static boolean funcionDisponible(JdbcClient jdbc) {
		return jdbc.sql("SELECT to_regprocedure(:f) IS NOT NULL").param("f", FUNCION).query(Boolean.class).single();
	}

	private static org.flywaydb.core.api.configuration.FluentConfiguration migrador(String base) {
		return Flyway.configure().dataSource(PostgresDescartable.urlDeBase(base), MIGRADOR, CLAVE)
				.initSql("SET ROLE " + OWNER).schemas("gestion_patin").defaultSchema("gestion_patin").cleanDisabled(true);
	}

	@AfterAll
	void limpiar() throws SQLException {
		if (bd != null) {
			PostgresDescartable.eliminarBase(bd);
			var global = new DriverManagerDataSource(PostgresDescartable.url(), PostgresDescartable.usuario(),
					PostgresDescartable.clave());
			try (var c = global.getConnection(); var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	@Test
	void proyectaEstadosYPermiteRetirarElDetalleTerminalSinPerderElReenvio() {
		var id = abrir(escuela, familia, solicitante);
		detalle(id, escuela, familia, "20598300");
		runtime.sql("""
				INSERT INTO gestion_patin.solicitud_idempotencia
					(escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http)
				VALUES (:e, :f, :u, :k, :h, :id, 'PENDIENTE', 201)
				""").param("e", escuela).param("f", familia).param("u", solicitante).param("k", UUID.randomUUID())
				.param("h", "a".repeat(64)).param("id", id).update();

		var admin = datos.admin(escuela, "admin@c3.invalid", true);
		propietario.sql("""
				UPDATE gestion_patin.solicitud_familiar SET estado = 'OBSERVADA', motivo_codigo = 'DATOS_INCOMPLETOS',
					resuelta_por = :a, resuelta_en = now(), version = version + 1 WHERE id = :id
				""").param("a", admin).param("id", id).update();
		assertThat(estadoDetalle(id)).isEqualTo("OBSERVADA");
		var otro = abrir(escuela, familia, solicitante);
		falla("23505", () -> detalle(otro, escuela, familia, "20598300"));

		propietario.sql("""
				UPDATE gestion_patin.solicitud_familiar SET estado = 'PENDIENTE', motivo_codigo = NULL,
					resuelta_por = NULL, resuelta_en = NULL, version = version + 1 WHERE id = :id
				""").param("id", id).update();
		assertThat(estadoDetalle(id)).isEqualTo("PENDIENTE");
		propietario.sql("UPDATE gestion_patin.solicitud_familiar SET estado = 'CANCELADA', version = version + 1 WHERE id = :id")
				.param("id", id).update();
		assertThat(estadoDetalle(id)).isEqualTo("CANCELADA");
		detalle(otro, escuela, familia, "20598300");
		assertThat(propietario.sql("DELETE FROM gestion_patin.solicitud_deportista WHERE solicitud_id = :id")
				.param("id", id).update()).isEqualTo(1);
		assertThat(runtime.sql("SELECT respuesta_http FROM gestion_patin.solicitud_idempotencia WHERE solicitud_id = :id")
				.param("id", id).query(Integer.class).single()).isEqualTo(201);
	}

	@Test
	void elIndiceTambienVerificaCorreccionesDeDni() {
		var primera = abrir(escuela, familia, solicitante);
		var segunda = abrir(escuela, familia, solicitante);
		detalle(primera, escuela, familia, "20598303");
		detalle(segunda, escuela, familia, "20598304");

		falla("23505", () -> propietario.sql("""
				UPDATE gestion_patin.solicitud_deportista SET dni = '20598303' WHERE solicitud_id = :id
				""").param("id", segunda).update());
		assertThat(propietario.sql("SELECT dni FROM gestion_patin.solicitud_deportista WHERE solicitud_id = :id")
				.param("id", segunda).query(String.class).single()).isEqualTo("20598304");

		propietario.sql("UPDATE gestion_patin.solicitud_familiar SET estado = 'CANCELADA' WHERE id = :id")
				.param("id", primera).update();
		assertThat(propietario.sql("UPDATE gestion_patin.solicitud_deportista SET dni = '20598303' WHERE solicitud_id = :id")
				.param("id", segunda).update()).isEqualTo(1);
	}

	@Test
	void verificaAislamientoDeClavesYPrivilegiosDelRuntime() {
		var ajena = datos.familia(escuela, "Ajena", true);
		falla("23503", () -> abrir(escuela, ajena, solicitante));
		var usuarioAjeno = datos.usuarioFamilia(escuela, ajena, "otro@c3.invalid");
		var id = abrir(escuela, familia, solicitante);
		detalle(id, escuela, familia, "20598301");
		var otro = abrir(escuela, ajena, usuarioAjeno);
		falla("23503", () -> detalle(otro, escuela, familia, "20598302"));
		detalle(otro, escuela, ajena, "20598301");
		falla("42501", () -> runtime.sql("UPDATE gestion_patin.solicitud_familiar SET estado = 'CANCELADA'").update());
		falla("42501", () -> runtime.sql("UPDATE gestion_patin.solicitud_deportista SET estado = 'CANCELADA'").update());
		falla("42501", () -> runtime.sql("DELETE FROM gestion_patin.solicitud_deportista").update());
		falla("42501", () -> runtime.sql("TRUNCATE gestion_patin.solicitud_idempotencia").update());
	}

	@Test
	void impideMezclarEscuelasSinAfectarSolicitudesExistentes() {
		var otraEscuela = datos.escuela("c3-otra-escuela");
		var otraFamilia = datos.familia(otraEscuela, "Otra", true);
		var otroActor = datos.usuarioFamilia(otraEscuela, otraFamilia, "otra-escuela@c3.invalid");
		falla("23503", () -> abrir(otraEscuela, familia, solicitante));

		var id = abrir(escuela, familia, solicitante);
		var otroId = abrir(otraEscuela, otraFamilia, otroActor);
		detalle(id, escuela, familia, "20598305");
		detalle(otroId, otraEscuela, otraFamilia, "20598305");
		var antes = estadoV23();
		falla("23503", () -> runtime.sql("""
				INSERT INTO gestion_patin.solicitud_idempotencia
				    (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http)
				VALUES (:e, :f, :u, :k, :h, :id, 'PENDIENTE', 200)
				""").param("e", otraEscuela).param("f", otraFamilia).param("u", otroActor)
				.param("k", UUID.randomUUID()).param("h", "b".repeat(64)).param("id", id).update());
		assertThat(estadoV23()).isEqualTo(antes);
	}

	private String estadoV23() {
		return propietario.sql("""
				SELECT md5(jsonb_build_array(
				    (SELECT jsonb_agg(to_jsonb(s) ORDER BY id) FROM gestion_patin.solicitud_familiar s),
				    (SELECT jsonb_agg(to_jsonb(d) ORDER BY solicitud_id) FROM gestion_patin.solicitud_deportista d),
				    (SELECT jsonb_agg(to_jsonb(i) ORDER BY escuela_id, solicitante_id, clave)
				        FROM gestion_patin.solicitud_idempotencia i)
				)::text)
				""").query(String.class).single();
	}

	@Test
	void runtimeSoloTieneLasConcesionesEfectivasDeAltaYLectura() {
		assertThat(propietario.sql("""
				SELECT c.table_name || '.' || c.column_name
				FROM information_schema.columns c
				WHERE c.table_schema = 'gestion_patin'
				  AND c.table_name IN ('solicitud_familiar', 'solicitud_deportista', 'solicitud_idempotencia')
				  AND has_column_privilege('banfield_runtime', format('%I.%I', c.table_schema, c.table_name),
				                           c.column_name, 'UPDATE, REFERENCES')
				""").query(String.class).list()).isEmpty();
		assertThat(propietario.sql("""
				SELECT c.relname::text
				FROM pg_class c
				WHERE c.relnamespace = 'gestion_patin'::regnamespace
				  AND c.relname IN ('solicitud_familiar', 'solicitud_deportista', 'solicitud_idempotencia')
				  AND has_table_privilege('banfield_runtime', c.oid,
				        'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER, SELECT WITH GRANT OPTION')
				""").query(String.class).list()).isEmpty();
		falla("42501", () -> runtime.sql("""
				INSERT INTO gestion_patin.solicitud_familiar (escuela_id, familia_id, solicitante_id, estado)
				VALUES (:e, :f, :u, 'CANCELADA')
				""").param("e", escuela).param("f", familia).param("u", solicitante).update());
	}

	@Test
	void runtimeSoloTransicionaConActorDelAlcanceYVersionVigente() {
		var ajena = datos.familia(escuela, "Otro alcance", true);
		var actorAjeno = datos.usuarioFamilia(escuela, ajena, "transicion@c3.invalid");
		var id = abrir(escuela, familia, solicitante);
		detalle(id, escuela, familia, "20598306");
		assertThat(transicionar(id, actorAjeno, 0, null)).isFalse();
		assertThat(transicionar(id, solicitante, 1, null)).isFalse();
		assertThat(transicionar(id, solicitante, 0,
				"{\"dni\":\"20598307\",\"nombre\":\"Caso\",\"apellido\":\"Sintetico\",\"relacion_declarada\":\"Tutor\"}")).isTrue();
		assertThat(transicionar(id, solicitante, 0, null)).isFalse();
		assertThat(transicionar(id, solicitante, 1, null)).isTrue();
		assertThat(estadoDetalle(id)).isEqualTo("CANCELADA");
	}

	private boolean transicionar(UUID id, UUID actor, long version, String cambio) {
		return runtime.sql("""
				SELECT gestion_patin.transicionar_solicitud_deportista(:e,:f,:a,:id,:v,cast(:c AS jsonb))
				""").param("e", escuela).param("f", familia).param("a", actor).param("id", id)
				.param("v", version).param("c", cambio).query(Boolean.class).single();
	}

	private UUID abrir(UUID e, UUID f, UUID u) {
		var id = UUID.randomUUID();
		runtime.sql("INSERT INTO gestion_patin.solicitud_familiar (id, escuela_id, familia_id, solicitante_id) VALUES (:id,:e,:f,:u)")
				.param("id", id).param("e", e).param("f", f).param("u", u).update();
		return id;
	}

	private void detalle(UUID id, UUID e, UUID f, String dni) {
		runtime.sql("""
				INSERT INTO gestion_patin.solicitud_deportista (solicitud_id, escuela_id, familia_id, dni, nombre, apellido, relacion_declarada)
				VALUES (:id, :e, :f, :dni, 'Caso', 'Sintetico', 'Tutor')
				""").param("id", id).param("e", e).param("f", f).param("dni", dni).update();
	}

	private String estadoDetalle(UUID id) {
		return runtime.sql("SELECT estado FROM gestion_patin.solicitud_deportista WHERE solicitud_id = :id")
				.param("id", id).query(String.class).single();
	}

	private DriverManagerDataSource fuente(String usuario, String clave) {
		return new DriverManagerDataSource(PostgresDescartable.urlDeBase(bd), usuario, clave);
	}

	private static void falla(String estadoSql, Runnable accion) {
		assertThatThrownBy(accion::run).rootCause().isInstanceOfSatisfying(SQLException.class,
				e -> assertThat(e.getSQLState()).isEqualTo(estadoSql));
	}
}
