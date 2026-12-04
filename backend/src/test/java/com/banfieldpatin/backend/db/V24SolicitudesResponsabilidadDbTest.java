package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("db")
class V24SolicitudesResponsabilidadDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String CREAR = "gestion_patin.c4_crear_solicitud(uuid,uuid,uuid,uuid,uuid,text,uuid,text,integer,integer,integer)";

	@Test
	void migraDesdeV234PobladaYConcedeSoloViasAutorizadasParaC4() throws Exception {
		String bd = PostgresDescartable.crearBase("c4");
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
		var admin = fuente(url, PostgresDescartable.usuario(), PostgresDescartable.clave());
		try (var c = admin.getConnection(); var s = c.createStatement()) {
			s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
			s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
		}
		var config = Flyway.configure().dataSource(url, MIGRADOR, CLAVE).initSql("SET ROLE " + OWNER)
				.schemas("gestion_patin").defaultSchema("gestion_patin").cleanDisabled(true);
		config.target("23.4").load().migrate();
		var owner = JdbcClient.create(admin);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("c4-migracion");
		var familia = datos.familia(escuela, "Sintética", true);
		var cuenta = datos.usuarioFamilia(escuela, familia, "familia@c4.invalid");
		var tutor = datos.tutor(escuela, familia, "Persona", "Sintética");
		var dep = datos.deportista(escuela, "20598342", "Persona", "Sintética");
		datos.vinculo(escuela, familia, dep, "ACTIVO", true, datos.admin(escuela, "admin@c4.invalid", true));
		var c3 = owner.sql("""
				INSERT INTO gestion_patin.solicitud_familiar (escuela_id,familia_id,solicitante_id)
				VALUES (:e,:f,:u) RETURNING id
				""").param("e", escuela).param("f", familia).param("u", cuenta).query(UUID.class).single();
		owner.sql("""
				INSERT INTO gestion_patin.solicitud_deportista
				    (solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
				VALUES (:id,:e,:f,'20598342','Persona','Sintética','Otro')
				""").param("id", c3).param("e", escuela).param("f", familia).update();
		var clave = UUID.randomUUID();
		owner.sql("""
				INSERT INTO gestion_patin.solicitud_idempotencia
				    (escuela_id,familia_id,solicitante_id,clave,huella,solicitud_id,respuesta_estado,respuesta_http)
				VALUES (:e,:f,:u,:k,repeat('a',64),:id,'PENDIENTE',201)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("k", clave).param("id", c3).update();

		assertThat(config.target("24").load().migrate().migrationsExecuted).isEqualTo(1);
		config.load().validate();
		try (var c = fuente(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : new String[] {"c1", "c2a", "c2b", "c3a", "c3a1", "c4"}) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
		assertThat(owner.sql("SELECT dni FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id")
				.param("id", c3).query(String.class).single()).isEqualTo("20598342");
		assertThat(owner.sql("SELECT tipo || ':' || estado || ':' || version FROM gestion_patin.solicitud_familiar WHERE id=:id")
				.param("id", c3).query(String.class).single()).isEqualTo("ALTA_DEPORTISTA:PENDIENTE:0");
		assertThat(owner.sql("SELECT EXISTS (SELECT 1 FROM pg_proc p, aclexplode(p.proacl) a WHERE p.oid=to_regprocedure(:nombre) AND a.grantee=0 AND a.privilege_type='EXECUTE')").param("nombre", CREAR)
				.query(Boolean.class).single()).isFalse();
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		var c4 = runtime.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor).param("d", dep)
				.param("k", clave).query(UUID.class).single();
		assertThat(c4).isNotNull().isNotEqualTo(c3);
		assertThatThrownBy(() -> runtime.sql("""
				INSERT INTO gestion_patin.solicitud_deportista
				    (solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
				VALUES (:id,:e,:f,'20598343','Otro','Sintético','Otro')
				""").param("id", c4).param("e", escuela).param("f", familia).update())
				.hasMessageContaining("fk_c3_detalle_tipo");
		assertThatThrownBy(() -> runtime.sql("""
				INSERT INTO gestion_patin.solicitud_idempotencia
				    (escuela_id,familia_id,solicitante_id,clave,huella,solicitud_id,respuesta_estado,respuesta_http)
				VALUES (:e,:f,:u,:k,repeat('a',64),:id,'PENDIENTE',201)
				""").param("id", c4).param("e", escuela).param("f", familia).param("u", cuenta)
				.param("k", UUID.randomUUID()).update()).hasMessageContaining("fk_c3_replay_tipo");
		assertThat(runtime.sql("SELECT solicitud_id FROM gestion_patin.solicitud_idempotencia WHERE clave=:k")
				.param("k", clave).query(UUID.class).single()).isEqualTo(c3);
		assertThatThrownBy(() -> runtime.sql("SELECT * FROM gestion_patin.solicitud_responsabilidad_clave").query().listOfRows())
				.hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class).hasMessageContaining("solicitud_responsabilidad_clave");
		assertThatThrownBy(() -> runtime.sql("UPDATE gestion_patin.solicitud_responsabilidad SET tipo_declarado='PADRE'").update())
				.hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class);
		assertThat(runtime.sql("SELECT gestion_patin.c4_transicionar_solicitud(:e,:f,:u,:id,0,'TUTOR_LEGAL')")
				.param("e", escuela).param("f", familia).param("u", cuenta).param("id", c4).query(String.class).single()).isEqualTo("OK");
		assertThat(runtime.sql("SELECT tipo_declarado FROM gestion_patin.solicitud_responsabilidad WHERE solicitud_id=:id")
				.param("id", c4).query(String.class).single()).isEqualTo("TUTOR_LEGAL");
	}

	private static DriverManagerDataSource fuente(String url, String usuario, String clave) {
		return new DriverManagerDataSource(url, usuario, clave);
	}
}
