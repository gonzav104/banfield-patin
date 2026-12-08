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
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** U21-BIS C5-3: atomic resolution of corrections, its grants and its audit, with the deployment's separated roles. */
@Tag("db")
class V27ResolucionCorreccionDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String RESOLVER =
			"gestion_patin.c5_resolver_solicitud_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)";

	private record Caso(UUID deportista, UUID solicitud) { }

	private record Resolucion(String codigo, String estado, long version, String campos, int documentos) { }

	private String url;
	private JdbcClient datos;
	private JdbcClient runtime;
	private JdbcClient dedicado;
	private DatosDb f;
	private UUID escuela;
	private UUID familia;
	private UUID cuenta;
	private UUID admin;
	private int secuencia = 30_100_000;

	@Test
	void resuelveCorreccionesEnUnaSolaTransaccionSoloPorElRolDeResolucion() throws Exception {
		String bd = PostgresDescartable.crearBase("c5t7");
		try {
			var previas = migrarDesdeV26Poblada(bd);
			identidadAplicaSoloLoPropuestoYDevuelveElDniAprobadoARevision();
			sinCambioEfectivoNoTocaDeportistaNiDocumentos();
			contactoReemplazaLosSeisSinTocarElDni();
			duplicadosVinculoVersionesYEstadoNoEscribenNada();
			observarYRechazarNoAplicanNada();
			unFalloRevierteTodo();
			losBloqueosNoSeEsperanSinLimite();
			c3YC4ConservanSuAuditoria(previas);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = fuente(PostgresDescartable.url(), PostgresDescartable.usuario(), PostgresDescartable.clave()).getConnection();
					var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private List<UUID> migrarDesdeV26Poblada(String bd) throws Exception {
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
		flyway.target("26").load().migrate();
		conceder("c1", "c2a", "c2b", "c3a", "c3a1", "c3b", "c4", "c4-t2", "c5");
		datos = JdbcClient.create(superusuario);
		runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));
		dedicado = JdbcClient.create(fuente(url, RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE));
		f = new DatosDb(datos);
		escuela = f.escuela("c5-resolucion");
		familia = f.familia(escuela, "Sintética", true);
		cuenta = f.usuarioFamilia(escuela, familia, "c5t7@familia.invalid");
		admin = f.admin(escuela, "c5t7@admin.invalid", true);

		var previa = caso("CORRECCION_CONTACTO", "{\"localidad\":\"Banfield\"}");
		var tutor = f.tutor(escuela, familia, "Persona", "Sintética");
		var c4 = runtime.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor)
				.param("d", previa.deportista()).param("k", UUID.randomUUID()).query(UUID.class).single();
		var c3 = datos.sql("""
				INSERT INTO gestion_patin.solicitud_familiar (escuela_id,familia_id,solicitante_id)
				VALUES (:e,:f,:u) RETURNING id
				""").param("e", escuela).param("f", familia).param("u", cuenta).query(UUID.class).single();
		datos.sql("""
				INSERT INTO gestion_patin.solicitud_deportista
				    (solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
				VALUES (:id,:e,:f,'20598998','Persona','Sintética','Otro')
				""").param("id", c3).param("e", escuela).param("f", familia).update();
		var antes = foto("deportista", "familia_deportista", "solicitud_familiar", "solicitud_deportista");

		assertThat(flyway.target("27").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();
		assertThat(foto("deportista", "familia_deportista", "solicitud_familiar", "solicitud_deportista")).isEqualTo(antes);
		assertThat(datos.sql("""
				SELECT p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
				    AND p.proowner='banfield_schema_owner'::regrole
				    AND NOT EXISTS (SELECT 1 FROM aclexplode(p.proacl) a WHERE a.grantee=0)
				FROM pg_proc p WHERE p.oid=to_regprocedure(:f)
				""").param("f", RESOLVER).query(Boolean.class).single()).isTrue();
		sinPermiso(() -> resolver(dedicado, escuela, admin, previa.solicitud(), 0, 0L, "APROBAR", null, null));
		conceder("c5-resolucion");
		sinPermiso(() -> resolver(runtime, escuela, admin, previa.solicitud(), 0, 0L, "APROBAR", null, null));
		sinPermiso(() -> resolver(dedicado, escuela, cuenta, previa.solicitud(), 0, 0L, "APROBAR", null, null));
		assertThat(datos.sql("""
				SELECT string_agg(a.grantee::regrole::text, ',' ORDER BY a.grantee::regrole::text) FROM pg_proc p
				CROSS JOIN LATERAL aclexplode(p.proacl) a
				WHERE p.oid=to_regprocedure(:f) AND a.privilege_type='EXECUTE' AND NOT a.is_grantable
				""").param("f", RESOLVER).query(String.class).single()).isEqualTo("banfield_resolucion_admin,banfield_schema_owner");
		// The dedicated login gained no table access.
		for (String tabla : List.of("solicitud_correccion", "documento")) {
			sinPermiso(() -> dedicado.sql("SELECT count(*) FROM gestion_patin." + tabla).query(Long.class).single());
		}
		return List.of(c3, c4);
	}

	private void identidadAplicaSoloLoPropuestoYDevuelveElDniAprobadoARevision() {
		var caso = caso("CORRECCION_IDENTIDAD", "{\"dni\":\"40999001\",\"nombre\":\"Corregida\"}");
		var frente = documento(caso.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var dorso = documento(caso.deportista(), "DNI_DEPORTISTA_DORSO", "APROBADO", true);
		var historico = documento(caso.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", false);
		var otro = documento(caso.deportista(), "CERTIFICADO_WADA", "APROBADO", true);
		var ajenos = filas(historico, otro);
		var archivo = archivo(frente);

		var r = aprobar(caso, 0, 0);

		assertThat(r).isEqualTo(new Resolucion("OK", "APROBADA", 1, "{dni,nombre}", 2));
		assertThat(ficha(caso.deportista())).isEqualTo("Corregida|Persona|40999001|||1");
		assertThat(documentoEstado(frente)).isEqualTo("CARGADO|||1");
		assertThat(documentoEstado(dorso)).isEqualTo("CARGADO|||1");
		assertThat(archivo(frente)).isEqualTo(archivo);
		assertThat(filas(historico, otro)).isEqualTo(ajenos);
		assertThat(datos.sql("""
				SELECT estado || ':' || version || ':' || resultado_deportista_id || ':' || resuelta_por
				FROM gestion_patin.solicitud_familiar WHERE id=:id
				""").param("id", caso.solicitud()).query(String.class).single())
				.isEqualTo("APROBADA:1:" + caso.deportista() + ":" + admin);
		assertThat(auditoria(caso.solicitud())).containsExactly("SOLICITUD_CORRECCION_APROBADA|SOLICITUD_CORRECCION|"
				+ "{\"campos\": [\"dni\", \"nombre\"], \"deportistaId\": \"" + caso.deportista() + "\"}");
		for (var id : List.of(frente, dorso)) {
			assertThat(datos.sql("""
					SELECT accion || '|' || recurso_tipo || '|' || usuario_id || '|' || (detalle->>'revisadoPor') || '|'
					       || ((detalle->>'revisadoEn')::timestamptz = '2026-01-02T03:04:05Z')::text
					       || '|' || (detalle->>'solicitudId')
					       || '|' || (SELECT string_agg(k, ',' ORDER BY k) FROM jsonb_object_keys(detalle) k)
					FROM gestion_patin.auditoria WHERE recurso_id=:id
					""").param("id", id).query(String.class).single()).isEqualTo("DOCUMENTO_DNI_DEVUELTO_A_REVISION|DOCUMENTO|"
					+ admin + "|" + admin + "|true|" + caso.solicitud() + "|revisadoEn,revisadoPor,solicitudId");
		}
		assertThat(foto("auditoria")).doesNotContain("40999001", "Corregida");
		assertThat(aprobar(caso, 1, 1).codigo()).isEqualTo("ESTADO_INCOMPATIBLE");

		// Documents that were not approved keep their state and revision.
		var observados = caso("CORRECCION_IDENTIDAD",
				"{\"fecha_nacimiento\":\"2012-03-04\",\"apellido\":\"Nuevo\",\"cuil\":\"20409990012\"}");
		var observado = documento(observados.deportista(), "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true);
		var cargado = documento(observados.deportista(), "DNI_DEPORTISTA_DORSO", "CARGADO", true);
		var iguales = filas(observado, cargado);
		assertThat(aprobar(observados, 0, 0))
				.isEqualTo(new Resolucion("OK", "APROBADA", 1, "{apellido,cuil,fechaNacimiento}", 0));
		assertThat(filas(observado, cargado)).isEqualTo(iguales);
	}

	private void sinCambioEfectivoNoTocaDeportistaNiDocumentos() {
		var caso = caso("CORRECCION_IDENTIDAD", "{\"nombre\":\"Persona\",\"apellido\":\"Persona\"}");
		var frente = documento(caso.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var antes = foto("deportista", "documento");
		assertThat(aprobar(caso, 0, 0)).isEqualTo(new Resolucion("OK", "APROBADA", 1, "{}", 0));
		assertThat(foto("deportista", "documento")).isEqualTo(antes);
		assertThat(documentoEstado(frente)).startsWith("APROBADO|");
		assertThat(auditoria(caso.solicitud())).singleElement().asString().contains("\"campos\": []");
	}

	private void contactoReemplazaLosSeisSinTocarElDni() {
		var caso = caso("CORRECCION_CONTACTO", "{\"localidad\":\"Temperley\",\"telefono_contacto\":\"1140000000\"}");
		datos.sql("UPDATE gestion_patin.deportista SET domicilio='Calle 1', localidad='Banfield', email_federativo='a@b.invalid' WHERE id=:d")
				.param("d", caso.deportista()).update();
		documento(caso.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var documentos = foto("documento");
		assertThat(aprobar(caso, 0, 0))
				.isEqualTo(new Resolucion("OK", "APROBADA", 1, "{domicilio,localidad,telefonoContacto}", 0));
		assertThat(datos.sql("""
				SELECT concat_ws('|', coalesce(domicilio,'-'), localidad, telefono_contacto, email_federativo, version)
				FROM gestion_patin.deportista WHERE id=:d
				""").param("d", caso.deportista()).query(String.class).single())
				.isEqualTo("-|Temperley|1140000000|a@b.invalid|1");
		assertThat(foto("documento")).isEqualTo(documentos);
		assertThat(foto("auditoria")).doesNotContain("Temperley", "1140000000");
	}

	private void duplicadosVinculoVersionesYEstadoNoEscribenNada() {
		f.deportista(escuela, "40888001", "Otro", "Activo");
		f.deportista(escuela, "40888002", "Otro", "Inactivo", false);
		f.deportistaConCuil(escuela, "40888003", "20408880035", "Otro", "Cuil");
		var activo = caso("CORRECCION_IDENTIDAD", "{\"dni\":\"40888001\",\"nombre\":\"X\"}");
		var inactivo = caso("CORRECCION_IDENTIDAD", "{\"dni\":\"40888002\"}");
		var cuil = caso("CORRECCION_IDENTIDAD", "{\"cuil\":\"20408880035\"}");
		var valido = caso("CORRECCION_IDENTIDAD", "{\"nombre\":\"Valida\"}");
		var revocado = caso("CORRECCION_IDENTIDAD", "{\"nombre\":\"Valida\"}");
		datos.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false WHERE deportista_id=:d")
				.param("d", revocado.deportista()).update();
		documento(activo.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var otraEscuela = f.escuela("c5-ajena");
		var otroAdmin = f.admin(otraEscuela, "ajeno@admin.invalid", true);
		var tablas = new String[] {"deportista", "documento", "solicitud_familiar", "solicitud_correccion", "auditoria"};
		var antes = foto(tablas);

		assertThat(aprobar(activo, 0, 0).codigo()).isEqualTo("DNI_DUPLICADO");
		assertThat(aprobar(inactivo, 0, 0).codigo()).isEqualTo("DNI_RESERVADO_POR_INACTIVO");
		assertThat(aprobar(cuil, 0, 0).codigo()).isEqualTo("CUIL_DUPLICADO");
		assertThat(aprobar(revocado, 0, 0).codigo()).isEqualTo("VINCULO_NO_ACTIVO");
		assertThat(aprobar(valido, 7, 0).codigo()).isEqualTo("EDICION_DESACTUALIZADA");
		assertThat(aprobar(valido, 0, 7).codigo()).isEqualTo("EDICION_DESACTUALIZADA");
		assertThat(resolver(dedicado, otraEscuela, otroAdmin, valido.solicitud(), 0, 0L, "APROBAR", null, null).codigo())
				.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		assertThat(resolver(dedicado, escuela, admin, UUID.randomUUID(), 0, 0L, "APROBAR", null, null).codigo())
				.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		// Invalid combinations never reach the data.
		var id = valido.solicitud();
		for (var r : List.of(
				resolver(dedicado, escuela, admin, id, 0, null, "APROBAR", null, null),
				resolver(dedicado, escuela, admin, id, 0, 0L, "APROBAR", "CONTACTE_AL_CLUB", null),
				resolver(dedicado, escuela, admin, id, 0, 0L, "RECHAZAR", "CONTACTE_AL_CLUB", null),
				resolver(dedicado, escuela, admin, id, 0, null, "RECHAZAR", "CONTACTE_AL_CLUB", "texto"),
				resolver(dedicado, escuela, admin, id, 0, null, "OBSERVAR", "CONTACTE_AL_CLUB", "  "),
				resolver(dedicado, escuela, admin, id, 0, null, "CONFIRMAR", null, null))) {
			assertThat(r.codigo()).isEqualTo("SOLICITUD_INVALIDA");
		}
		assertThat(foto(tablas)).isEqualTo(antes);
		// Observing and rejecting stay available without an ACTIVE link.
		assertThat(resolver(dedicado, escuela, admin, revocado.solicitud(), 0, null, "RECHAZAR", "CONTACTE_AL_CLUB", null)
				.codigo()).isEqualTo("OK");
	}

	private void observarYRechazarNoAplicanNada() {
		var observar = caso("CORRECCION_IDENTIDAD", "{\"nombre\":\"No aplicar\"}");
		var rechazar = caso("CORRECCION_CONTACTO", "{\"localidad\":\"No aplicar\"}");
		documento(observar.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var antes = foto("deportista", "documento");
		assertThat(resolver(dedicado, escuela, admin, observar.solicitud(), 0, null, "OBSERVAR", "DATOS_INCOMPLETOS", " Revisar. "))
				.isEqualTo(new Resolucion("OK", "OBSERVADA", 1, null, 0));
		assertThat(resolver(dedicado, escuela, admin, rechazar.solicitud(), 0, null, "RECHAZAR", "CONTACTE_AL_CLUB", null))
				.isEqualTo(new Resolucion("OK", "RECHAZADA", 1, null, 0));
		assertThat(foto("deportista", "documento")).isEqualTo(antes);
		assertThat(datos.sql("SELECT motivo_detalle FROM gestion_patin.solicitud_familiar WHERE id=:id")
				.param("id", observar.solicitud()).query(String.class).single()).isEqualTo("Revisar.");
		assertThat(auditoria(observar.solicitud())).containsExactly(
				"SOLICITUD_CORRECCION_OBSERVADA|SOLICITUD_CORRECCION|{\"motivoCodigo\": \"DATOS_INCOMPLETOS\"}");
		assertThat(auditoria(rechazar.solicitud())).containsExactly(
				"SOLICITUD_CORRECCION_RECHAZADA|SOLICITUD_CORRECCION|{\"motivoCodigo\": \"CONTACTE_AL_CLUB\"}");
	}

	private void unFalloRevierteTodo() {
		var caso = caso("CORRECCION_IDENTIDAD", "{\"nombre\":\"Revertida\"}");
		documento(caso.deportista(), "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var tablas = new String[] {"deportista", "documento", "solicitud_familiar", "solicitud_correccion", "auditoria"};
		var antes = foto(tablas);
		datos.sql("""
				ALTER TABLE gestion_patin.auditoria ADD CONSTRAINT prueba_fallo_c5
				CHECK (accion <> 'SOLICITUD_CORRECCION_APROBADA') NOT VALID
				""").update();
		assertThatThrownBy(() -> aprobar(caso, 0, 0)).isInstanceOf(DataAccessException.class);
		assertThat(foto(tablas)).isEqualTo(antes);
		datos.sql("ALTER TABLE gestion_patin.auditoria DROP CONSTRAINT prueba_fallo_c5").update();
		assertThat(aprobar(caso, 0, 0).codigo()).isEqualTo("OK");
	}

	private void losBloqueosNoSeEsperanSinLimite() throws Exception {
		var caso = caso("CORRECCION_CONTACTO", "{\"localidad\":\"X\"}");
		var propia = new SingleConnectionDataSource(url, RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE, true);
		try {
			var acotado = JdbcClient.create(propia);
			acotado.sql("SET lock_timeout = '500ms'").update();
			for (var traba : List.of("SELECT id FROM gestion_patin.familia WHERE id='" + familia + "' FOR UPDATE",
					"SELECT id FROM gestion_patin.deportista WHERE id='" + caso.deportista() + "' FOR NO KEY UPDATE")) {
				try (var c = fuente(url, PostgresDescartable.usuario(), PostgresDescartable.clave()).getConnection();
						var s = c.createStatement()) {
					c.setAutoCommit(false);
					s.executeQuery(traba);
					assertThatThrownBy(() -> resolver(acotado, escuela, admin, caso.solicitud(), 0, 0L, "APROBAR", null, null))
							.isInstanceOfSatisfying(DataAccessException.class, e ->
									assertThat(((SQLException) e.getMostSpecificCause()).getSQLState()).isEqualTo("55P03"));
					c.rollback();
				}
			}
		} finally {
			propia.destroy();
		}
		assertThat(ficha(caso.deportista())).endsWith("|0");
	}

	private void c3YC4ConservanSuAuditoria(List<UUID> previas) {
		var c3 = previas.get(0);
		var c4 = previas.get(1);
		assertThat(dedicado.sql("""
				SELECT gestion_patin.resolver_solicitud_deportista_admin(:e,:u,:id,0,'OBSERVADA','DATOS_INCOMPLETOS','Revisar.',NULL)
				""").param("e", escuela).param("u", admin).param("id", c3).query(Boolean.class).single()).isTrue();
		assertThat(dedicado.sql("""
				SELECT codigo FROM gestion_patin.c4_resolver_solicitud_admin(:e,:u,:id,0,'RECHAZAR','CONTACTE_AL_CLUB',NULL)
				""").param("e", escuela).param("u", admin).param("id", c4).query(String.class).single()).isEqualTo("OK");
		assertThat(auditoria(c3)).containsExactly(
				"SOLICITUD_DEPORTISTA_OBSERVADA|SOLICITUD_FAMILIAR|{\"motivoCodigo\": \"DATOS_INCOMPLETOS\"}");
		assertThat(auditoria(c4)).containsExactly(
				"SOLICITUD_RESPONSABILIDAD_RECHAZADA|SOLICITUD_FAMILIAR|{\"motivoCodigo\": \"CONTACTE_AL_CLUB\"}");
		// C3 and C4 envelopes are invisible to the correction resolver.
		for (var id : previas) {
			assertThat(resolver(dedicado, escuela, admin, id, 1, null, "RECHAZAR", "CONTACTE_AL_CLUB", null).codigo())
					.isEqualTo("SOLICITUD_NO_ENCONTRADA");
		}
	}

	private Caso caso(String tipo, String propuesta) {
		var deportista = f.deportista(escuela, Integer.toString(secuencia++), "Persona", "Persona");
		f.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		var solicitud = runtime.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,:t,CAST(:p AS jsonb),:k,repeat('a',64),100,1000,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("d", deportista).param("t", tipo)
				.param("p", propuesta).param("k", UUID.randomUUID()).query(UUID.class).single();
		return new Caso(deportista, solicitud);
	}

	private Resolucion aprobar(Caso caso, long version, long versionDeportista) {
		return resolver(dedicado, escuela, admin, caso.solicitud(), version, versionDeportista, "APROBAR", null, null);
	}

	private static Resolucion resolver(JdbcClient c, UUID escuela, UUID admin, UUID solicitud, long version,
			Long versionDeportista, String accion, String codigo, String detalle) {
		return c.sql("""
				SELECT codigo, estado, version, campos::text AS campos, documentos
				FROM gestion_patin.c5_resolver_solicitud_admin(:e,:u,:s,:v,:vd,:a,:c,:d)
				""").param("e", escuela).param("u", admin).param("s", solicitud).param("v", version)
				.param("vd", versionDeportista, Types.BIGINT).param("a", accion).param("c", codigo, Types.VARCHAR)
				.param("d", detalle, Types.VARCHAR)
				.query((r, n) -> new Resolucion(r.getString("codigo"), r.getString("estado"), r.getLong("version"),
						r.getString("campos"), r.getInt("documentos")))
				.single();
	}

	private UUID documento(UUID deportista, String tipo, String estado, boolean vigente) {
		var id = UUID.randomUUID();
		datos.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,deportista_id,tipo,nombre_original,storage_key,mime_type,
				    tamanio_bytes,estado,motivo_observacion,vigente,cargado_por,revisado_por,revisado_en)
				VALUES (:id,:e,:d,:t,'sintetico.pdf',:k,'application/pdf',1,:s,CASE WHEN :s='OBSERVADO' THEN 'Revisar' END,:v,:u,
				    CASE WHEN :s <> 'CARGADO' THEN CAST(:a AS uuid) END,
				    CASE WHEN :s <> 'CARGADO' THEN CAST('2026-01-02T03:04:05Z' AS timestamptz) END)
				""").param("id", id).param("e", escuela).param("d", deportista).param("t", tipo).param("k", id.toString())
				.param("s", estado).param("v", vigente).param("u", cuenta).param("a", admin).update();
		return id;
	}

	private String documentoEstado(UUID id) {
		return datos.sql("""
				SELECT estado || '|' || coalesce(revisado_por::text,'') || '|' || coalesce(revisado_en::text,'') || '|' || version
				FROM gestion_patin.documento WHERE id=:id
				""").param("id", id).query(String.class).single();
	}

	private String archivo(UUID id) {
		return datos.sql("""
				SELECT concat_ws('|', nombre_original, storage_bucket, storage_key, serie_id, vigente, cargado_por)
				FROM gestion_patin.documento WHERE id=:id
				""").param("id", id).query(String.class).single();
	}

	private String filas(UUID... ids) {
		return datos.sql("""
				SELECT string_agg(to_jsonb(d)::text, E'\\n' ORDER BY d.id) FROM gestion_patin.documento d WHERE d.id IN (:ids)
				""").param("ids", List.of(ids)).query(String.class).single();
	}

	private String ficha(UUID deportista) {
		return datos.sql("""
				SELECT concat_ws('|', nombre, apellido, dni, coalesce(cuil,''), coalesce(fecha_nacimiento::text,''), version)
				FROM gestion_patin.deportista WHERE id=:d
				""").param("d", deportista).query(String.class).single();
	}

	private List<String> auditoria(UUID recurso) {
		return datos.sql("""
				SELECT concat_ws('|', accion, recurso_tipo, detalle) FROM gestion_patin.auditoria
				WHERE recurso_id=:id ORDER BY id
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
