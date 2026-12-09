package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.ObjectMapper;

/**
 * U21-BIS C5-4: the duplicate-adult rule lives twice, in {@code ReglasAutoservicioTutores} and in V29. The same matrix goes
 * through the public family endpoint that adds an adult (Java) and through the ADMIN approval of a correction (V29). Each
 * side gets its own family with the same existing adult.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.autoservicio.tutores-habilitado=true",
		"banfield.autoservicio.correcciones.habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=4", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ParidadDuplicadoAdultoHttpDbTest extends BaseDbTest {

	private enum Donde { MISMA_FAMILIA, INACTIVO, OTRA_FAMILIA }

	private record Persona(String nombre, String apellido, String dni) { }

	private record Caso(String descripcion, Persona existente, Donde donde, Persona candidata, boolean duplicado) {
		@Override
		public String toString() {
			return descripcion;
		}
	}

	private record Familia(UUID id, UUID cuenta) { }

	private static Caso caso(String descripcion, Persona existente, Persona candidata, boolean duplicado) {
		return new Caso(descripcion, existente, Donde.MISMA_FAMILIA, candidata, duplicado);
	}

	private static Persona p(String nombre, String apellido, String dni) {
		return new Persona(nombre, apellido, dni);
	}

	static Stream<Caso> matriz() {
		var base = p("Ana Maria", "Gomez", null);
		var conDni = p("Ana Maria", "Gomez", "30111222");
		return Stream.of(
				caso("same name, no DNI", base, base, true),
				caso("accent missing", p("Martín", "Peña", null), p("Martin", "Peña", null), false),
				caso("n instead of ñ", p("Martín", "Peña", null), p("Martín", "Pena", null), false),
				caso("case, accents included", p("martín", "peña", null), p("MARTÍN", "PEÑA", null), true),
				caso("outer spaces in the new data", base, p("  Ana Maria ", " Gomez  ", null), true),
				caso("outer spaces in the stored data", p("  Ana Maria ", " Gomez  ", null), base, true),
				caso("double inner space", base, p("Ana  Maria", "Gomez", null), false),
				caso("outer tabs in the new data", base, p("\tAna Maria\t", "Gomez\t", null), true),
				caso("outer tabs in the stored data", p("\tAna Maria\t", "Gomez", null), base, false),
				caso("inner tab against a space", base, p("Ana\tMaria", "Gomez", null), false),
				caso("inner tab on both sides", p("Ana\tMaria", "Gomez", null), p("Ana\tMaria", "Gomez", null), true),
				caso("same DNI, other name", conDni, p("Otra", "Persona", "30111222"), true),
				caso("dotted DNI in the new data", conDni, p("Otra", "Persona", "30.111.222"), true),
				caso("dotted DNI in the stored data", p("Ana Maria", "Gomez", "30.111.222"), p("Otra", "Persona", "30111222"),
						false),
				caso("different DNI, same name", conDni, p("Ana Maria", "Gomez", "30999888"), false),
				caso("stored DNI missing, same name", base, conDni, true),
				caso("new DNI missing, same name", conDni, base, true),
				caso("stored DNI missing, other name", base, p("Otra", "Persona", "30111222"), false),
				caso("new DNI missing, other name", conDni, p("Otra", "Persona", null), false),
				new Caso("inactive adult", conDni, Donde.INACTIVO, conDni, false),
				new Caso("adult of another family", conDni, Donde.OTRA_FAMILIA, conDni, false));
	}

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@Autowired ObjectMapper json;
	@MockitoBean AlmacenDocumentos almacen;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
			try (var s = c.createStatement()) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c5-adultos-resolucion.sql")));
			}
		}
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("paridad-" + UUID.randomUUID());
		admin = datos.admin(escuela, UUID.randomUUID() + "@paridad.invalid", true);
	}

	@AfterEach
	void limpiar() {
		for (String tabla : List.of("auditoria", "solicitud_correccion_adulto_clave", "solicitud_correccion_adulto",
				"solicitud_familiar")) {
			jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", escuela).update();
		}
		datos.limpiarEscuela(escuela);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("matriz")
	void javaYV29DecidenIgual(Caso caso) throws Exception {
		boolean enJava = porAltaFamiliar(caso);
		boolean enSql = porAprobacionAdmin(caso);

		assertThat(enJava).as("family endpoint (Java)").isEqualTo(caso.duplicado());
		assertThat(enSql).as("ADMIN approval (V29)").isEqualTo(caso.duplicado());
	}

	/**
	 * The correction request rejects a tab inside a name while the family endpoint that adds an adult accepts it, so the
	 * matrix reaches V29 with those names already stored on the corrected adult.
	 */
	@Test
	void elPedidoDeCorreccionNoAdmiteTabuladoresInternosEnElNombre() throws Exception {
		var familia = familia();
		var adulto = adulto(familia, p("Persona", "Provisoria", null));

		var r = pedir(familia, adulto, Map.of("nombre", "Ana\tMaria"));

		assertThat(r.getResponse().getStatus()).isEqualTo(400);
	}

	private boolean porAltaFamiliar(Caso caso) throws Exception {
		var familia = familia();
		sembrar(caso, familia);
		var cuerpo = new LinkedHashMap<String, String>();
		cuerpo.put("nombre", caso.candidata().nombre());
		cuerpo.put("apellido", caso.candidata().apellido());
		cuerpo.put("dni", caso.candidata().dni());

		var r = mvc.perform(conCsrf(post("/api/familia/tutores"), sesion(familia)).header("Idempotency-Key", UUID.randomUUID())
				.contentType("application/json").content(json.writeValueAsString(cuerpo))).andReturn();

		return veredicto(r, 201);
	}

	private boolean porAprobacionAdmin(Caso caso) throws Exception {
		var familia = familia();
		sembrar(caso, familia);
		var candidata = caso.candidata();
		// A name with an inner tab cannot be proposed: it is already on the record and the rest is proposed.
		boolean nombreFijo = candidata.nombre().strip().contains("\t");
		var adulto = adulto(familia, p(nombreFijo ? candidata.nombre() : "Persona", "Provisoria", null));
		var propuesta = new LinkedHashMap<String, String>();
		if (!nombreFijo) {
			propuesta.put("nombre", candidata.nombre());
		}
		propuesta.put("apellido", candidata.apellido());
		if (candidata.dni() != null) {
			propuesta.put("dni", candidata.dni());
		}
		var alta = pedir(familia, adulto, propuesta);
		assertThat(alta.getResponse().getStatus()).as(texto(alta)).isEqualTo(201);
		String id = JsonPath.read(texto(alta), "$.id");

		// The ADMIN comparison runs the Java rule over the very same identity that V29 evaluates.
		var detalle = mvc.perform(get("/api/admin/solicitudes-familiares/{id}", id).cookie(sesionAdmin())).andReturn();
		assertThat(detalle.getResponse().getStatus()).isEqualTo(200);
		List<Object> coincidencias = JsonPath.read(texto(detalle), "$.coincidencias[?(@.alcance=='FAMILIA')]");
		var r = mvc.perform(conCsrf(post("/api/admin/solicitudes-familiares/{id}/resolucion", id), sesionAdmin())
				.contentType("application/json")
				.content("{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\",\"confirmado\":true}"))
				.andReturn();
		boolean duplicado = veredicto(r, 200);

		assertThat(!coincidencias.isEmpty()).as("ADMIN comparison (Java)").isEqualTo(duplicado);
		return duplicado;
	}

	private static boolean veredicto(MvcResult r, int exito) throws Exception {
		int estado = r.getResponse().getStatus();
		if (estado == exito) {
			return false;
		}
		assertThat(estado).as(texto(r)).isEqualTo(409);
		assertThat((String) JsonPath.read(texto(r), "$.codigo")).isEqualTo("TUTOR_DUPLICADO");
		return true;
	}

	private void sembrar(Caso caso, Familia familia) {
		var existente = adulto(caso.donde() == Donde.OTRA_FAMILIA ? familia() : familia, caso.existente());
		if (caso.donde() == Donde.INACTIVO) {
			datos.desactivarTutor(existente);
		}
	}

	private Familia familia() {
		var id = datos.familia(escuela, "Sintética " + UUID.randomUUID(), true);
		return new Familia(id, datos.usuarioFamilia(escuela, id, UUID.randomUUID() + "@paridad.invalid"));
	}

	/** An adult loaded by the club with the exact text given: active, verified and without account. */
	private UUID adulto(Familia familia, Persona persona) {
		var id = datos.tutor(escuela, familia.id(), persona.nombre(), persona.apellido());
		jdbc.sql("UPDATE gestion_patin.tutor SET dni=:d WHERE id=:t").param("d", persona.dni(), java.sql.Types.VARCHAR)
				.param("t", id).update();
		return id;
	}

	private MvcResult pedir(Familia familia, UUID adulto, Map<String, String> identidad) throws Exception {
		var cuerpo = Map.of("tutorId", adulto.toString(), "tipo", "CORRECCION_IDENTIDAD_ADULTO", "identidad", identidad);
		return mvc.perform(conCsrf(post("/api/familia/solicitudes/correcciones"), sesion(familia))
				.header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
				.content(json.writeValueAsString(cuerpo))).andReturn();
	}

	private Cookie sesion(Familia familia) {
		return new Cookie("BP_SESION", tokens.emitir(familia.cuenta(), Rol.FAMILIA, escuela, familia.id(), 0));
	}

	private Cookie sesionAdmin() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T conCsrf(T peticion, Cookie sesion) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return peticion.cookie(cookie, sesion).header("X-XSRF-TOKEN", cookie.getValue());
	}

	private static String texto(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
	}
}
