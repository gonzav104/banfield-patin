package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import jakarta.servlet.http.Cookie;
import javax.sql.DataSource;

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.solicitudes.habilitado=false",
		"banfield.autoservicio.responsabilidades.habilitado=true", "banfield.responsables.alta-habilitada=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ResolucionResponsabilidadHttpDbTest extends BaseDbTest {
	static final String RUTA = "/api/admin/solicitudes-familiares";
	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@Autowired ServicioTokens tokens;
	@Autowired com.banfieldpatin.backend.familias.vinculos.VinculoAdminService vinculos;
	@org.springframework.test.context.bean.override.mockito.MockitoBean com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos almacen;
	private UUID escuela;
	private UUID familia;
	private UUID cuenta;
	private UUID admin;
	private UUID tutor;
	private UUID deportista;
	private UUID solicitud;
	private DatosDb datos;

	@BeforeEach
	void preparar() throws Exception {
		try (var con = fuente.getConnection()) {
			RolResolucionPrueba.crear(con);
			RolResolucionPrueba.conceder(con);
			var script = Path.of("ops/postgresql/autorizar-runtime-c4-t2.sql");
			if (Files.exists(script)) {
				try (var stmt = con.createStatement()) { stmt.execute(Files.readString(script)); }
			}
		}
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("t2-" + UUID.randomUUID());
		familia = datos.familia(escuela, "Sintética", true);
		cuenta = datos.usuarioFamilia(escuela, familia, "familia@t2.invalid");
		admin = datos.admin(escuela, "admin@t2.invalid", true);
		tutor = datos.tutor(escuela, familia, "Tutora", "Sintética");
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion='DECLARADO', origen='FAMILIA', declarado_por=:u WHERE id=:id")
				.param("u", cuenta).param("id", tutor).update();
		deportista = datos.deportista(escuela, "20590881", "Persona", "Sintética");
		datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		solicitud = jdbc.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", tutor).param("d", deportista)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
	}

	@Test
	void bandejaC4IndependienteYConfirmaSinCambiarPermisos() throws Exception {
		mvc.perform(get(RUTA).param("tipo", "RESPONSABILIDAD").cookie(sesionAdmin(admin, escuela)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.contenido[0].id").value(solicitud.toString()));
		mvc.perform(get(RUTA).cookie(sesionAdmin(admin, escuela))).andExpect(status().isServiceUnavailable());
		mvc.perform(get(RUTA + "/{id}", solicitud).cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.tutorId").value(tutor.toString())).andExpect(jsonPath("$.elegible").value(true));
		String vinculos = jdbc.sql("SELECT to_jsonb(fd)::text FROM gestion_patin.familia_deportista fd WHERE deportista_id=:d")
				.param("d", deportista).query(String.class).single();
		resolver("CONFIRMAR", "0", "").andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.version").value("1")).andExpect(jsonPath("$.resultadoVigenciaId").isNotEmpty());
		assertThat(estado()).isEqualTo("APROBADA:1");
		assertThat(vigencias()).isEqualTo(1);
		assertThat(eventos()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT to_jsonb(fd)::text FROM gestion_patin.familia_deportista fd WHERE deportista_id=:d")
				.param("d", deportista).query(String.class).single()).isEqualTo(vinculos);
		resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
	}

	@Test
	void permiteObservarYRechazarSinUnaVigencia() throws Exception {
		var detalle = "a".repeat(500);
		resolver("OBSERVAR", "0", ",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\" " + detalle + " \"")
				.andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OBSERVADA"));
		assertThat(estado()).isEqualTo("OBSERVADA:1");
		assertThat(jdbc.sql("SELECT motivo_detalle FROM gestion_patin.solicitud_familiar WHERE id=:id")
				.param("id", solicitud).query(String.class).single()).isEqualTo(detalle);
		assertThat(vigencias()).isZero();
		jdbc.sql("SELECT gestion_patin.c4_transicionar_solicitud(:e,:f,:u,:id,1,'PADRE')")
				.param("e", escuela).param("f", familia).param("u", cuenta).param("id", solicitud).query(String.class).single();
		resolver("RECHAZAR", "2", ",\"motivoCodigo\":\"CONTACTE_AL_CLUB\"").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("RECHAZADA"));
		assertThat(eventos()).isEqualTo(2);
		assertThat(vigencias()).isZero();
	}

	@Test
	void altaDirectaPreviaDelMismoTipoDejaPendienteSegunD16() throws Exception {
		jdbc.sql("SELECT * FROM gestion_patin.crear_vigencia_tutor(:e,:u,:d,:t,'MADRE',:k,repeat('a',64))")
				.param("e", escuela).param("u", admin).param("d", deportista).param("t", tutor).param("k", UUID.randomUUID()).query().singleRow();
		resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("RESPONSABILIDAD_YA_VIGENTE"));
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isEqualTo(1);
		assertThat(eventos()).isZero();
		resolver("RECHAZAR", "0", ",\"motivoCodigo\":\"CONTACTE_AL_CLUB\"").andExpect(status().isOk());
	}

	@Test
	void bloqueoDeportistaNoEsperaYReviertenElAltaYLaDecision() throws Exception {
		try (var con = fuente.getConnection()) {
			con.setAutoCommit(false);
			try (var lock = con.prepareStatement("SELECT id FROM gestion_patin.deportista WHERE id=? FOR UPDATE")) {
				lock.setObject(1, deportista);
				lock.executeQuery().close();
				resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
						.andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
			} finally {
				con.rollback();
			}
		}
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
	}

	@Test
	void resolucionesSimultaneasCreanUnaSolaVigencia() throws Exception {
		var barrera = new java.util.concurrent.CyclicBarrier(2);
		try (var ejecutor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<Integer> acto = () -> {
				barrera.await(5, TimeUnit.SECONDS);
				return resolver("CONFIRMAR", "0", "").andReturn().getResponse().getStatus();
			};
			var a = ejecutor.submit(acto);
			var b = ejecutor.submit(acto);
			assertThat(java.util.List.of(a.get(12, TimeUnit.SECONDS), b.get(12, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(200, 409);
		}
		assertThat(estado()).isEqualTo("APROBADA:1");
		assertThat(vigencias()).isEqualTo(1);
		assertThat(eventos()).isEqualTo(1);
	}

	@Test
	void elDetalleAdministrativoIdentificaALasPersonasDeLaFamiliaSinDatosDeLaFicha() throws Exception {
		var esperadas = java.util.Map.of("adulto", java.util.Map.of("nombre", "Tutora", "apellido", "Sintética"),
				"deportista", java.util.Map.of("nombre", "Persona", "apellido", "Sintética"));
		var antes = detalleAdmin();
		assertThat((Object) com.jayway.jsonpath.JsonPath.read(antes, "$.referencias")).isEqualTo(esperadas);
		assertThat(antes).doesNotContain("20590881", "familia@t2.invalid");
		// ADMIN keeps reading its own family's people after eligibility is lost, as the family sheet already allows.
		revocarVinculo();
		jdbc.sql("UPDATE gestion_patin.tutor SET activo=false WHERE id=:t").param("t", tutor).update();
		var despues = detalleAdmin();
		assertThat((Object) com.jayway.jsonpath.JsonPath.read(despues, "$.referencias")).isEqualTo(esperadas);
		assertThat((Boolean) com.jayway.jsonpath.JsonPath.read(despues, "$.elegible")).isFalse();
		mvc.perform(get(RUTA).param("tipo", "RESPONSABILIDAD").cookie(sesionAdmin(admin, escuela)))
				.andExpect(jsonPath("$.contenido[0].referencias").doesNotHaveJsonPath());
		resolver("RECHAZAR", "0", ",\"motivoCodigo\":\"CONTACTE_AL_CLUB\"").andExpect(status().isOk())
				.andExpect(jsonPath("$.referencias").doesNotHaveJsonPath());
	}

	private String detalleAdmin() throws Exception {
		return mvc.perform(get(RUTA + "/{id}", solicitud).cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
	}

	@Test
	void revocarAntesDeConfirmarNoAbreVigenciaYPuedeObservarse() throws Exception {
		revocarVinculo();
		mvc.perform(get(RUTA + "/{id}", solicitud).cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.elegible").value(false));
		resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("RESPONSABILIDAD_NO_ELEGIBLE"));
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
		resolver("OBSERVAR", "0", ",\"motivoCodigo\":\"NO_PUDIMOS_VERIFICAR\",\"motivoDetalle\":\"Revisar el vínculo.\"")
				.andExpect(status().isOk());
	}

	@Test
	void revocacionConcurrentePosteriorCierraLaVigenciaPeroNoPierdeSuResultado() throws Exception {
		try (var con = java.sql.DriverManager.getConnection(PostgresDescartable.url(),
				RolResolucionPrueba.ROL, RolResolucionPrueba.CLAVE);
				var ejecutor = Executors.newSingleThreadExecutor()) {
			con.setAutoCommit(false);
			try {
				sql(con, "SELECT * FROM gestion_patin.c4_resolver_solicitud_admin(?,?,?,0,'CONFIRMAR',NULL,NULL)",
						escuela, admin, solicitud);
				var revocacion = ejecutor.submit(this::revocarVinculo);
				esperarBloqueo("deportista d");
				con.commit();
				revocacion.get(10, TimeUnit.SECONDS);
			} finally {
				con.rollback();
			}
		}
		assertThat(jdbc.sql("SELECT causa_cierre FROM gestion_patin.tutor_deportista WHERE escuela_id=:e")
				.param("e", escuela).query(String.class).single()).isEqualTo("FAMILIA_DEPORTISTA_REVOCADA");
		assertThat(estado()).isEqualTo("APROBADA:1");
		mvc.perform(get(RUTA + "/{id}", solicitud).cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.elegible").value(false)).andExpect(jsonPath("$.resultadoVigenciaId").isNotEmpty());
	}

	@Test
	void altaDirectaEnCursoNoProduceEsperaInversaNiAdopcion() throws Exception {
		try (var con = fuente.getConnection()) {
			con.setAutoCommit(false);
			try {
				sql(con, "SELECT id FROM gestion_patin.deportista WHERE id=? FOR UPDATE", deportista);
				sql(con, """
						SELECT * FROM gestion_patin.crear_vigencia_tutor(?,?,?,?,'MADRE',?,repeat('a',64))
						""", escuela, admin, deportista, tutor, UUID.randomUUID());
				resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
						.andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
				con.commit();
			} finally {
				con.rollback();
			}
		}
		resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("RESPONSABILIDAD_YA_VIGENTE"));
		assertThat(eventos()).isZero();
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isEqualTo(1);
	}

	@Test
	void inactivacionConcurrenteDelTutorSeRevalidaDespuesDelBloqueo() throws Exception {
		try (var con = fuente.getConnection(); var ejecutor = Executors.newSingleThreadExecutor()) {
			con.setAutoCommit(false);
			try {
				sql(con, "SELECT * FROM gestion_patin.cerrar_vigencias_tutor(?,?,'TUTOR_INACTIVO',?,?)", escuela, admin, tutor, familia);
				sql(con, "UPDATE gestion_patin.tutor SET activo=false WHERE id=?", tutor);
				var futuro = ejecutor.submit(() -> resolver("CONFIRMAR", "0", "").andReturn());
				esperarResolucionBloqueada();
				con.commit();
				var r = futuro.get(10, TimeUnit.SECONDS).getResponse();
				assertThat(r.getStatus()).isEqualTo(409);
				assertThat(r.getContentAsString()).contains("RESPONSABILIDAD_NO_ELEGIBLE");
			} finally {
				con.rollback();
			}
		}
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
	void correccionORetiroConcurrenteInvalidaLaVersionVista(boolean retiro) throws Exception {
		try (var con = fuente.getConnection(); var ejecutor = Executors.newSingleThreadExecutor()) {
			con.setAutoCommit(false);
			try {
				sql(con, "SELECT gestion_patin.c4_transicionar_solicitud(?,?,?,?,0,?)",
						escuela, familia, cuenta, solicitud, retiro ? null : "PADRE");
				var futuro = ejecutor.submit(() -> resolver("CONFIRMAR", "0", "").andReturn());
				esperarResolucionBloqueada();
				con.commit();
				var r = futuro.get(10, TimeUnit.SECONDS).getResponse();
				assertThat(r.getStatus()).isEqualTo(409);
				assertThat(r.getContentAsString()).contains("EDICION_DESACTUALIZADA");
			} finally {
				con.rollback();
			}
		}
		assertThat(estado()).isEqualTo(retiro ? "CANCELADA:1" : "PENDIENTE:1");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
	}

	@Test
	void exigeAdminMfaCsrfYAislaOtraEscuelaYAceptaSoloDatosDeLaSolicitud() throws Exception {
		var otraEscuela = datos.escuela("otra-t2-" + UUID.randomUUID());
		var ajeno = datos.admin(otraEscuela, "admin@otra.invalid", true);
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var ruta = RUTA + "/" + solicitud + "/resolucion";
		var cuerpo = "{\"accion\":\"CONFIRMAR\",\"versionEsperada\":\"0\"}";
		mvc.perform(post(ruta).cookie(sesionAdmin(admin, escuela)).contentType("application/json").content(cuerpo))
				.andExpect(status().isForbidden());
		mvc.perform(get(RUTA + "/{id}", solicitud)
				.cookie(new Cookie("BP_SESION", tokens.emitirMfaPendiente(admin, escuela))))
				.andExpect(status().isForbidden());
		mvc.perform(get(RUTA + "/{id}", solicitud)
				.cookie(new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0))))
				.andExpect(status().isForbidden());
		mvc.perform(post(ruta).cookie(sesionAdmin(ajeno, otraEscuela), csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content(cuerpo)).andExpect(status().isNotFound());
		mvc.perform(get(RUTA).param("tipo", "RESPONSABILIDAD").cookie(sesionAdmin(ajeno, otraEscuela)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.contenido").isEmpty());
		resolver("CONFIRMAR", "0", ",\"actorId\":\"" + admin + "\"").andExpect(status().isBadRequest());
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
	}

	@Test
	void faltaDePermisoDedicadoNoUsaElRolComun() throws Exception {
		try {
			jdbc.sql("""
					REVOKE EXECUTE ON FUNCTION gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text)
					FROM banfield_resolucion_admin
					""").update();
			resolver("CONFIRMAR", "0", "").andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
			assertThat(estado()).isEqualTo("PENDIENTE:0");
			assertThat(vigencias()).isZero();
		} finally {
			jdbc.sql("""
					GRANT EXECUTE ON FUNCTION gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text)
					TO banfield_resolucion_admin
					""").update();
		}
	}

	@Test
	void familiasQueCompartenDeportistaConservanSolicitudesYVigenciasSeparadas() throws Exception {
		var otraFamilia = datos.familia(escuela, "Otra sintética", true);
		var otraCuenta = datos.usuarioFamilia(escuela, otraFamilia, "otra@t2.invalid");
		var otroTutor = datos.tutor(escuela, otraFamilia, "Persona", "Sintética");
		datos.vinculo(escuela, otraFamilia, deportista, "ACTIVO", false, admin);
		var otraSolicitud = jdbc.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", escuela).param("f", otraFamilia).param("u", otraCuenta).param("t", otroTutor)
				.param("d", deportista).param("k", UUID.randomUUID()).query(UUID.class).single();
		mvc.perform(get(RUTA).param("tipo", "RESPONSABILIDAD").param("familiaId", otraFamilia.toString())
				.cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.contenido[0].id").value(otraSolicitud.toString()));
		resolver("CONFIRMAR", "0", "").andExpect(status().isOk());
		assertThat(vigencias()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT familia_id FROM gestion_patin.tutor_deportista WHERE deportista_id=:d")
				.param("d", deportista).query(UUID.class).single()).isEqualTo(familia);
		mvc.perform(get(RUTA + "/{id}", otraSolicitud).cookie(sesionAdmin(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.solicitud.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.tutorId").value(otroTutor.toString()))
				.andExpect(jsonPath("$.referencias.adulto.nombre").value("Persona"))
				.andExpect(jsonPath("$.referencias.deportista.nombre").value("Persona"));
	}

	@Test
	void revocacionEnCursoGanaAlBloqueoNowaitYNoDejaResultado() throws Exception {
		try (var con = fuente.getConnection()) {
			con.setAutoCommit(false);
			try {
				sql(con, "SELECT * FROM gestion_patin.cerrar_vigencias_tutor(?,?,'FAMILIA_DEPORTISTA_REVOCADA',?,?)",
						escuela, admin, deportista, familia);
				sql(con, "UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false"
						+ " WHERE familia_id=? AND deportista_id=?", familia, deportista);
				resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
						.andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
				con.commit();
			} finally {
				con.rollback();
			}
		}
		resolver("CONFIRMAR", "0", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("RESPONSABILIDAD_NO_ELEGIBLE"));
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(vigencias()).isZero();
		assertThat(eventos()).isZero();
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.solicitud_responsabilidad_resultado WHERE solicitud_id=:s
				""").param("s", solicitud).query(Long.class).single()).isZero();
	}

	private void revocarVinculo() {
		vinculos.revocar(new com.banfieldpatin.backend.seguridad.UsuarioAutenticado(admin, escuela, null, Rol.ADMIN),
				familia, deportista, 0L, new com.banfieldpatin.backend.compartido.web.DatosSolicitud(null, null));
	}

	private void esperarResolucionBloqueada() throws Exception {
		esperarBloqueo("c4_resolver_solicitud_admin(");
	}

	private void esperarBloqueo(String consulta) throws Exception {
		for (int i = 0; i < 70; i++) {
			if (jdbc.sql("""
					SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname=current_database()
						AND wait_event_type='Lock' AND query LIKE :patron)
					""").param("patron", "%" + consulta + "%").query(Boolean.class).single()) {
				return;
			}
			Thread.sleep(25);
		}
		throw new AssertionError("La resolución no llegó al bloqueo observado");
	}

	private static void sql(java.sql.Connection con, String sql, Object... params) throws Exception {
		try (var sentencia = con.prepareStatement(sql)) {
			for (int i = 0; i < params.length; i++) {
				sentencia.setObject(i + 1, params[i]);
			}
			sentencia.execute();
		}
	}

	private ResultActions resolver(String accion, String version, String extra) throws Exception {
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(RUTA + "/{id}/resolucion", solicitud).cookie(sesionAdmin(admin, escuela), csrf)
				.header("X-XSRF-TOKEN", csrf.getValue()).contentType("application/json")
				.content("{\"accion\":\"" + accion + "\",\"versionEsperada\":\"" + version + "\"" + extra + "}"));
	}

	private Cookie sesionAdmin(UUID a, UUID e) {
		return new Cookie("BP_SESION", tokens.emitir(a, Rol.ADMIN, e, null, 0));
	}

	private String estado() {
		return jdbc.sql("SELECT estado || ':' || version FROM gestion_patin.solicitud_familiar WHERE id=:s")
				.param("s", solicitud).query(String.class).single();
	}

	private long vigencias() {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.tutor_deportista WHERE escuela_id=:e")
				.param("e", escuela).query(Long.class).single();
	}

	private long eventos() {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE recurso_id=:s AND accion LIKE 'SOLICITUD_RESPONSABILIDAD_%'")
				.param("s", solicitud).query(Long.class).single();
	}
}
