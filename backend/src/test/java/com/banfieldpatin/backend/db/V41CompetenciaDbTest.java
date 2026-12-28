package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/**
 * V41 con los roles reales (propietario, migrador y runtime) en una base propia: el runtime escribe competencias e
 * inscripciones solo con {@code autorizar-runtime-f6.sql}, los historiales los escriben triggers y son inmutables, el
 * límite se compara en hora de Argentina y una competencia cerrada, finalizada o cancelada fija su listado.
 */
@Tag("db")
class V41CompetenciaDbTest {
	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	static final String RUNTIME = "banfield_runtime";
	static final String CLAVE = "solo-en-testcontainers";

	/** Escenario: una escuela con ADMIN, cuenta familiar, dos deportistas y una temporada. */
	record Escenario(UUID escuela, UUID admin, UUID inactivo, UUID cuenta, UUID dep, UUID otro, UUID temporada) {
	}

	/**
	 * Temporada de la base de estas pruebas. Es lejana a propósito: la base compara el límite de confirmación con su propio
	 * reloj, así que con un año cercano las pruebas dejarían de pasar al llegar esa fecha.
	 */
	static final int ANIO = 2090;

	@FunctionalInterface
	interface Prueba {
		void ejecutar(String url, JdbcClient owner, JdbcClient runtime, Escenario e) throws Exception;
	}

	@Test
	void elLimiteSeComparaEnHoraDeArgentinaSeaCualSeaLaZonaDeLaSesion() throws Exception {
		enBase((url, owner, runtime, e) -> {
			for (String zona : List.of("UTC", "Asia/Tokyo", "Pacific/Honolulu")) {
				try (var c = fuente(url, RUNTIME, CLAVE).getConnection(); var s = c.createStatement()) {
					s.execute("SET TIME ZONE '" + zona + "'");
					String alta = "INSERT INTO gestion_patin.competencia (escuela_id, temporada_id, nombre, tipo, lugar, fecha, "
							+ "fecha_limite_confirmacion, creado_por, actualizado_por) VALUES ('" + e.escuela() + "', '"
							+ e.temporada() + "', 'Copa', 'APM', 'San Pedro', '" + ANIO + "-05-10', '%s', '" + e.admin() + "', '" + e.admin()
							+ "')";
					// 23:59:59 del día de la carrera en Argentina (ya es 11 de mayo en UTC): se admite.
					s.execute(alta.formatted(ANIO + "-05-11T02:59:59Z"));
					// 00:00 del día siguiente en Argentina: se rechaza aunque en otras zonas todavía sea el 10.
					assertThatThrownBy(() -> s.execute(alta.formatted(ANIO + "-05-11T03:00:00Z"))).as(zona)
							.hasMessageContaining("ck_competencia_limite");
				}
			}
		});
	}

	@Test
	void elRuntimeEscribeSoloConLaConcesionYElHistorialRegistraCadaCambio() throws Exception {
		enBase(false, (url, owner, runtime, e) -> {
			assertThatThrownBy(() -> crear(runtime, e, e.admin())).satisfies(x -> denegado((Throwable) x));
			conceder(url, "f6");
			for (UUID actor : List.of(e.cuenta(), e.inactivo())) {
				assertThatThrownBy(() -> crear(runtime, e, actor)).hasMessageContaining("F6_ACTOR_NO_ADMIN");
			}
			var id = crear(runtime, e, e.admin());
			editar(runtime, id, "nombre = 'Copa Ciudad', fecha_limite_confirmacion = '" + ANIO + "-05-09T12:00:00Z'", 1, e.admin());

			assertThat(historial(runtime, id)).containsExactly("0 estado: - > BORRADOR", "1 nombre: Copa > Copa Ciudad",
					"1 fecha_limite_confirmacion: %1$d-05-09T20:00:00.000000Z > %1$d-05-09T12:00:00.000000Z".formatted(ANIO));
			assertThatThrownBy(() -> editar(runtime, id, "nombre = 'x'", 3, e.admin())).hasMessageContaining("F6_VERSION_INVALIDA");
			assertThatThrownBy(() -> editar(runtime, id, "estado = 'CERRADA'", 2, e.admin()))
					.hasMessageContaining("F6_TRANSICION_INVALIDA");
			assertThatThrownBy(() -> editar(runtime, id, "estado = 'ABIERTA', nombre = 'x'", 2, e.admin()))
					.hasMessageContaining("F6_TRANSICION_INVALIDA");
			assertThatThrownBy(() -> editar(runtime, id, "estado = 'ABIERTA'", 2, e.admin()))
					.hasMessageContaining("F6_SIN_CONVOCADOS");
			assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.competencia SET creado_en = now(), version = 2 WHERE id = :id")
					.param("id", id).update()).hasMessageContaining("F6_IDENTIDAD_INMUTABLE");

			for (String sql : List.of("DELETE FROM gestion_patin.competencia", "DELETE FROM gestion_patin.inscripcion_competencia",
					"DELETE FROM gestion_patin.competencia_historial", "TRUNCATE gestion_patin.competencia_historial",
					"UPDATE gestion_patin.competencia_historial SET motivo = 'x'",
					"UPDATE gestion_patin.inscripcion_competencia_historial SET observacion = 'x'",
					"UPDATE gestion_patin.competencia SET publicada_en = now()",
					"UPDATE gestion_patin.inscripcion_competencia SET fecha_respuesta = now()",
					"UPDATE gestion_patin.inscripcion_competencia SET desconvocada_publicada = true",
					"INSERT INTO gestion_patin.competencia_historial (escuela_id, competencia_id, campo, actor_id, version) "
							+ "SELECT escuela_id, competencia_id, campo, actor_id, version FROM gestion_patin.competencia_historial")) {
				assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).satisfies(x -> denegado((Throwable) x));
			}
			for (String sql : List.of("UPDATE gestion_patin.competencia_historial SET motivo = 'x'",
					"DELETE FROM gestion_patin.competencia_historial", "DELETE FROM gestion_patin.competencia",
					"TRUNCATE gestion_patin.competencia CASCADE")) {
				assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasMessageContaining("F6_HISTORIAL_INMUTABLE");
			}
		});
	}

	@Test
	void convocatoriaRespuestaYDesconvocatoriaQuedanEnElHistorialYElListadoCerradoNoCambia() throws Exception {
		enBase((url, owner, runtime, e) -> {
			var id = crear(runtime, e, e.admin());
			var insc = convocar(runtime, e, id, e.dep());
			var segunda = convocar(runtime, e, id, e.otro());
			assertThatThrownBy(() -> convocar(runtime, e, id, e.dep()))
					.hasMessageContaining("uq_inscripcion_competencia_deportista");
			// En borrador no hay respuestas y se desconvoca sin motivo.
			assertThatThrownBy(() -> responder(runtime, insc, "PARTICIPA", 1, e.admin(), "Por teléfono"))
					.hasMessageContaining("F6_RESPUESTA_NO_PERMITIDA");
			desconvocar(runtime, segunda, 1, e.admin(), null);
			editar(runtime, id, "estado = 'ABIERTA'", 1, e.admin());
			assertThat(runtime.sql("SELECT publicada_en IS NOT NULL FROM gestion_patin.competencia WHERE id = :id")
					.param("id", id).query(Boolean.class).single()).isTrue();
			assertThatThrownBy(() -> editar(runtime, id, "tipo = 'NACIONAL'", 2, e.admin()))
					.hasMessageContaining("F6_CAMPO_NO_EDITABLE");

			responder(runtime, insc, "PARTICIPA", 1, e.cuenta(), null);
			assertThatThrownBy(() -> responder(runtime, insc, "NO_PARTICIPA", 2, e.admin(), "  "))
					.hasMessageContaining("F6_OBSERVACION_REQUERIDA");
			assertThatThrownBy(() -> desconvocar(runtime, insc, 2, e.admin(), null))
					.hasMessageContaining("F6_MOTIVO_REQUERIDO");
			desconvocar(runtime, insc, 2, e.admin(), "Lesión");
			assertThatThrownBy(() -> responder(runtime, insc, "NO_PARTICIPA", 3, e.cuenta(), null))
					.hasMessageContaining("F6_RESPUESTA_NO_PERMITIDA");
			reconvocar(runtime, insc, 3, e.admin());
			assertThat(estado(runtime, insc)).isEqualTo("PARTICIPA:3");

			// Pasado el límite la familia no responde; ADMIN sí, con observación.
			editar(runtime, id, "fecha_limite_confirmacion = now() - interval '1 minute'", 2, e.admin());
			assertThatThrownBy(() -> responder(runtime, insc, "NO_PARTICIPA", 4, e.cuenta(), null))
					.hasMessageContaining("F6_FUERA_DE_PLAZO");
			responder(runtime, insc, "NO_PARTICIPA", 4, e.admin(), "Avisó tarde");

			assertThat(runtime.sql("""
					SELECT concat_ws(' ', tipo, coalesce(estado_anterior, '-'), estado_nuevo, coalesce(observacion, ''))
					FROM gestion_patin.inscripcion_competencia_historial WHERE inscripcion_id = :id ORDER BY secuencia
					""").param("id", insc).query(String.class).list()).containsExactly("CONVOCADA - SIN_RESPONDER ",
							"RESPUESTA SIN_RESPONDER PARTICIPA ", "DESCONVOCADA PARTICIPA PARTICIPA Lesión",
							"RECONVOCADA PARTICIPA PARTICIPA ", "RESPUESTA PARTICIPA NO_PARTICIPA Avisó tarde");

			// Un cierre sin confirmar bloquea las respuestas concurrentes: ninguna se cuela en el listado definitivo.
			try (var c = fuente(url, RUNTIME, CLAVE).getConnection(); var s = c.createStatement()) {
				c.setAutoCommit(false);
				s.execute("UPDATE gestion_patin.competencia SET estado = 'CERRADA', version = 3, actualizado_por = '" + e.admin()
						+ "' WHERE id = '" + id + "'");
				assertThatThrownBy(() -> {
					try (var otra = fuente(url, RUNTIME, CLAVE).getConnection(); var st = otra.createStatement()) {
						st.execute("SET lock_timeout = '500ms'");
						st.execute("UPDATE gestion_patin.inscripcion_competencia SET estado = 'PARTICIPA', version = 5, "
								+ "observaciones = 'x', actualizado_por = '" + e.admin() + "' WHERE id = '" + insc + "'");
					}
				}).isInstanceOf(SQLException.class).extracting(x -> ((SQLException) x).getSQLState()).isEqualTo("55P03");
				c.commit();
			}
			assertThatThrownBy(() -> responder(runtime, insc, "PARTICIPA", 5, e.admin(), "x"))
					.hasMessageContaining("F6_LISTADO_INMUTABLE");
			assertThatThrownBy(() -> desconvocar(runtime, insc, 5, e.admin(), "x")).hasMessageContaining("F6_LISTADO_INMUTABLE");
			assertThatThrownBy(() -> convocar(runtime, e, id, e.otro())).hasMessageContaining("F6_LISTADO_INMUTABLE");
			assertThatThrownBy(() -> editar(runtime, id, "nombre = 'x'", 4, e.admin())).hasMessageContaining("F6_CAMPO_NO_EDITABLE");
			editar(runtime, id, "estado = 'FINALIZADA'", 4, e.admin());
			assertThatThrownBy(() -> editar(runtime, id, "estado = 'CANCELADA', motivo_cancelacion = 'x'", 5, e.admin()))
					.hasMessageContaining("F6_TRANSICION_INVALIDA");
			assertThatThrownBy(() -> responder(runtime, insc, "PARTICIPA", 5, e.admin(), "x"))
					.hasMessageContaining("F6_LISTADO_INMUTABLE");

			// Cancelar exige motivo, que queda en el historial; después el listado tampoco cambia.
			var otraCompetencia = crear(runtime, e, e.admin());
			var otraInsc = convocar(runtime, e, otraCompetencia, e.dep());
			assertThatThrownBy(() -> editar(runtime, otraCompetencia, "estado = 'CANCELADA'", 1, e.admin()))
					.hasMessageContaining("ck_competencia_cancelacion_motivo");
			editar(runtime, otraCompetencia, "estado = 'CANCELADA', motivo_cancelacion = 'Lluvia'", 1, e.admin());
			assertThat(runtime.sql("""
					SELECT motivo FROM gestion_patin.competencia_historial
					WHERE competencia_id = :id AND campo = 'estado' AND valor_nuevo = 'CANCELADA'
					""").param("id", otraCompetencia).query(String.class).single()).isEqualTo("Lluvia");
			assertThatThrownBy(() -> desconvocar(runtime, otraInsc, 1, e.admin(), "x")).hasMessageContaining("F6_LISTADO_INMUTABLE");
			assertThatThrownBy(() -> owner.sql("DELETE FROM gestion_patin.inscripcion_competencia").update())
					.hasMessageContaining("F6_HISTORIAL_INMUTABLE");
		});
	}

	@Test
	void unaObservacionOUnMotivoAnterioresNoSeArrastranAOtroCambio() throws Exception {
		enBase((url, owner, runtime, e) -> {
			var id = crear(runtime, e, e.admin());
			var insc = convocar(runtime, e, id, e.dep());
			editar(runtime, id, "estado = 'ABIERTA'", 1, e.admin());

			// S4: cada respuesta de ADMIN trae su propia observación y la familia nunca hereda la de ADMIN.
			responder(runtime, insc, "NO_PARTICIPA", 1, e.admin(), "Nota interna");
			assertThatThrownBy(() -> inscripcion(runtime, "estado = 'PARTICIPA'", insc, 2, e.admin(), null))
					.hasMessageContaining("F6_OBSERVACION_REQUERIDA");
			inscripcion(runtime, "estado = 'PARTICIPA'", insc, 2, e.cuenta(), null);
			assertThat(runtime.sql("""
					SELECT observacion FROM gestion_patin.inscripcion_competencia_historial
					WHERE inscripcion_id = :id ORDER BY secuencia DESC LIMIT 1
					""").param("id", insc).query((rs, n) -> String.valueOf(rs.getString(1))).single()).isEqualTo("null");
			assertThat(runtime.sql("SELECT observaciones IS NULL FROM gestion_patin.inscripcion_competencia WHERE id = :id")
					.param("id", insc).query(Boolean.class).single()).isTrue();

			// S6: el motivo de un cambio no se repite en los siguientes.
			editar(runtime, id, "nombre = 'Copa Ciudad', motivo_cambio = 'Nombre corregido'", 2, e.admin());
			editar(runtime, id, "lugar = 'Baradero'", 3, e.admin());
			assertThat(runtime.sql("""
					SELECT campo || ':' || coalesce(motivo, '-') FROM gestion_patin.competencia_historial
					WHERE competencia_id = :id AND campo IN ('nombre', 'lugar') AND version > 1 ORDER BY secuencia
					""").param("id", id).query(String.class).list())
					.containsExactly("nombre:Nombre corregido", "lugar:-");
		});
	}

	/**
	 * El servicio real conectado como runtime: ejercita sus sentencias (incluido el bloqueo de fila) y la auditoría con los
	 * permisos efectivos, que la suite con superusuario no comprueba.
	 */
	@Test
	void elServicioCreaEditaYListaConElRolDeRuntime() throws Exception {
		enBase((url, owner, runtime, e) -> {
			var fuente = fuente(url, RUNTIME, CLAVE);
			var jdbc = JdbcClient.create(fuente);
			var transaccion = new TransactionTemplate(new DataSourceTransactionManager(fuente));
			var servicio = new CompetenciaAdminService(jdbc, new AuditoriaService(jdbc, JsonMapper.builder().build()),
					new CompetenciasPropiedades(true, Duration.ofSeconds(3)), Clock.systemUTC());
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			var fecha = LocalDate.of(ANIO, 5, 10);
			var limite = Instant.parse(ANIO + "-05-01T12:00:00Z");

			var creada = transaccion.execute(t -> servicio.crear(admin, new CompetenciaSolicitud(e.temporada(), "Copa",
					TipoCompetencia.APM, "San Pedro", fecha, limite, null), DatosSolicitud.NINGUNA));
			var editada = transaccion.execute(t -> servicio.actualizar(admin, creada.id(), new CompetenciaActualizacion(
					e.temporada(), "Copa Ciudad", TipoCompetencia.APM, "San Pedro", fecha, limite, "Detalle", 0L, null),
					DatosSolicitud.NINGUNA));

			assertThat(editada.version()).isEqualTo("1");
			assertThat(transaccion.execute(t -> servicio.listar(admin, e.temporada(), null, null, false, Pagina.pedir(0, 20))).contenido())
					.containsExactly(editada);
			assertThat(owner.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE recurso_id = :id")
					.param("id", creada.id()).query(Long.class).single()).isEqualTo(2);
		});
	}

	@Test
	void conFilasPreviasLaMigracionSeDetiene() throws Exception {
		String bd = PostgresDescartable.crearBase("f6previa");
		try {
			String url = PostgresDescartable.urlDeBase(bd);
			var superusuario = fuente(url, PostgresDescartable.usuario(), PostgresDescartable.clave());
			var config = Flyway.configure().dataSource(superusuario).schemas("gestion_patin").defaultSchema("gestion_patin");
			config.target("40").load().migrate();
			var owner = JdbcClient.create(superusuario);
			var datos = new DatosDb(owner);
			var escuela = datos.escuela("f6-previa");
			owner.sql("""
					INSERT INTO gestion_patin.competencia (escuela_id, temporada_id, nombre, tipo, lugar, fecha,
					    fecha_limite_confirmacion, creado_por)
					VALUES (:e, :t, 'Copa', 'APM', 'San Pedro', '2027-05-10', '2027-05-01T00:00:00Z', :a)
					""").param("e", escuela).param("t", datos.temporada(escuela, 2027, true))
					.param("a", datos.admin(escuela, "f6-previa@admin.invalid", true)).update();
			assertThatThrownBy(() -> config.target("41").load().migrate()).hasMessageContaining("V41: competencia");
		} finally {
			PostgresDescartable.eliminarBase(bd);
		}
	}

	static void enBase(Prueba prueba) throws Exception {
		enBase(true, prueba);
	}

	static void enBase(boolean concederF6, Prueba prueba) throws Exception {
		String bd = PostgresDescartable.crearBase("f6");
		try {
			String url = PostgresDescartable.urlDeBase(bd);
			var superusuario = fuente(url, PostgresDescartable.usuario(), PostgresDescartable.clave());
			try (var c = superusuario.getConnection(); var s = c.createStatement()) {
				s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
				s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
				s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
				s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
			}
			FluentConfiguration flyway = Flyway.configure().dataSource(url, MIGRADOR, CLAVE).initSql("SET ROLE " + OWNER)
					.schemas("gestion_patin").defaultSchema("gestion_patin").cleanDisabled(true);
			flyway.target("40").load().migrate();
			conceder(url, "c1");
			assertThat(flyway.target("41").load().migrate().migrationsExecuted).isEqualTo(1);
			assertThat(flyway.target("42").load().migrate().migrationsExecuted).isEqualTo(1);
			assertThat(flyway.target("43").load().migrate().migrationsExecuted).isEqualTo(1);
			assertThat(flyway.target("44").load().migrate().migrationsExecuted).isEqualTo(1);
			assertThat(flyway.target("45").load().migrate().migrationsExecuted).isEqualTo(1);
			assertThat(flyway.target("46").load().migrate().migrationsExecuted).isEqualTo(1);
			flyway.load().validate();
			if (concederF6) {
				conceder(url, "f6");
			}
			var owner = JdbcClient.create(superusuario);
			var datos = new DatosDb(owner);
			var escuela = datos.escuela("f6-v41");
			var familia = datos.familia(escuela, "Sintética", true);
			var escenario = new Escenario(escuela, datos.admin(escuela, "f6@admin.invalid", true),
					datos.admin(escuela, "f6-inactivo@admin.invalid", false),
					datos.usuarioFamilia(escuela, familia, "f6@familia.invalid"),
					datos.deportista(escuela, "20594101", "Persona", "Sintética"),
					datos.deportista(escuela, "20594102", "Otra", "Sintética"), datos.temporada(escuela, ANIO, true));
			prueba.ejecutar(url, owner, JdbcClient.create(fuente(url, RUNTIME, CLAVE)), escenario);
		} finally {
			PostgresDescartable.eliminarBase(bd);
			try (var c = fuente(PostgresDescartable.url(), PostgresDescartable.usuario(), PostgresDescartable.clave())
					.getConnection(); var s = c.createStatement()) {
				s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
			}
		}
	}

	private static UUID crear(JdbcClient runtime, Escenario e, UUID actor) {
		return runtime.sql("""
				INSERT INTO gestion_patin.competencia (escuela_id, temporada_id, nombre, tipo, lugar, fecha,
				    fecha_limite_confirmacion, creado_por, actualizado_por)
				VALUES (:e, :t, 'Copa', 'APM', 'San Pedro', :fecha, :limite, :a, :a) RETURNING id
				""").param("fecha", LocalDate.of(ANIO, 5, 10)).param("limite", java.time.OffsetDateTime.parse(ANIO + "-05-09T20:00:00Z"))
				.param("e", e.escuela()).param("t", e.temporada()).param("a", actor).query(UUID.class).single();
	}

	/** {@code cambios} es un literal de esta prueba. */
	private static void editar(JdbcClient runtime, UUID id, String cambios, long version, UUID actor) {
		runtime.sql("UPDATE gestion_patin.competencia SET " + cambios + ", version = :v, actualizado_por = :a WHERE id = :id")
				.param("v", version).param("a", actor).param("id", id).update();
	}

	private static UUID convocar(JdbcClient runtime, Escenario e, UUID competencia, UUID deportista) {
		return runtime.sql("""
				INSERT INTO gestion_patin.inscripcion_competencia (escuela_id, competencia_id, deportista_id, actualizado_por)
				VALUES (:e, :c, :d, :a) RETURNING id
				""").param("e", e.escuela()).param("c", competencia).param("d", deportista).param("a", e.admin())
				.query(UUID.class).single();
	}

	private static void responder(JdbcClient runtime, UUID id, String estado, long version, UUID actor, String observacion) {
		inscripcion(runtime, "estado = '" + estado + "', observaciones = :texto", id, version, actor, observacion);
	}

	private static void desconvocar(JdbcClient runtime, UUID id, long version, UUID actor, String motivo) {
		inscripcion(runtime, "desconvocado_en = now(), motivo_desconvocatoria = :texto", id, version, actor, motivo);
	}

	private static void reconvocar(JdbcClient runtime, UUID id, long version, UUID actor) {
		inscripcion(runtime, "desconvocado_en = NULL, motivo_desconvocatoria = :texto", id, version, actor, null);
	}

	private static void inscripcion(JdbcClient runtime, String cambios, UUID id, long version, UUID actor, String texto) {
		runtime.sql("UPDATE gestion_patin.inscripcion_competencia SET " + cambios
				+ ", version = :v, actualizado_por = :a WHERE id = :id").param("texto", texto).param("v", version)
				.param("a", actor).param("id", id).update();
	}

	private static String estado(JdbcClient runtime, UUID inscripcion) {
		return runtime.sql("SELECT estado || ':' || version FROM gestion_patin.inscripcion_competencia WHERE id = :id")
				.param("id", inscripcion).query(String.class).single();
	}

	private static List<String> historial(JdbcClient runtime, UUID competencia) {
		return runtime.sql("""
				SELECT version || ' ' || campo || ': ' || coalesce(valor_anterior, '-') || ' > ' || coalesce(valor_nuevo, '-')
				FROM gestion_patin.competencia_historial WHERE competencia_id = :id ORDER BY secuencia
				""").param("id", competencia).query(String.class).list();
	}

	private static void denegado(Throwable e) {
		assertThat(((SQLException) ((DataAccessException) e).getMostSpecificCause()).getSQLState()).isEqualTo("42501");
	}

	static void conceder(String url, String... cortes) throws Exception {
		try (var c = fuente(url, MIGRADOR, CLAVE).getConnection(); var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : cortes) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
	}

	static DriverManagerDataSource fuente(String url, String usuario, String clave) {
		return new DriverManagerDataSource(url, usuario, clave);
	}
}
