package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * U21-BIS C5-1 over HTTP with the full security chain and PostgreSQL 17: a family edits the contact and address of an
 * athlete that is only theirs. Ownership, exclusivity and the revision are decided under the athlete row lock.
 */
@Tag("db")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
		"spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.minimum-idle=1",
		"banfield.autoservicio.contacto.habilitado=true" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ContactoDeportistaHttpDbTest extends BaseDbTest {

	private static final String COOKIE = "BP_SESION";
	private static final String ACCION = "DEPORTISTA_CONTACTO_ACTUALIZADO_POR_FAMILIA";

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	DataSource fuente;

	private DatosDb datos;
	private UUID escuela;
	private UUID otraEscuela;
	private UUID admin;
	private UUID fam1;
	private UUID fam2;
	private UUID famOtraEscuela;
	private UUID madre;
	private UUID padre;
	private UUID deFam2;
	private UUID deOtraEscuela;
	private UUID deportista;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("contacto-a-" + UUID.randomUUID());
		otraEscuela = datos.escuela("contacto-b-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin-" + UUID.randomUUID() + "@example.invalid", true);
		fam1 = datos.familia(escuela, "Familia Uno", true);
		fam2 = datos.familia(escuela, "Familia Dos", true);
		famOtraEscuela = datos.familia(otraEscuela, "Familia Otra Escuela", true);
		madre = datos.usuarioFamilia(escuela, fam1, "madre-" + UUID.randomUUID() + "@example.invalid");
		padre = datos.usuarioFamilia(escuela, fam1, "padre-" + UUID.randomUUID() + "@example.invalid");
		deFam2 = datos.usuarioFamilia(escuela, fam2, "dos-" + UUID.randomUUID() + "@example.invalid");
		deOtraEscuela = datos.usuarioFamilia(otraEscuela, famOtraEscuela, "otra-" + UUID.randomUUID() + "@example.invalid");
		deportista = datos.deportista(escuela, "CON" + UUID.randomUUID().toString().substring(0, 8), "Nina", "Prueba");
		jdbc.sql("UPDATE gestion_patin.deportista SET email_federativo = 'federativo@example.invalid' WHERE id = :d")
				.param("d", deportista).update();
		datos.vinculo(escuela, fam1, deportista, "ACTIVO", true, admin);
	}

	@AfterEach
	void limpiar() {
		datos.limpiarEscuela(escuela);
		datos.limpiarEscuela(otraEscuela);
	}

	// ---------- exclusive athlete ----------

	@Test
	void unaFamiliaExclusivaLeeYEditaSoloContactoYDomicilioYAuditaNombresDeCampos() throws Exception {
		MockHttpServletResponse leida = leer(madre, fam1, escuela, deportista).andExpect(status().isOk())
				.andExpect(jsonPath("$.habilitado").value(true)).andExpect(jsonPath("$.editable").value(true))
				.andExpect(jsonPath("$.version").value(version())).andExpect(jsonPath("$.emailFederativo").doesNotExist())
				.andExpect(jsonPath("$.dni").doesNotExist()).andReturn().getResponse();
		assertThat(leida.getHeader("Cache-Control")).contains("no-store");
		assertThat(leida.getContentAsString()).doesNotContain("federativo@example.invalid");
		Map<String, Object> antes = identidad();
		String revision = version();

		editar(madre, fam1, deportista, cuerpo("  Calle Sintetica 123 ", "Banfield", "11 5555-0000", revision))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.domicilio").value("Calle Sintetica 123"))
				.andExpect(jsonPath("$.localidad").value("Banfield"))
				.andExpect(jsonPath("$.telefonoContacto").value("11 5555-0000"))
				.andExpect(jsonPath("$.version").value(Long.toString(Long.parseLong(revision) + 1)));

		assertThat(contacto()).containsEntry("domicilio", "Calle Sintetica 123").containsEntry("localidad", "Banfield")
				.containsEntry("telefono_contacto", "11 5555-0000").containsEntry("partido", null);
		assertThat(identidad()).isEqualTo(antes);
		assertThat(auditorias()).isEqualTo(1);
		String detalle = ultimaAuditoria();
		assertThat(detalle).contains("domicilio", "localidad", "telefonoContacto", fam1.toString());
		// Field names only: nothing else is stored. The family id is random and may contain «5555», so it is taken out
		// before looking for the submitted values.
		assertThat(JsonPath.<Map<String, Object>>read(detalle, "$")).containsOnlyKeys("familiaId", "camposModificados");
		assertThat(detalle.replace(fam1.toString(), "<familia>")).doesNotContain("Sintetica", "Banfield", "5555");

		// Another adult of the same family; omitted and blank fields are cleared.
		editar(padre, fam1, deportista, "{\"localidad\":\"   \",\"versionEsperada\":\"" + version() + "\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.domicilio").isEmpty());
		assertThat(contacto()).containsEntry("domicilio", null).containsEntry("localidad", null)
				.containsEntry("telefono_contacto", null);
	}

	@Test
	void sinCambiosNoAvanzaNiAuditaYUnaRevisionViejaEs409AunSinCambios() throws Exception {
		String inicial = version();
		editar(madre, fam1, deportista, cuerpo("Calle 1", "Lanus", "1", inicial)).andExpect(status().isOk());
		String vigente = version();
		editar(madre, fam1, deportista, cuerpo("Calle 1", "Lanus", "1", vigente)).andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(vigente));
		editar(padre, fam1, deportista, cuerpo("Calle 1", "Lanus", "1", inicial)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		assertThat(version()).isEqualTo(vigente);
		assertThat(auditorias()).isEqualTo(1);
	}

	@Test
	void propiedadesAjenasCaracteresDeControlYExcesosSon400SinEcoNiCambios() throws Exception {
		String v = version();
		for (String cuerpo : List.of(
				"{\"emailFederativo\":\"secreto-77@example.invalid\",\"versionEsperada\":\"" + v + "\"}",
				"{\"dni\":\"secreto-77\",\"versionEsperada\":\"" + v + "\"}",
				"{\"familiaId\":\"secreto-77\",\"versionEsperada\":\"" + v + "\"}",
				"{\"domicilio\":\"secreto-77\\u0007\",\"versionEsperada\":\"" + v + "\"}",
				"{\"codigoPostal\":\"secreto-77-largo-de-mas\",\"versionEsperada\":\"" + v + "\"}",
				"{\"domicilio\":\"secreto-77\"}")) {
			MockHttpServletResponse r = editar(madre, fam1, deportista, cuerpo).andExpect(status().isBadRequest()).andReturn()
					.getResponse();
			assertThat(r.getContentAsString()).doesNotContain("secreto-77");
		}
		assertThat(version()).isEqualTo(v);
		assertThat(auditorias()).isZero();
	}

	@Test
	void unaEdicionFamiliarDejaViejoElFormularioDelAdmin() throws Exception {
		String vistaPorAdmin = version();
		editar(madre, fam1, deportista, cuerpo("Calle 2", "Lomas", "2", vistaPorAdmin)).andExpect(status().isOk());
		Cookie x = csrf();
		mvc.perform(put("/api/admin/deportistas/" + deportista)
				.cookie(x, new Cookie(COOKIE, tokens.emitir(admin, Rol.ADMIN, escuela, null, versionSesion(admin))))
				.header("X-XSRF-TOKEN", x.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"dni\":\"30111222\",\"nombre\":\"Nina\",\"apellido\":\"Prueba\",\"versionEsperada\":\""
						+ vistaPorAdmin + "\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
	}

	// ---------- isolation ----------

	@Test
	void ajenoOtraEscuelaInexistenteRevocadoOPendienteSonElMismo404() throws Exception {
		String v = version();
		String esperado = leer(deFam2, fam2, escuela, deportista).andExpect(status().isNotFound()).andReturn().getResponse()
				.getContentAsString();
		assertThat(esperado).contains("DEPORTISTA_NO_ENCONTRADO");
		iguales(esperado, editar(deFam2, fam2, deportista, cuerpo("X", "X", "X", v)));
		iguales(esperado, leer(deOtraEscuela, famOtraEscuela, otraEscuela, deportista));
		iguales(esperado, leer(madre, fam1, escuela, UUID.randomUUID()));
		iguales(esperado, editar(madre, fam1, UUID.randomUUID(), cuerpo("X", "X", "X", v)));
		datos.vinculo(escuela, fam2, deportista, "PENDIENTE", false, null);
		iguales(esperado, editar(deFam2, fam2, deportista, cuerpo("X", "X", "X", v)));
		jdbc.sql("UPDATE gestion_patin.familia SET activa = false WHERE id = :f").param("f", fam1).update();
		leer(madre, fam1, escuela, deportista).andExpect(status().isUnauthorized()); // the session of an inactive family is refused
		jdbc.sql("UPDATE gestion_patin.familia SET activa = true WHERE id = :f").param("f", fam1).update();
		estadoVinculo(fam1, "REVOCADO");
		iguales(esperado, leer(madre, fam1, escuela, deportista));
		iguales(esperado, editar(madre, fam1, deportista, cuerpo("X", "X", "X", v)));
		assertThat(version()).isEqualTo(v);
		assertThat(auditorias()).isZero();
	}

	@Test
	void compartidoOInactivoSeLeeSinEdicionYSeRechazaConElMismoTextoNeutro() throws Exception {
		String v = version();
		datos.vinculo(escuela, fam2, deportista, "ACTIVO", false, admin);
		leer(madre, fam1, escuela, deportista).andExpect(status().isOk()).andExpect(jsonPath("$.editable").value(false));
		String compartido = editar(madre, fam1, deportista, cuerpo("X", "X", "X", v)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("CONTACTO_REQUIERE_SOLICITUD")).andReturn().getResponse()
				.getContentAsString();
		assertThat(compartido.toLowerCase()).doesNotContain("familia", "comparti", "otra");

		estadoVinculo(fam2, "REVOCADO");
		leer(madre, fam1, escuela, deportista).andExpect(jsonPath("$.editable").value(true));
		jdbc.sql("UPDATE gestion_patin.deportista SET activo = false WHERE id = :d").param("d", deportista).update();
		leer(madre, fam1, escuela, deportista).andExpect(status().isOk()).andExpect(jsonPath("$.editable").value(false));
		String inactivo = editar(madre, fam1, deportista, cuerpo("X", "X", "X", version())).andExpect(status().isConflict())
				.andReturn().getResponse().getContentAsString();
		assertThat(inactivo).isEqualTo(compartido);
		assertThat(auditorias()).isZero();
		assertThat(contacto()).containsEntry("domicilio", null);
	}

	// ---------- concurrency ----------

	@Test
	void unaVinculacionDeOtraFamiliaEnCursoHaceEsperarYLaEdicionSeRechaza() throws Exception {
		MockHttpServletResponse r = mientrasSeRetieneElDeportista(otra -> {
			try (var ps = otra.prepareStatement("""
					INSERT INTO gestion_patin.familia_deportista
					    (escuela_id, familia_id, deportista_id, estado, es_principal, autorizado_por, autorizado_en)
					VALUES (?, ?, ?, 'ACTIVO', false, ?, now())
					""")) {
				ps.setObject(1, escuela);
				ps.setObject(2, fam2);
				ps.setObject(3, deportista);
				ps.setObject(4, admin);
				ps.executeUpdate();
			}
		});
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(409);
		assertThat(r.getContentAsString()).contains("CONTACTO_REQUIERE_SOLICITUD");
		assertThat(contacto()).containsEntry("domicilio", null);
	}

	@Test
	void unaRevocacionEnCursoDejaALaEdicionSinAcceso() throws Exception {
		MockHttpServletResponse r = mientrasSeRetieneElDeportista(otra -> {
			try (var ps = otra.prepareStatement(
					"UPDATE gestion_patin.familia_deportista SET estado = 'REVOCADO', es_principal = false WHERE deportista_id = ?")) {
				ps.setObject(1, deportista);
				ps.executeUpdate();
			}
		});
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(404);
		assertThat(contacto()).containsEntry("domicilio", null);
		assertThat(auditorias()).isZero();
	}

	@Test
	void otraEdicionConfirmadaMientrasEsperaDejaViejaLaRevision() throws Exception {
		MockHttpServletResponse r = mientrasSeRetieneElDeportista(otra -> {
			try (var ps = otra.prepareStatement(
					"UPDATE gestion_patin.deportista SET localidad = 'Ganadora', version = version + 1 WHERE id = ?")) {
				ps.setObject(1, deportista);
				ps.executeUpdate();
			}
		});
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(409);
		assertThat(r.getContentAsString()).contains("EDICION_DESACTUALIZADA");
		assertThat(contacto()).containsEntry("localidad", "Ganadora").containsEntry("domicilio", null);
	}

	@Test
	void quienNoTieneVinculoNoEsperaElBloqueoDeUnDeportistaAjeno() throws Exception {
		String v = version();
		try (Connection otra = fuente.getConnection()) {
			otra.setAutoCommit(false);
			retener(otra);
			editar(deFam2, fam2, deportista, cuerpo("X", "X", "X", v)).andExpect(status().isNotFound());
			otra.rollback();
		}
	}

	// ---------- concurrency with the real link paths ----------

	/** The real family edit holds the athlete (parked on its audit insert): a real ADMIN link of another family waits for it. */
	@Test
	void unaVinculacionRealDelAdminEsperaALaEdicionEnCurso() throws Exception {
		MockHttpServletRequestBuilder edicion = escribir(deportista, cuerpo("Calle 3", "Banfield", "3", version()), madre, fam1);
		MockHttpServletRequestBuilder vinculacion = vincular(fam2);
		List<MockHttpServletResponse> respuestas = enOrden(edicion, vinculacion);
		assertThat(respuestas.get(0).getStatus()).as(respuestas.get(0).getContentAsString()).isEqualTo(200);
		assertThat(respuestas.get(1).getStatus()).as(respuestas.get(1).getContentAsString()).isEqualTo(200);
	}

	/** A real ADMIN reactivation of another family's revoked link holds the athlete: the edit waits and is then refused. */
	@Test
	void unaReactivacionRealEnCursoHaceRechazarLaEdicion() throws Exception {
		datos.vinculo(escuela, fam2, deportista, "REVOCADO", false, admin);
		MockHttpServletRequestBuilder vinculacion = vincular(fam2);
		MockHttpServletRequestBuilder edicion = escribir(deportista, cuerpo("Calle 4", "Banfield", "4", version()), madre, fam1);
		List<MockHttpServletResponse> respuestas = enOrden(vinculacion, edicion);
		assertThat(respuestas.get(0).getStatus()).as(respuestas.get(0).getContentAsString()).isEqualTo(200);
		assertThat(respuestas.get(1).getStatus()).as(respuestas.get(1).getContentAsString()).isEqualTo(409);
		assertThat(respuestas.get(1).getContentAsString()).contains("CONTACTO_REQUIERE_SOLICITUD");
		assertThat(contacto()).containsEntry("domicilio", null);
	}

	// ---------- helpers ----------

	private MockHttpServletRequestBuilder vincular(UUID familia) throws Exception {
		Cookie x = csrf();
		String revision = jdbc.sql("SELECT version_vinculos::text FROM gestion_patin.deportista WHERE id = :d")
				.param("d", deportista).query(String.class).single();
		return post("/api/admin/familias/" + familia + "/deportistas")
				.cookie(x, new Cookie(COOKIE, tokens.emitir(admin, Rol.ADMIN, escuela, null, versionSesion(admin))))
				.header("X-XSRF-TOKEN", x.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"deportistas\":[{\"deportistaId\":\"" + deportista + "\",\"versionEsperada\":\"" + revision + "\"}]}");
	}

	/**
	 * Sends {@code primera}, parks it on its audit insert while it holds the athlete, sends {@code segunda}, waits until it is
	 * blocked by the first one and releases the audit table.
	 */
	private List<MockHttpServletResponse> enOrden(MockHttpServletRequestBuilder primera, MockHttpServletRequestBuilder segunda)
			throws Exception {
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try (Connection traba = fuente.getConnection()) {
			traba.setAutoCommit(false);
			try (var s = traba.createStatement()) {
				s.execute("LOCK TABLE gestion_patin.auditoria IN EXCLUSIVE MODE");
			}
			Future<MockHttpServletResponse> a = hilos.submit(() -> mvc.perform(primera).andReturn().getResponse());
			long pidPrimera = esperarBloqueadaPor(pid(traba));
			Future<MockHttpServletResponse> b = hilos.submit(() -> mvc.perform(segunda).andReturn().getResponse());
			esperarBloqueadaPor(pidPrimera);
			traba.rollback();
			return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
		} finally {
			hilos.shutdownNow();
		}
	}

	private static long pid(Connection c) throws SQLException {
		try (var s = c.createStatement(); var rs = s.executeQuery("SELECT pg_backend_pid()")) {
			rs.next();
			return rs.getLong(1);
		}
	}

	private interface Cambio {
		void aplicar(Connection c) throws SQLException;
	}

	/** Holds the athlete row, starts a family edit, waits until PostgreSQL reports it blocked and then commits the change. */
	private MockHttpServletResponse mientrasSeRetieneElDeportista(Cambio cambio) throws Exception {
		MockHttpServletRequestBuilder edicion = escribir(deportista, cuerpo("Calle 9", "Banfield", "9", version()), madre, fam1);
		ExecutorService hilos = Executors.newSingleThreadExecutor();
		try (Connection otra = fuente.getConnection()) {
			otra.setAutoCommit(false);
			long pid = retener(otra);
			cambio.aplicar(otra);
			Future<MockHttpServletResponse> enCurso = hilos.submit(() -> mvc.perform(edicion).andReturn().getResponse());
			esperarBloqueadaPor(pid);
			otra.commit();
			return enCurso.get(30, TimeUnit.SECONDS);
		} finally {
			hilos.shutdownNow();
		}
	}

	private long retener(Connection c) throws SQLException {
		try (var ps = c.prepareStatement("SELECT id FROM gestion_patin.deportista WHERE id = ? FOR NO KEY UPDATE")) {
			ps.setObject(1, deportista);
			ps.executeQuery();
		}
		return pid(c);
	}

	/** Waits until exactly one session is blocked by {@code pid} and returns it. */
	private long esperarBloqueadaPor(long pid) throws InterruptedException {
		for (int i = 0; i < 200; i++) {
			List<Long> bloqueadas = jdbc.sql("""
					SELECT pid FROM pg_stat_activity
					WHERE datname = current_database() AND :pid = ANY(pg_blocking_pids(pid))
					""").param("pid", pid).query(Long.class).list();
			if (bloqueadas.size() == 1) {
				return bloqueadas.getFirst();
			}
			Thread.sleep(20);
		}
		throw new IllegalStateException("expected one session blocked by " + pid);
	}

	private ResultActions leer(UUID usuario, UUID familia, UUID deEscuela, UUID id) throws Exception {
		return mvc.perform(get(ruta(id))
				.cookie(new Cookie(COOKIE, tokens.emitir(usuario, Rol.FAMILIA, deEscuela, familia, versionSesion(usuario)))));
	}

	private ResultActions editar(UUID usuario, UUID familia, UUID id, String cuerpo) throws Exception {
		return mvc.perform(escribir(id, cuerpo, usuario, familia));
	}

	private MockHttpServletRequestBuilder escribir(UUID id, String cuerpo, UUID usuario, UUID familia) throws Exception {
		Cookie x = csrf();
		return put(ruta(id))
				.cookie(x, new Cookie(COOKIE, tokens.emitir(usuario, Rol.FAMILIA, escuela, familia, versionSesion(usuario))))
				.header("X-XSRF-TOKEN", x.getValue()).contentType(MediaType.APPLICATION_JSON).content(cuerpo);
	}

	private Cookie csrf() throws Exception {
		return mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
	}

	private static void iguales(String esperado, ResultActions resultado) throws Exception {
		assertThat(resultado.andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString())
				.isEqualTo(esperado);
	}

	private static String ruta(UUID id) {
		return "/api/familia/deportistas/" + id + "/contacto";
	}

	private static String cuerpo(String domicilio, String localidad, String telefono, String version) {
		return "{\"domicilio\":\"" + domicilio + "\",\"localidad\":\"" + localidad + "\",\"telefonoContacto\":\""
				+ telefono + "\",\"versionEsperada\":\"" + version + "\"}";
	}

	private void estadoVinculo(UUID familia, String estado) {
		jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado = :s, es_principal = false WHERE familia_id = :f")
				.param("s", estado).param("f", familia).update();
	}

	private long versionSesion(UUID usuario) {
		return jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", usuario).query(Long.class)
				.single();
	}

	private String version() {
		return Long.toString(jdbc.sql("SELECT version FROM gestion_patin.deportista WHERE id = :d").param("d", deportista)
				.query(Long.class).single());
	}

	private Map<String, Object> contacto() {
		return jdbc.sql("""
				SELECT domicilio, otros_datos_domicilio, localidad, partido, codigo_postal, telefono_contacto
				FROM gestion_patin.deportista WHERE id = :d
				""").param("d", deportista).query().singleRow();
	}

	private Map<String, Object> identidad() {
		return jdbc.sql("""
				SELECT nombre, apellido, dni, cuil, fecha_nacimiento, nacionalidad, email_federativo, activo, version_vinculos
				FROM gestion_patin.deportista WHERE id = :d
				""").param("d", deportista).query().singleRow();
	}

	private long auditorias() {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion = :a")
				.param("e", escuela).param("a", ACCION).query(Long.class).single();
	}

	private String ultimaAuditoria() {
		return jdbc.sql("""
				SELECT detalle::text FROM gestion_patin.auditoria
				WHERE escuela_id = :e AND accion = :a ORDER BY id DESC LIMIT 1
				""").param("e", escuela).param("a", ACCION).query(String.class).single();
	}
}
