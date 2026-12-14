package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** F6-2 por HTTP real con PostgreSQL descartable: convocatoria, publicación, edición publicada y cierre. */
@Tag("db")
@SpringBootTest(properties = { "banfield.competencias.habilitado=true", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ConvocatoriaHttpDbTest extends BaseDbTest {

	private static final String BASE = "/api/admin/competencias";

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	JsonMapper json;

	private final LocalDate fecha = LocalDate.now().plusDays(90);
	private final Instant limite = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.SECONDS);

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID temporada;
	private UUID ana;
	private UUID bea;
	private UUID sinFila;
	private UUID baja;
	private UUID inactivo;
	private UUID suspendido;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("f62-" + UUID.randomUUID());
		admin = datos.admin(escuela, UUID.randomUUID() + "@f6.invalid", true);
		temporada = datos.temporada(escuela, 2027, true);
		ana = atleta("31000001", "Ana", "Alvarez", true, "ACTIVO");
		bea = atleta("31000002", "Bea", "Benitez", true, "ACTIVO");
		sinFila = atleta("31000003", "Caro", "Castro", true, null);
		baja = atleta("31000004", "Dina", "Diaz", false, "ACTIVO");
		inactivo = atleta("31000005", "Eva", "Espinoza", true, "INACTIVO");
		suspendido = atleta("31000006", "Flor", "Funes", true, "SUSPENDIDO");
	}

	private UUID atleta(String dni, String nombre, String apellido, boolean activo, String estadoDeportivo) {
		UUID id = datos.deportista(escuela, dni, nombre, apellido, activo);
		if (estadoDeportivo != null) {
			jdbc.sql("""
					INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id, estado_deportivo)
					VALUES (:e, :d, :t, :estado)
					""").param("e", escuela).param("d", id).param("t", temporada).param("estado", estadoDeportivo).update();
		}
		return id;
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private ResultActions escribir(MockHttpServletRequestBuilder pedido, String cuerpo) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		MockHttpServletRequestBuilder conSesion = pedido.cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue());
		return mvc.perform(cuerpo == null ? conSesion : conSesion.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private JsonNode cuerpo(ResultActions resultado) throws Exception {
		return json.readTree(resultado.andReturn().getResponse().getContentAsString());
	}

	private JsonNode leer(String ruta) throws Exception {
		return cuerpo(mvc.perform(get(ruta).cookie(sesion())).andExpect(status().isOk()));
	}

	private String competencia(Instant plazo, String extra) {
		return "{\"temporadaId\":\"" + temporada + "\",\"nombre\":\"Copa\",\"tipo\":\"APM\",\"lugar\":\"San Pedro\","
				+ "\"fecha\":\"" + fecha + "\",\"fechaLimiteConfirmacion\":\"" + plazo + "\"" + extra + "}";
	}

	private String crear(Instant plazo) throws Exception {
		return cuerpo(escribir(post(BASE), competencia(plazo, "")).andExpect(status().isCreated())).path("id").asString();
	}

	private static String version(long v) {
		return "{\"versionEsperada\":\"" + v + "\"}";
	}

	private static String ids(UUID... ids) {
		return "{\"deportistaIds\":[\"" + String.join("\",\"", java.util.Arrays.stream(ids).map(UUID::toString).toList())
				+ "\"]}";
	}

	private ResultActions transicion(String id, String accion, String cuerpo) throws Exception {
		return escribir(post(BASE + "/" + id + "/" + accion), cuerpo);
	}

	private String convocatoria(String id, UUID deportista) throws Exception {
		for (JsonNode fila : leer(BASE + "/" + id + "/convocatorias").path("contenido")) {
			if (fila.path("deportistaId").asString().equals(deportista.toString())) {
				return fila.path("id").asString();
			}
		}
		throw new AssertionError("sin convocatoria");
	}

	private ResultActions desconvocar(String id, String convocatoria, long version, String motivo) throws Exception {
		return escribir(post(BASE + "/" + id + "/convocatorias/" + convocatoria + "/desconvocar"),
				"{\"versionEsperada\":\"" + version + "\"" + (motivo == null ? "" : ",\"motivo\":\"" + motivo + "\"") + "}");
	}

	@Test
	void candidatosYConvocatoriaMasivaInformanLosSalteadosYNoDuplican() throws Exception {
		String id = crear(limite);
		JsonNode candidatos = leer(BASE + "/" + id + "/candidatos?size=100");
		assertThat(candidatos.path("totalElementos").asInt()).isEqualTo(6);
		assertThat(candidatos.path("contenido").toString()).doesNotContain("31000001").doesNotContainIgnoringCase("dni");
		assertThat(candidatos.path("contenido").valueStream()
				.map(c -> c.path("apellido").asString() + ":" + c.path("elegible").asBoolean() + ":" + c.path("motivo").asString(""))
				.toList()).containsExactly("Alvarez:true:", "Benitez:true:", "Castro:false:SIN_TEMPORADA",
						"Diaz:false:DEPORTISTA_INACTIVO", "Espinoza:false:ESTADO_INACTIVO", "Funes:false:ESTADO_SUSPENDIDO");

		JsonNode seleccion = cuerpo(transicion(id, "convocatorias", ids(ana, suspendido)).andExpect(status().isOk()));
		assertThat(seleccion.path("convocados").toString()).isEqualTo("[\"" + ana + "\"]");
		assertThat(seleccion.path("omitidos").get(0).path("motivo").asString()).isEqualTo("ESTADO_SUSPENDIDO");
		JsonNode todos = cuerpo(transicion(id, "convocatorias/todos", null).andExpect(status().isOk()));
		assertThat(todos.path("convocados").toString()).isEqualTo("[\"" + bea + "\"]");
		assertThat(todos.path("yaConvocados").toString()).isEqualTo("[\"" + ana + "\"]");
		assertThat(todos.path("omitidos").size()).isEqualTo(4);
		JsonNode repetida = cuerpo(transicion(id, "convocatorias/todos", null).andExpect(status().isOk()));
		assertThat(repetida.path("convocados").size()).isZero();
		assertThat(repetida.path("yaConvocados").size()).isEqualTo(2);

		JsonNode lista = leer(BASE + "/" + id + "/convocatorias");
		assertThat(lista.path("totalElementos").asInt()).isEqualTo(2);
		assertThat(lista.path("contenido").get(0).path("estado").asString()).isEqualTo("SIN_RESPONDER");
		assertThat(lista.path("contenido").get(0).path("version").asString()).isEqualTo("0");
		transicion(id, "convocatorias", ids(ana, UUID.randomUUID())).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
	}

	@Test
	void publicarEditarDesconvocarYCerrar() throws Exception {
		String id = crear(limite);
		transicion(id, "publicar", version(0)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_SIN_CONVOCADOS"));
		transicion(id, "cerrar", version(0)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("TRANSICION_NO_PERMITIDA"));
		transicion(id, "convocatorias", ids(ana)).andExpect(status().isOk());
		String deAna = convocatoria(id, ana);
		// En borrador se quita sin motivo y volver a convocar reutiliza la fila.
		desconvocar(id, deAna, 0, null).andExpect(status().isOk());
		assertThat(leer(BASE + "/" + id + "/convocatorias").path("totalElementos").asInt()).isZero();
		desconvocar(id, deAna, 1, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("CONVOCATORIA_NO_VIGENTE"));
		assertThat(cuerpo(transicion(id, "convocatorias", ids(ana))).path("reconvocados").size()).isOne();
		transicion(id, "publicar", version(5)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		transicion(id, "publicar", version(0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ABIERTA"))
				.andExpect(jsonPath("$.version").value("1"));

		// Publicada: no queda sin convocados y desconvocar exige motivo.
		desconvocar(id, deAna, 2, "Lesión").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_SIN_CONVOCADOS"));
		transicion(id, "convocatorias", ids(bea)).andExpect(status().isOk());
		desconvocar(id, deAna, 0, "Lesión").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		desconvocar(id, deAna, 2, null).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0].campo").value("motivo"));
		desconvocar(id, deAna, 2, "Lesión").andExpect(status().isOk());

		// S6: se editan los datos permitidos, las respuestas se conservan y el historial muestra el cambio.
		jdbc.sql("""
				UPDATE gestion_patin.inscripcion_competencia SET estado = 'PARTICIPA', observaciones = 'Por teléfono',
				    version = version + 1, actualizado_por = :a WHERE competencia_id = CAST(:c AS uuid) AND deportista_id = :d
				""").param("a", admin).param("c", id).param("d", bea).update();
		escribir(put(BASE + "/" + id), competencia(limite, ",\"versionEsperada\":\"1\",\"motivoCambio\":\"Cambio de sede\"")
				.replace("San Pedro", "Baradero")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value("2"));
		assertThat(leer(BASE + "/" + id + "/convocatorias").path("contenido").get(0).path("estado").asString())
				.isEqualTo("PARTICIPA");
		JsonNode cambio = leer(BASE + "/" + id + "/historial").path("contenido").get(0);
		assertThat(cambio.path("campo").asString()).isEqualTo("lugar");
		assertThat(cambio.path("valorAnterior").asString()).isEqualTo("San Pedro");
		assertThat(cambio.path("valorNuevo").asString()).isEqualTo("Baradero");
		assertThat(cambio.path("motivo").asString()).isEqualTo("Cambio de sede");
		assertThat(cambio.path("ocurridoEn").asString()).isNotBlank();
		escribir(put(BASE + "/" + id), competencia(limite, ",\"versionEsperada\":\"2\",\"motivoCambio\":\"Cambio de sede\""))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles[0].campo").value("motivoCambio"));
		escribir(put(BASE + "/" + id), competencia(limite, ",\"versionEsperada\":\"2\"").replace("APM", "NACIONAL"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CAMPO_NO_EDITABLE"));

		transicion(id, "cerrar", version(2)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CERRADA"));
		escribir(put(BASE + "/" + id), competencia(limite, ",\"versionEsperada\":\"3\""))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
		transicion(id, "convocatorias", ids(ana)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
		transicion(id, "convocatorias/todos", null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
		desconvocar(id, convocatoria(id, bea), 1, "x").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
		transicion(id, "finalizar", version(3)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("FINALIZADA"));
		transicion(id, "cancelar", "{\"versionEsperada\":\"4\",\"motivo\":\"x\"}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("TRANSICION_NO_PERMITIDA"));
		assertThat(jdbc.sql("SELECT accion FROM gestion_patin.auditoria WHERE recurso_id = CAST(:id AS uuid) ORDER BY id")
				.param("id", id).query(String.class).list()).contains("COMPETENCIA_CONVOCATORIA",
						"COMPETENCIA_DESCONVOCATORIA", "COMPETENCIA_PUBLICADA", "COMPETENCIA_CERRADA", "COMPETENCIA_FINALIZADA");
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria WHERE recurso_id = CAST(:id AS uuid)
				AND (detalle::text ILIKE '%Lesión%' OR detalle::text ILIKE '%sede%' OR detalle::text ILIKE '%Benitez%')
				""").param("id", id).query(Long.class).single()).isZero();
	}

	@Test
	void publicarExigeUnLimiteFuturoYCancelarExigeMotivo() throws Exception {
		String id = crear(Instant.now().minusSeconds(60));
		transicion(id, "convocatorias", ids(ana)).andExpect(status().isOk());
		transicion(id, "publicar", version(0)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("FECHA_LIMITE_VENCIDA"));
		transicion(id, "cancelar", version(0)).andExpect(status().isBadRequest());
		transicion(id, "cancelar", "{\"versionEsperada\":\"0\",\"motivo\":\"Lluvia\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("CANCELADA"));
		assertThat(leer(BASE + "/" + id + "/historial").path("contenido").get(0).path("motivo").asString()).isEqualTo("Lluvia");
		transicion(id, "convocatorias", ids(bea)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
	}
}
