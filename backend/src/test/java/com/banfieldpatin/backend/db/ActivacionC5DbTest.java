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

		usarConLosRolesReales("", "30300001");
		comprobarDenegaciones();

		// Repeating the C5 scripts neither fails nor changes the effective grants.
		var runtimeFinal = permisos(RUNTIME);
		var resolucionFinal = permisos(RolResolucionPrueba.ROL);
		conceder("c5", "c5-resolucion", "c5-adultos", "c5-adultos-resolucion");
		assertThat(permisos(RUNTIME)).isEqualTo(runtimeFinal);
		assertThat(permisos(RolResolucionPrueba.ROL)).isEqualTo(resolucionFinal);

		aplicarV30SobreDatosExistentes(flyway, runtimeFinal, resolucionFinal);
	}

	/** C5-5: V30 on a database that already holds identity data and DNI copies in every state, needing no new grant. */
	private void aplicarV30SobreDatosExistentes(FluentConfiguration flyway, Set<String> runtimeFinal, Set<String> resolucionFinal)
			throws Exception {
		var f = new DatosDb(datos);
		var escuela = f.escuela("c5-v30");
		var familia = f.familia(escuela, "Sintética", true);
		var cuenta = f.usuarioFamilia(escuela, familia, "c5v30@familia.invalid");
		var admin = f.admin(escuela, "c5v30@admin.invalid", true);
		var temporada = f.temporada(escuela, 2026, false);
		var a = f.deportista(escuela, "30400001", "Persona", "Sintética");
		var b = f.deportista(escuela, "30400002", "Control", "Aprobada");
		var t = f.tutor(escuela, familia, "Adulta", "Sintética");
		var u = f.tutor(escuela, familia, "Control", "Aprobada");
		var documentos = new java.util.LinkedHashMap<String, UUID>();
		documentos.put("a-frente-cargado", documento(escuela, a, null, "DNI_DEPORTISTA_FRENTE", "CARGADO", true, cuenta, admin, null));
		documentos.put("a-dorso-observado", documento(escuela, a, null, "DNI_DEPORTISTA_DORSO", "OBSERVADO", true, cuenta, admin, null));
		documentos.put("a-frente-historico", documento(escuela, a, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", false, cuenta, admin, null));
		documentos.put("a-apto", documento(escuela, a, null, "APTO_FISICO", "CARGADO", true, cuenta, admin, temporada));
		documentos.put("b-frente-aprobado", documento(escuela, b, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", true, cuenta, admin, null));
		documentos.put("b-dorso-cargado", documento(escuela, b, null, "DNI_DEPORTISTA_DORSO", "CARGADO", true, cuenta, admin, null));
		documentos.put("t-frente-cargado", documento(escuela, null, t, "DNI_TUTOR_FRENTE", "CARGADO", true, cuenta, admin, null));
		documentos.put("t-dorso-observado", documento(escuela, null, t, "DNI_TUTOR_DORSO", "OBSERVADO", true, cuenta, admin, null));
		documentos.put("t-frente-historico", documento(escuela, null, t, "DNI_TUTOR_FRENTE", "APROBADO", false, cuenta, admin, null));
		documentos.put("u-frente-aprobado", documento(escuela, null, u, "DNI_TUTOR_FRENTE", "APROBADO", true, cuenta, admin, null));
		documentos.put("u-dorso-cargado", documento(escuela, null, u, "DNI_TUTOR_DORSO", "CARGADO", true, cuenta, admin, null));
		datos.sql("""
				INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
				VALUES (:e, :u, 'DOCUMENTO_DNI_DEVUELTO_A_REVISION', 'DOCUMENTO', :d, '{}'::jsonb)
				""").param("e", escuela).param("u", admin).param("d", documentos.get("a-frente-historico")).update();
		var tablas = new String[] { "deportista", "tutor", "documento", "auditoria", "solicitud_familiar",
				"solicitud_correccion", "solicitud_correccion_adulto" };
		var antes = foto(tablas);
		assertThat(antes).contains("OBSERVADO", "APROBADO", "CARGADO", "APTO_FISICO");

		migrar(flyway, "30");
		flyway.load().validate();

		// The migration itself changes no row, and the existing logins keep exactly the grants they had.
		assertThat(foto(tablas)).isEqualTo(antes);
		assertThat(permisos(RUNTIME)).isEqualTo(runtimeFinal);
		assertThat(permisos(RolResolucionPrueba.ROL)).isEqualTo(resolucionFinal);
		noPuedeEjecutar(RUNTIME, "versionar_dni_por_cambio_de_identidad()");
		noPuedeEjecutar(RolResolucionPrueba.ROL, "versionar_dni_por_cambio_de_identidad()");
		usarConLosRolesReales("-v30", "30400003");

		// An effective identity change through the runtime login versions only the current copies that are not APROBADO.
		var base = versiones(documentos);
		runtime.sql("UPDATE gestion_patin.deportista SET nombre='Cambiada' WHERE id=:id").param("id", a).update();
		var tras = versiones(documentos);
		assertThat(tras.get("a-frente-cargado")).isEqualTo(base.get("a-frente-cargado") + 1);
		assertThat(tras.get("a-dorso-observado")).isEqualTo(base.get("a-dorso-observado") + 1);
		for (String intacto : List.of("a-frente-historico", "a-apto", "b-frente-aprobado", "b-dorso-cargado", "t-frente-cargado",
				"t-dorso-observado", "t-frente-historico", "u-frente-aprobado", "u-dorso-cargado")) {
			assertThat(tras.get(intacto)).as(intacto).isEqualTo(base.get(intacto));
		}
		assertThat(estados(documentos)).containsEntry("a-frente-cargado", "CARGADO").containsEntry("a-dorso-observado", "OBSERVADO");

		// A no-op update, or one of a column that is not identity, changes nothing.
		var antesNoOp = foto("documento");
		runtime.sql("UPDATE gestion_patin.deportista SET nombre=nombre, dni=dni WHERE id=:id").param("id", a).update();
		runtime.sql("UPDATE gestion_patin.deportista SET localidad='Banfield' WHERE id=:id").param("id", a).update();
		assertThat(foto("documento")).isEqualTo(antesNoOp);

		// The same for an adult, whose identity is name, surname and DNI.
		var antesAdulto = versiones(documentos);
		runtime.sql("UPDATE gestion_patin.tutor SET apellido='Cambiado' WHERE id=:id").param("id", t).update();
		var trasAdulto = versiones(documentos);
		assertThat(trasAdulto.get("t-frente-cargado")).isEqualTo(antesAdulto.get("t-frente-cargado") + 1);
		assertThat(trasAdulto.get("t-dorso-observado")).isEqualTo(antesAdulto.get("t-dorso-observado") + 1);
		for (String intacto : List.of("t-frente-historico", "u-frente-aprobado", "u-dorso-cargado", "a-frente-cargado",
				"a-dorso-observado", "b-frente-aprobado", "a-apto")) {
			assertThat(trasAdulto.get(intacto)).as(intacto).isEqualTo(antesAdulto.get(intacto));
		}
		var antesNoOpAdulto = foto("documento");
		runtime.sql("UPDATE gestion_patin.tutor SET nombre=nombre, apellido=apellido, dni=dni WHERE id=:id").param("id", t).update();
		assertThat(foto("documento")).isEqualTo(antesNoOpAdulto);
	}

	private UUID documento(UUID escuela, UUID deportista, UUID tutor, String tipo, String estado, boolean vigente, UUID cuenta,
			UUID admin, UUID temporada) {
		var id = UUID.randomUUID();
		boolean apto = temporada != null;
		datos.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,deportista_id,tutor_id,temporada_id,tipo,nombre_original,
				    storage_key,mime_type,tamanio_bytes,estado,motivo_observacion,vigente,cargado_por,revisado_por,revisado_en,
				    fecha_emision,medico_nombre,medico_matricula)
				VALUES (:id,:e,CAST(:d AS uuid),CAST(:t AS uuid),CAST(:tp AS uuid),:tipo,'sintetico.pdf',:k,'application/pdf',1,
				    :s,CASE WHEN :s='OBSERVADO' THEN 'Revisar' END,:v,:u,
				    CASE WHEN :s <> 'CARGADO' THEN CAST(:a AS uuid) END,CASE WHEN :s <> 'CARGADO' THEN now() END,
				    CASE WHEN :apto THEN DATE '2026-01-15' END,CASE WHEN :apto THEN 'Medica Sintetica' END,
				    CASE WHEN :apto THEN 'MP 1' END)
				""").param("id", id).param("e", escuela).param("d", deportista == null ? null : deportista.toString())
				.param("t", tutor == null ? null : tutor.toString()).param("tp", apto ? temporada.toString() : null)
				.param("tipo", tipo).param("k", id.toString()).param("s", estado).param("v", vigente).param("u", cuenta)
				.param("a", admin).param("apto", apto).update();
		return id;
	}

	private java.util.Map<String, Long> versiones(java.util.Map<String, UUID> documentos) {
		var r = new java.util.LinkedHashMap<String, Long>();
		documentos.forEach((n, id) -> r.put(n, datos.sql("SELECT version FROM gestion_patin.documento WHERE id=:id")
				.param("id", id).query(Long.class).single()));
		return r;
	}

	private java.util.Map<String, String> estados(java.util.Map<String, UUID> documentos) {
		var r = new java.util.LinkedHashMap<String, String>();
		documentos.forEach((n, id) -> r.put(n, datos.sql("SELECT estado FROM gestion_patin.documento WHERE id=:id")
				.param("id", id).query(String.class).single()));
		return r;
	}

	private String foto(String... tablas) {
		var texto = new StringBuilder();
		for (String tabla : tablas) {
			texto.append(datos.sql("SELECT coalesce(string_agg(row_to_json(t)::text, E'\\n' ORDER BY row_to_json(t)::text), '') "
					+ "FROM gestion_patin." + tabla + " t").query(String.class).single()).append('\n');
		}
		return texto.toString();
	}

	private void usarConLosRolesReales(String sufijo, String dni) {
		var f = new DatosDb(datos);
		var escuela = f.escuela("c5-activacion" + sufijo);
		var familia = f.familia(escuela, "Sintética", true);
		var cuenta = f.usuarioFamilia(escuela, familia, "c5act" + sufijo + "@familia.invalid");
		var admin = f.admin(escuela, "c5act" + sufijo + "@admin.invalid", true);
		var deportista = f.deportista(escuela, dni, "Persona", "Sintética");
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
		assertThat(runtime.sql("SELECT count(*) FROM gestion_patin.solicitud_correccion WHERE escuela_id=:e")
				.param("e", escuela).query(Long.class).single())
				.isEqualTo(2);
		assertThat(runtime.sql("SELECT apellido FROM gestion_patin.solicitud_correccion_adulto WHERE escuela_id=:e")
				.param("e", escuela).query(String.class).single())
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
