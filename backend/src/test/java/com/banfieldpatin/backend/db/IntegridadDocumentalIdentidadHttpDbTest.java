package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * U21-BIS C5-5 over HTTP with PostgreSQL 17 and the deployment's separated roles: the application connects as
 * {@code banfield_runtime} (resolutions as {@code banfield_resolucion_admin}) on its own disposable database. An effective
 * identity change leaves no DNI copy reviewable with the version seen before it.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.autoservicio.correcciones.habilitado=true",
		"banfield.autoservicio.correcciones.tope-abiertas=20", "banfield.autoservicio.tutores-habilitado=true",
		"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=4", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IntegridadDocumentalIdentidadHttpDbTest {

	private static final String OWNER = "banfield_schema_owner";
	private static final String MIGRADOR = "banfield_migrator";
	private static final String RUNTIME = "banfield_runtime";
	private static final String CLAVE = "solo-en-testcontainers";
	private static final String DEVUELTO = "DOCUMENTO_DNI_DEVUELTO_A_REVISION";
	private static String base;

	@DynamicPropertySource
	static void configuracion(DynamicPropertyRegistry registro) throws Exception {
		base = PostgresDescartable.crearBase("c55i");
		try (var c = superusuario().getConnection(); var s = c.createStatement()) {
			s.execute("CREATE ROLE " + OWNER + " NOLOGIN");
			s.execute("CREATE ROLE " + MIGRADOR + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute("CREATE ROLE " + RUNTIME + " LOGIN PASSWORD '" + CLAVE + "'");
			s.execute(Files.readString(Path.of("ops/postgresql/preparar-migracion.sql")));
			RolResolucionPrueba.crear(c);
		}
		registro.add("spring.datasource.url", () -> PostgresDescartable.urlDeBase(base));
		registro.add("spring.datasource.username", () -> RUNTIME);
		registro.add("spring.datasource.password", () -> CLAVE);
		registro.add("spring.flyway.enabled", () -> "true");
		registro.add("spring.flyway.clean-disabled", () -> "true");
		registro.add("spring.flyway.user", () -> MIGRADOR);
		registro.add("spring.flyway.password", () -> CLAVE);
		registro.add("spring.flyway.url", () -> PostgresDescartable.urlDeBase(base));
		registro.add("spring.flyway.init-sqls", () -> "SET ROLE " + OWNER);
		registro.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
	}

	@AfterAll
	static void eliminar() throws Exception {
		PostgresDescartable.eliminarBase(base);
		try (var c = new DriverManagerDataSource(PostgresDescartable.url(), PostgresDescartable.usuario(),
				PostgresDescartable.clave()).getConnection(); var s = c.createStatement()) {
			s.execute("DROP ROLE IF EXISTS " + RUNTIME + ", " + MIGRADOR + ", " + OWNER);
		}
	}

	private static DriverManagerDataSource superusuario() {
		return new DriverManagerDataSource(PostgresDescartable.urlDeBase(base), PostgresDescartable.usuario(),
				PostgresDescartable.clave());
	}

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@MockitoBean AlmacenDocumentos almacen;

	private DataSource fuente;
	private JdbcClient jdbc;
	private static boolean concedido;
	private DatosDb datos;
	private UUID escuela;
	private UUID familia;
	private UUID cuenta;
	private UUID admin;
	private UUID deportista;
	private UUID adulto;

	@BeforeEach
	void preparar() throws Exception {
		fuente = superusuario();
		jdbc = JdbcClient.create(fuente);
		conceder();
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("c55-" + UUID.randomUUID());
		familia = datos.familia(escuela, "Familia sintética", true);
		cuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
		admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
		deportista = datos.deportista(escuela, "31111222", "Patinadora", "Ficha");
		datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		adulto = datos.tutor(escuela, familia, "Adulta", "Ficha");
		jdbc.sql("UPDATE gestion_patin.tutor SET dni='21111222' WHERE id=:t").param("t", adulto).update();
	}

	private void conceder() throws Exception {
		if (concedido) {
			return;
		}
		try (var c = new DriverManagerDataSource(PostgresDescartable.urlDeBase(base), MIGRADOR, CLAVE).getConnection();
				var s = c.createStatement()) {
			s.execute("SET ROLE " + OWNER);
			for (String corte : List.of("c1", "c2a", "c2b", "c3a", "c3a1", "c3b", "c4", "c4-t2", "c5", "c5-resolucion",
					"c5-adultos", "c5-adultos-resolucion")) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-" + corte + ".sql")));
			}
		}
		concedido = true;
	}

	@Test
	void laEdicionAdminDelDeportistaDevuelveElDniARevisionYDejaViejasLasRevisionesAnteriores() throws Exception {
		var aprobado = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var pendiente = documento(deportista, null, "DNI_DEPORTISTA_DORSO", "CARGADO", true);
		var historico = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", false);
		var otro = documento(deportista, null, "OTRO", "APROBADO", true);
		var intactos = List.of(fila(historico), fila(otro));
		var filas = cantidadDocumentos();

		editarDeportista("\"nombre\":\"Patinadora\",\"apellido\":\"Corregida\",\"dni\":\"31111222\"", 0)
				.andExpect(status().isOk());

		assertThat(estado(aprobado)).isEqualTo("CARGADO:true:1");
		assertThat(estado(pendiente)).isEqualTo("CARGADO:true:1");
		assertThat(List.of(fila(historico), fila(otro))).isEqualTo(intactos);
		assertThat(cantidadDocumentos()).isEqualTo(filas);
		assertThat(detalles(DEVUELTO)).singleElement().asString().contains(admin.toString(), "revisadoEn")
				.doesNotContain("Corregida", "Patinadora", "31111222");
		assertThat(jdbc.sql("SELECT recurso_id FROM gestion_patin.auditoria WHERE accion=:a AND escuela_id=:e")
				.param("a", DEVUELTO).param("e", escuela).query(UUID.class).single()).isEqualTo(aprobado);
		for (var d : List.of(aprobado, pendiente)) {
			revisarDeportista(d, 0).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
			revisarDeportista(d, 1).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADO"));
		}
	}

	@Test
	void cadaCampoDeIdentidadDelDeportistaCambiaLaVersion() throws Exception {
		var pendiente = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "CARGADO", true);
		var cambios = List.of(
				"\"nombre\":\"Otra\",\"apellido\":\"Ficha\",\"dni\":\"31111222\"",
				"\"nombre\":\"Otra\",\"apellido\":\"Nueva\",\"dni\":\"31111222\"",
				"\"nombre\":\"Otra\",\"apellido\":\"Nueva\",\"dni\":\"31111333\"",
				"\"nombre\":\"Otra\",\"apellido\":\"Nueva\",\"dni\":\"31111333\",\"cuil\":\"27311113335\"",
				"\"nombre\":\"Otra\",\"apellido\":\"Nueva\",\"dni\":\"31111333\",\"cuil\":\"27311113335\",\"fechaNacimiento\":\"2015-01-02\"");
		for (int i = 0; i < cambios.size(); i++) {
			editarDeportista(cambios.get(i), i).andExpect(status().isOk());
			assertThat(estado(pendiente)).as(cambios.get(i)).isEqualTo("CARGADO:true:" + (i + 1));
		}
		assertThat(detalles(DEVUELTO)).isEmpty();
	}

	@Test
	void laEdicionAdminDelAdultoAplicaLaMismaPoliticaSinCambiarSuVerificacion() throws Exception {
		var aprobado = documento(null, adulto, "DNI_TUTOR_FRENTE", "APROBADO", true);
		var pendiente = documento(null, adulto, "DNI_TUTOR_DORSO", "CARGADO", true);
		var historico = documento(null, adulto, "DNI_TUTOR_DORSO", "APROBADO", false);
		var intacto = fila(historico);
		var verificacion = verificacion();

		editarAdulto("\"nombre\":\"Adulta\",\"apellido\":\"Ficha\",\"dni\":\"22999001\"", 0).andExpect(status().isOk());

		assertThat(estado(aprobado)).isEqualTo("CARGADO:true:1");
		assertThat(estado(pendiente)).isEqualTo("CARGADO:true:1");
		assertThat(fila(historico)).isEqualTo(intacto);
		assertThat(verificacion()).isEqualTo(verificacion);
		assertThat(detalles(DEVUELTO)).singleElement().asString().contains(admin.toString(), "revisadoEn")
				.doesNotContain("22999001", "21111222", "Adulta");
		for (var d : List.of(aprobado, pendiente)) {
			revisarAdulto(d, 0).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		}
		revisarAdulto(pendiente, 1).andExpect(status().isOk());
	}

	@Test
	void sinCambioEfectivoDeIdentidadNoCambiaNingunDocumento() throws Exception {
		documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		documento(deportista, null, "DNI_DEPORTISTA_DORSO", "CARGADO", true);
		documento(null, adulto, "DNI_TUTOR_FRENTE", "APROBADO", true);
		documento(null, adulto, "DNI_TUTOR_DORSO", "CARGADO", true);
		var antes = fotoDocumentos();

		editarDeportista("\"nombre\":\"Patinadora\",\"apellido\":\"Ficha\",\"dni\":\"31.111.222\"", 0)
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value("0"));
		editarDeportista("\"nombre\":\"Patinadora\",\"apellido\":\"Ficha\",\"dni\":\"31111222\",\"localidad\":\"Banfield\","
				+ "\"nacionalidad\":\"Argentina\",\"telefonoContacto\":\"1100000000\"", 0).andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value("1"));
		editarAdulto("\"nombre\":\"Adulta\",\"apellido\":\"Ficha\",\"dni\":\"21111222\"", 0).andExpect(status().isOk());
		editarAdulto("\"nombre\":\"Adulta\",\"apellido\":\"Ficha\",\"dni\":\"21111222\",\"telefono\":\"1100000000\","
				+ "\"parentesco\":\"Madre\"", 0).andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1"));

		assertThat(fotoDocumentos()).isEqualTo(antes);
		assertThat(detalles(DEVUELTO)).isEmpty();
	}

	@Test
	void aprobarUnaSolicitudDejaViejaLaRevisionDeUnDniYaPendiente() throws Exception {
		var delDeportista = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "CARGADO", true);
		var delAdulto = documento(null, adulto, "DNI_TUTOR_FRENTE", "CARGADO", true);
		var historico = documento(null, adulto, "DNI_TUTOR_FRENTE", "CARGADO", false);
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion='VERIFICADO' WHERE id=:t").param("t", adulto).update();
		var pedidoDeportista = pedir("{\"deportistaId\":\"" + deportista
				+ "\",\"tipo\":\"CORRECCION_IDENTIDAD\",\"identidad\":{\"apellido\":\"Corregida\"}}");
		var pedidoAdulto = pedir("{\"tutorId\":\"" + adulto
				+ "\",\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",\"identidad\":{\"apellido\":\"Corregida\"}}");

		resolver(pedidoDeportista, "versionDeportistaEsperada").andExpect(status().isOk())
				.andExpect(jsonPath("$.documentosEnRevision").value(0));
		resolver(pedidoAdulto, "versionTutorEsperada").andExpect(status().isOk())
				.andExpect(jsonPath("$.documentosEnRevision").value(0));

		assertThat(estado(delDeportista)).isEqualTo("CARGADO:true:1");
		assertThat(estado(delAdulto)).isEqualTo("CARGADO:true:1");
		assertThat(estado(historico)).isEqualTo("CARGADO:true:0");
		revisarDeportista(delDeportista, 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		revisarAdulto(delAdulto, 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
	}

	@Test
	void laEdicionFamiliarDeUnAdultoSinVerificarTambienDejaViejaLaRevision() throws Exception {
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion='DECLARADO', origen='FAMILIA', declarado_por=:u,"
				+ " verificado_por=NULL, verificado_en=NULL WHERE id=:t").param("u", cuenta).param("t", adulto).update();
		var pendiente = documento(null, adulto, "DNI_TUTOR_FRENTE", "CARGADO", true);

		mvc.perform(conCsrf(put("/api/familia/tutores/{id}", adulto), sesionFamilia()).contentType("application/json")
				.content("{\"nombre\":\"Otra\",\"apellido\":\"Ficha\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isOk());

		assertThat(estado(pendiente)).isEqualTo("CARGADO:true:1");
		revisarAdulto(pendiente, 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
	}

	@Test
	void unaRevisionEnCursoYLaEdicionTerminanConElDniOtraVezEnRevision() throws Exception {
		var doc = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "CARGADO", true);
		try (var traba = fuente.getConnection(); var s = traba.createStatement()) {
			traba.setAutoCommit(false);
			// The review keeps its document lock while it waits to write its audit row.
			s.execute("LOCK TABLE gestion_patin.auditoria IN EXCLUSIVE MODE");
			var revision = enParalelo(() -> revisarDeportista(doc, 0).andReturn());
			esperarBloqueadas(1);
			var edicion = enParalelo(() -> editarDeportista(
					"\"nombre\":\"Patinadora\",\"apellido\":\"Corregida\",\"dni\":\"31111222\"", 0).andReturn());
			esperarBloqueadas(2);
			traba.commit();
			assertThat(revision.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
			assertThat(edicion.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
		}
		assertThat(estado(doc)).isEqualTo("CARGADO:true:2");
		assertThat(detalles(DEVUELTO)).hasSize(1);
	}

	@Test
	void unaRevisionQueLlegaDuranteLaEdicionPierde() throws Exception {
		var doc = documento(null, adulto, "DNI_TUTOR_FRENTE", "CARGADO", true);
		try (var traba = fuente.getConnection(); var s = traba.createStatement()) {
			traba.setAutoCommit(false);
			s.execute("LOCK TABLE gestion_patin.auditoria IN EXCLUSIVE MODE");
			var edicion = enParalelo(() -> editarAdulto(
					"\"nombre\":\"Adulta\",\"apellido\":\"Corregida\",\"dni\":\"21111222\"", 0).andReturn());
			esperarBloqueadas(1);
			var revision = enParalelo(() -> revisarAdulto(doc, 0).andReturn());
			esperarBloqueadas(2);
			traba.commit();
			assertThat(edicion.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
			var r = revision.get(10, TimeUnit.SECONDS);
			assertThat(r.getResponse().getStatus()).isEqualTo(409);
			assertThat(cuerpo(r)).contains("EDICION_DESACTUALIZADA");
		}
		assertThat(estado(doc)).isEqualTo("CARGADO:true:1");
	}

	@Test
	void unDocumentoBloqueadoRechazaLaEdicionSinEscribirNada() throws Exception {
		var delDeportista = documento(deportista, null, "DNI_DEPORTISTA_FRENTE", "APROBADO", true);
		var delAdulto = documento(null, adulto, "DNI_TUTOR_FRENTE", "APROBADO", true);
		var antes = fotoDocumentos();
		try (var traba = fuente.getConnection(); var s = traba.createStatement()) {
			traba.setAutoCommit(false);
			s.executeQuery("SELECT id FROM gestion_patin.documento WHERE escuela_id='" + escuela + "' FOR UPDATE");
			editarDeportista("\"nombre\":\"Otra\",\"apellido\":\"Ficha\",\"dni\":\"31111222\"", 0)
					.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
			editarAdulto("\"nombre\":\"Otra\",\"apellido\":\"Ficha\",\"dni\":\"21111222\"", 0)
					.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
			traba.rollback();
		}
		assertThat(fotoDocumentos()).isEqualTo(antes);
		assertThat(estado(delDeportista)).isEqualTo("APROBADO:false:0");
		assertThat(estado(delAdulto)).isEqualTo("APROBADO:false:0");
		assertThat(detalles(DEVUELTO)).isEmpty();
	}

	private interface Pedido {
		MvcResult ejecutar() throws Exception;
	}

	private static CompletableFuture<MvcResult> enParalelo(Pedido pedido) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return pedido.ejecutar();
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private void esperarBloqueadas(int cantidad) throws InterruptedException {
		long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock'")
				.query(Integer.class).single() < cantidad) {
			assertThat(System.nanoTime()).as("blocked backends").isLessThan(limite);
			Thread.sleep(20);
		}
	}

	private ResultActions editarDeportista(String campos, int version) throws Exception {
		return mvc.perform(conCsrf(put("/api/admin/deportistas/{id}", deportista), sesion()).contentType("application/json")
				.content("{" + campos + ",\"versionEsperada\":\"" + version + "\"}"));
	}

	private ResultActions editarAdulto(String campos, int version) throws Exception {
		return mvc.perform(conCsrf(put("/api/admin/tutores/{id}", adulto), sesion()).contentType("application/json")
				.content("{" + campos + ",\"versionEsperada\":\"" + version + "\",\"versionFamiliaEsperada\":\"0\"}"));
	}

	private ResultActions revisarDeportista(UUID documento, int version) throws Exception {
		return revisar("/api/admin/deportistas/" + deportista, documento, version);
	}

	private ResultActions revisarAdulto(UUID documento, int version) throws Exception {
		return revisar("/api/admin/tutores/" + adulto, documento, version);
	}

	private ResultActions revisar(String dueno, UUID documento, int version) throws Exception {
		return mvc.perform(conCsrf(post(dueno + "/documentos/" + documento + "/revision"), sesion())
				.contentType("application/json")
				.content("{\"estado\":\"APROBADO\",\"versionEsperada\":\"" + version + "\"}"));
	}

	private String pedir(String json) throws Exception {
		var r = mvc.perform(conCsrf(post("/api/familia/solicitudes/correcciones"), sesionFamilia())
				.header("Idempotency-Key", UUID.randomUUID()).contentType("application/json").content(json))
				.andExpect(status().isCreated()).andReturn();
		return JsonPath.read(cuerpo(r), "$.id");
	}

	private ResultActions resolver(String id, String campoVersion) throws Exception {
		return mvc.perform(conCsrf(post("/api/admin/solicitudes-familiares/{id}/resolucion", id), sesion())
				.contentType("application/json").content("{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\""
						+ campoVersion + "\":\"0\",\"confirmado\":true}"));
	}

	private UUID documento(UUID delDeportista, UUID delTutor, String tipo, String estado, boolean vigente) {
		var id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,deportista_id,tutor_id,tipo,nombre_original,storage_key,
				    mime_type,tamanio_bytes,estado,vigente,cargado_por,revisado_por,revisado_en)
				VALUES (:id,:e,CAST(:d AS uuid),CAST(:t AS uuid),:tipo,'sintetico.pdf',:k,'application/pdf',1,:s,:v,:u,
				    CASE WHEN :s <> 'CARGADO' THEN CAST(:a AS uuid) END,CASE WHEN :s <> 'CARGADO' THEN now() END)
				""").param("id", id).param("e", escuela).param("d", delDeportista == null ? null : delDeportista.toString())
				.param("t", delTutor == null ? null : delTutor.toString()).param("tipo", tipo).param("k", id.toString())
				.param("s", estado).param("v", vigente).param("u", cuenta).param("a", admin).update();
		return id;
	}

	private String estado(UUID id) {
		return jdbc.sql("SELECT estado || ':' || (revisado_por IS NULL)::text || ':' || version FROM gestion_patin.documento WHERE id=:id")
				.param("id", id).query(String.class).single();
	}

	private String fila(UUID documento) {
		return jdbc.sql("SELECT row_to_json(d)::text FROM gestion_patin.documento d WHERE id=:id").param("id", documento)
				.query(String.class).single();
	}

	private String fotoDocumentos() {
		return jdbc.sql("SELECT string_agg(row_to_json(d)::text, E'\\n' ORDER BY d.id) FROM gestion_patin.documento d WHERE escuela_id=:e")
				.param("e", escuela).query(String.class).single();
	}

	private long cantidadDocumentos() {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.documento WHERE escuela_id=:e").param("e", escuela)
				.query(Long.class).single();
	}

	private String verificacion() {
		return jdbc.sql("SELECT concat_ws('|', verificacion, verificado_por, verificado_en) FROM gestion_patin.tutor WHERE id=:t")
				.param("t", adulto).query(String.class).single();
	}

	private List<String> detalles(String accion) {
		return jdbc.sql("SELECT detalle::text FROM gestion_patin.auditoria WHERE accion=:a AND escuela_id=:e")
				.param("a", accion).param("e", escuela).query(String.class).list();
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private Cookie sesionFamilia() {
		return new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0));
	}

	private MockHttpServletRequestBuilder conCsrf(MockHttpServletRequestBuilder pedido, Cookie sesion) throws Exception {
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return pedido.cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue());
	}

	private static String cuerpo(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
	}
}
