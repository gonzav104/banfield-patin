package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;

/**
 * V38 con los roles reales: el runtime abre y transiciona la presentación del apto solo con {@code autorizar-runtime-u22-4.sql};
 * la base exige empadronamiento confirmado, deportista activo y apto vigente y aprobado, fija la foto del apto, presenta solo lo
 * preparado, y nadie modifica ni borra la presentación o su historial.
 */
@Tag("db")
class V38PresentacionAptoDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";

	@Test
	void runtimePresentaSoloPorLaViaAutorizadaYLaBaseExigeLasCondiciones() throws Exception {
		String bd = PostgresDescartable.crearBase("u22v38");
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
		flyway.target("37").load().migrate();
		conceder(url, "c1", "u22-1", "u22-3", "u22-7a");
		assertThat(flyway.target("38").load().migrate().migrationsExecuted).isEqualTo(1);
		flyway.load().validate();

		int anio = LocalDate.now(ReglaVigenciaApto.ZONA).getYear();
		var owner = JdbcClient.create(superusuario);
		var datos = new DatosDb(owner);
		var escuela = datos.escuela("u22-v38");
		var admin = datos.admin(escuela, "u22-v38@admin.invalid", true);
		var cuenta = datos.usuarioFamilia(escuela, datos.familia(escuela, "Sintética", true), "u22-v38@familia.invalid");
		var dep = datos.deportista(escuela, "20593801", "Persona", "Sintética");
		var sinEmpadronar = datos.deportista(escuela, "20593802", "Otra", "Sintética");
		var temporada = datos.temporada(escuela, anio, true);
		var pasada = datos.temporada(escuela, anio - 1, false);
		empadronar(owner, datos, escuela, dep, temporada, admin);
		empadronar(owner, datos, escuela, dep, pasada, admin);
		var cargado = apto(owner, escuela, dep, temporada, admin, false);
		var runtime = JdbcClient.create(fuente(url, RUNTIME, CLAVE));

		assertThatThrownBy(() -> abrir(runtime, escuela, dep, temporada, admin)).satisfies(e -> denegado((Throwable) e));
		conceder(url, "u22-4");

		assertThatThrownBy(() -> abrir(runtime, escuela, dep, temporada, cuenta)).hasMessageContaining("U22_ACTOR_NO_ADMIN");
		assertThatThrownBy(() -> abrir(runtime, escuela, sinEmpadronar, temporada, admin))
				.hasMessageContaining("U22_APTO_SIN_EMPADRONAMIENTO");
		var id = abrir(runtime, escuela, dep, temporada, admin);
		assertThat(fila(runtime, id)).isEqualTo("PENDIENTE:0");

		// Marcar listo exige un apto vigente y aprobado del mismo deportista y temporada; un DNI o un apto cargado no alcanzan.
		var dni = owner.sql("""
				INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
				    tamanio_bytes, estado, cargado_por)
				VALUES (:e, :d, 'DNI_DEPORTISTA_FRENTE', 'dni.pdf', :k, 'application/pdf', 100, 'CARGADO', :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("k", UUID.randomUUID().toString()).param("a", admin)
				.query(UUID.class).single();
		// Un apto aprobado de otro deportista (misma temporada) tampoco alcanza.
		var ajeno = apto(owner, escuela, sinEmpadronar, temporada, admin, true);
		for (UUID documento : new UUID[] {null, cargado, dni, ajeno}) {
			assertThatThrownBy(() -> cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 1, admin, documento))
					.hasMessageContaining("U22_APTO_NO_VIGENTE_APROBADO");
		}
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 1, admin, cargado)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		owner.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", cargado).update();
		var aprobado = apto(owner, escuela, dep, temporada, admin, true);
		assertThatThrownBy(() -> cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 2, admin, aprobado))
				.hasMessageContaining("U22_VERSION_INVALIDA");
		cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 1, admin, aprobado);
		assertThat(runtime.sql("SELECT medico_nombre || '|' || medico_matricula || '|' || fecha_emision FROM gestion_patin.apto_fisico WHERE id = :id")
				.param("id", id).query(String.class).single()).isEqualTo("Médica Sintética|12345|" + anio + "-01-01");

		// Se presenta exactamente lo preparado; luego es terminal.
		owner.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", aprobado).update();
		var otro = apto(owner, escuela, dep, temporada, admin, true);
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 2, admin, otro)).hasMessageContaining("U22_APTO_DISTINTO_DEL_PREPARADO");
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 2, admin, aprobado)).hasMessageContaining("U22_APTO_NO_VIGENTE_APROBADO");
		cambiar(runtime, id, "PENDIENTE", 2, admin, null);
		cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 3, admin, otro);
		// Corregido en el mismo documento después de prepararlo y vuelto a aprobar: no se presenta con la foto vieja.
		corregirYAprobar(owner, otro, admin);
		assertThatThrownBy(() -> cambiar(runtime, id, "PRESENTADO", 4, admin, otro)).hasMessageContaining("U22_APTO_DISTINTO_DEL_PREPARADO");
		cambiar(runtime, id, "PENDIENTE", 4, admin, null);
		cambiar(runtime, id, "LISTO_PARA_PRESENTAR", 5, admin, otro);
		cambiar(runtime, id, "PRESENTADO", 6, admin, otro);
		assertThat(runtime.sql("SELECT medico_matricula FROM gestion_patin.apto_fisico WHERE id = :id").param("id", id)
				.query(String.class).single()).isEqualTo("99999");
		assertThat(runtime.sql("SELECT presentado_por = actualizado_por AND fecha_presentacion IS NOT NULL FROM gestion_patin.apto_fisico WHERE id = :id")
				.param("id", id).query(Boolean.class).single()).isTrue();
		for (String destino : List.of("PENDIENTE", "LISTO_PARA_PRESENTAR", "PRESENTADO")) {
			assertThatThrownBy(() -> cambiar(runtime, id, destino, 7, admin, otro)).hasMessageContaining("U22_TRANSICION_INVALIDA");
		}
		owner.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", otro).update();
		assertThat(fila(runtime, id)).isEqualTo("PRESENTADO:6");

		// Un apto de una temporada ya terminada está vencido aunque esté aprobado; un deportista inactivo no se presenta.
		var idPasada = abrir(runtime, escuela, dep, pasada, admin);
		var vencido = apto(owner, escuela, dep, pasada, admin, true);
		assertThatThrownBy(() -> cambiar(runtime, idPasada, "LISTO_PARA_PRESENTAR", 1, admin, vencido))
				.hasMessageContaining("U22_APTO_NO_VIGENTE_APROBADO");
		datos.desactivarDeportista(dep);
		assertThatThrownBy(() -> cambiar(runtime, idPasada, "LISTO_PARA_PRESENTAR", 1, admin, vencido))
				.hasMessageContaining("U22_APTO_DEPORTISTA_INACTIVO");

		// El runtime no escribe la foto, las fechas ni el historial, ni borra; el propietario tampoco borra ni reescribe.
		for (String sql : List.of("UPDATE gestion_patin.apto_fisico SET medico_nombre = 'x'",
				"UPDATE gestion_patin.apto_fisico SET fecha_presentacion = now()",
				"UPDATE gestion_patin.apto_fisico SET documento_version = 0",
				"UPDATE gestion_patin.apto_fisico SET presentado_por = actualizado_por",
				"INSERT INTO gestion_patin.apto_fisico_historial (escuela_id, apto_fisico_id, estado_nuevo, actor_id) "
						+ "SELECT escuela_id, apto_fisico_id, 'PRESENTADO', actor_id FROM gestion_patin.apto_fisico_historial",
				"UPDATE gestion_patin.apto_fisico_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.apto_fisico_historial", "DELETE FROM gestion_patin.apto_fisico",
				"TRUNCATE gestion_patin.apto_fisico")) {
			assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(e -> denegado((Throwable) e));
		}
		for (String sql : List.of("UPDATE gestion_patin.apto_fisico_historial SET observacion = 'x'",
				"DELETE FROM gestion_patin.apto_fisico_historial", "DELETE FROM gestion_patin.apto_fisico",
				"TRUNCATE gestion_patin.apto_fisico CASCADE")) {
			assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("U22_HISTORIAL_INMUTABLE");
		}
		assertThat(runtime.sql("""
				SELECT coalesce(estado_anterior, '-') || '>' || estado_nuevo || ':' || (documento_id IS NOT NULL)
				FROM gestion_patin.apto_fisico_historial WHERE apto_fisico_id = :id ORDER BY secuencia
				""").param("id", id).query(String.class).list()).containsExactly("->PENDIENTE:false",
						"PENDIENTE>LISTO_PARA_PRESENTAR:true", "LISTO_PARA_PRESENTAR>PENDIENTE:false",
						"PENDIENTE>LISTO_PARA_PRESENTAR:true", "LISTO_PARA_PRESENTAR>PENDIENTE:false",
						"PENDIENTE>LISTO_PARA_PRESENTAR:true", "LISTO_PARA_PRESENTAR>PRESENTADO:true");
		// Ninguna fila con estados médicos de V1.
		assertThatThrownBy(() -> owner.sql("""
				INSERT INTO gestion_patin.apto_fisico (escuela_id, deportista_id, temporada_id, estado, actualizado_por)
				VALUES (:e, :d, :t, 'APROBADO', :a)
				""").param("e", escuela).param("d", sinEmpadronar).param("t", temporada).param("a", admin).update())
				.hasMessageContaining("U22_ALTA_INVALIDA");
	}

	private static void empadronar(JdbcClient owner, DatosDb datos, UUID escuela, UUID dep, UUID temporada, UUID admin) {
		datos.licenciaVigente(escuela, dep, temporada, "FEDERATIVA", admin);
		UUID id = owner.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("t", temporada).param("a", admin).query(UUID.class).single();
		int version = 1;
		for (String estado : new String[] {"LISTO_PARA_PRESENTAR", "PRESENTADO", "EMPADRONADO"}) {
			owner.sql("UPDATE gestion_patin.empadronamiento SET estado = :s, version = :v, actualizado_por = :a WHERE id = :id")
					.param("s", estado).param("v", version++).param("a", admin).param("id", id).update();
		}
	}

	private static UUID apto(JdbcClient owner, UUID escuela, UUID dep, UUID temporada, UUID admin, boolean aprobar) {
		int anio = owner.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :t").param("t", temporada).query(Integer.class).single();
		UUID id = owner.sql("""
				INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
				    tamanio_bytes, estado, cargado_por, temporada_id, fecha_emision, medico_nombre, medico_matricula)
				VALUES (:e, :d, 'APTO_FISICO', 'apto.pdf', :k, 'application/pdf', 100, 'CARGADO', :a, :t, CAST(:f AS date),
				        'Médica Sintética', '12345')
				RETURNING id
				""").param("e", escuela).param("d", dep).param("k", UUID.randomUUID().toString()).param("a", admin)
				.param("t", temporada).param("f", anio + "-01-01").query(UUID.class).single();
		if (aprobar) {
			owner.sql("UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), version = version + 1 WHERE id = :id")
					.param("a", admin).param("id", id).update();
		}
		return id;
	}

	/** Corrección en el mismo documento como la hace U21 (vuelve a CARGADO y sube la versión) y nueva aprobación. */
	private static void corregirYAprobar(JdbcClient owner, UUID documento, UUID admin) {
		owner.sql("""
				UPDATE gestion_patin.documento SET medico_matricula = '99999', estado = 'CARGADO', motivo_observacion = NULL,
				    revisado_por = NULL, revisado_en = NULL, version = version + 1 WHERE id = :id
				""").param("id", documento).update();
		owner.sql("UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), version = version + 1 WHERE id = :id")
				.param("a", admin).param("id", documento).update();
	}

	private static UUID abrir(JdbcClient runtime, UUID escuela, UUID dep, UUID temporada, UUID actor) {
		return runtime.sql("""
				INSERT INTO gestion_patin.apto_fisico (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a) RETURNING id
				""").param("e", escuela).param("d", dep).param("t", temporada).param("a", actor).query(UUID.class).single();
	}

	private static void cambiar(JdbcClient runtime, UUID id, String estado, long version, UUID actor, UUID documento) {
		runtime.sql("""
				UPDATE gestion_patin.apto_fisico SET estado = :s, version = :v, actualizado_por = :a, documento_id = :doc
				WHERE id = :id
				""").param("s", estado).param("v", version).param("a", actor).param("doc", documento).param("id", id).update();
	}

	private static String fila(JdbcClient runtime, UUID id) {
		return runtime.sql("SELECT estado || ':' || version FROM gestion_patin.apto_fisico WHERE id = :id")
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
