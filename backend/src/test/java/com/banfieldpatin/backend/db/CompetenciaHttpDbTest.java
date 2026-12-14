package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import tools.jackson.databind.json.JsonMapper;

/** F6-1 por HTTP real con PostgreSQL descartable: alta, edición con CAS, listado, alcance por escuela y auditoría. */
@Tag("db")
@SpringBootTest(properties = { "banfield.competencias.habilitado=true", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class CompetenciaHttpDbTest extends BaseDbTest {

	private static final String BASE = "/api/admin/competencias";

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	JsonMapper json;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("f6-" + UUID.randomUUID());
		admin = datos.admin(escuela, UUID.randomUUID() + "@f6.invalid", true);
		temporada = datos.temporada(escuela, 2027, true);
	}

	private Cookie sesion(UUID actor, UUID esc) {
		return new Cookie("BP_SESION", tokens.emitir(actor, Rol.ADMIN, esc, null, 0));
	}

	private ResultActions escribir(MockHttpServletRequestBuilder pedido, String cuerpo, UUID actor, UUID esc)
			throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(pedido.cookie(xsrf, sesion(actor, esc)).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private static String cuerpo(UUID temporadaId, String nombre, String limite, String extra) {
		return "{\"temporadaId\":\"" + temporadaId + "\",\"nombre\":\"" + nombre + "\",\"tipo\":\"NACIONAL\","
				+ "\"lugar\":\"San Pedro\",\"fecha\":\"2027-05-10\",\"fechaLimiteConfirmacion\":\"" + limite + "\"" + extra + "}";
	}

	private String crear(String nombre) throws Exception {
		String respuesta = escribir(post(BASE), cuerpo(temporada, nombre, "2027-05-10T23:59:59.999999999-03:00", ""), admin,
				escuela).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("BORRADOR"))
				.andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.temporadaAnio").value(2027))
				// Se trunca a microsegundos: nunca salta al día siguiente.
				.andExpect(jsonPath("$.fechaLimiteConfirmacion").value("2027-05-11T02:59:59.999999Z"))
				.andReturn().getResponse().getContentAsString();
		return json.readTree(respuesta).path("id").asString();
	}

	@Test
	void altaEdicionConCasListadoHistorialYAuditoria() throws Exception {
		String id = crear("Copa Uno");
		String limite = "2027-05-01T12:00:00Z";
		escribir(put(BASE + "/" + id), cuerpo(temporada, "Copa Dos", limite, ",\"versionEsperada\":\"0\""), admin, escuela)
				.andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.nombre").value("Copa Dos"));
		escribir(put(BASE + "/" + id), cuerpo(temporada, "Copa Tres", limite, ",\"versionEsperada\":\"0\""), admin, escuela)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		escribir(post(BASE), cuerpo(temporada, "Copa", "2027-05-11T00:00:00-03:00", ""), admin, escuela)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"))
				.andExpect(jsonPath("$.detalles[0].campo").value("fechaLimiteConfirmacion"));

		mvc.perform(get(BASE).param("temporadaId", temporada.toString()).param("estado", "BORRADOR")
				.cookie(sesion(admin, escuela))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.contenido[0].id").value(id));
		mvc.perform(get(BASE).param("estado", "ABIERTA").cookie(sesion(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElementos").value(0));
		mvc.perform(get(BASE + "/" + id).cookie(sesion(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.nombre").value("Copa Dos"));

		assertThat(jdbc.sql("""
				SELECT campo FROM gestion_patin.competencia_historial WHERE competencia_id = CAST(:id AS uuid) ORDER BY secuencia
				""").param("id", id).query(String.class).list())
				.containsExactly("estado", "nombre", "fecha_limite_confirmacion");
		assertThat(jdbc.sql("""
				SELECT accion FROM gestion_patin.auditoria WHERE recurso_id = CAST(:id AS uuid) ORDER BY id
				""").param("id", id).query(String.class).list())
				.containsExactly("COMPETENCIA_CREADA", "COMPETENCIA_ACTUALIZADA");
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE recurso_id = CAST(:id AS uuid) AND (detalle::text ILIKE '%Copa%' OR detalle::text ILIKE '%San Pedro%')
				""").param("id", id).query(Long.class).single()).isZero();
	}

	@Test
	void otraEscuelaNoVeNiTocaYSoloElBorradorSinConvocadosCambiaDeTemporada() throws Exception {
		String id = crear("Copa");
		UUID ajena = datos.escuela("f6-ajena-" + UUID.randomUUID());
		UUID adminAjeno = datos.admin(ajena, UUID.randomUUID() + "@f6.invalid", true);
		UUID temporadaAjena = datos.temporada(ajena, 2027, true);
		String limite = "2027-05-01T12:00:00Z";

		mvc.perform(get(BASE + "/" + id).cookie(sesion(adminAjeno, ajena))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_ENCONTRADA"));
		mvc.perform(get(BASE).cookie(sesion(adminAjeno, ajena))).andExpect(jsonPath("$.totalElementos").value(0));
		mvc.perform(get(BASE).param("temporadaId", temporada.toString()).cookie(sesion(adminAjeno, ajena)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("TEMPORADA_NO_ENCONTRADA"));
		escribir(put(BASE + "/" + id), cuerpo(temporadaAjena, "Copa", limite, ",\"versionEsperada\":\"0\""), adminAjeno, ajena)
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_ENCONTRADA"));
		escribir(post(BASE), cuerpo(temporadaAjena, "Copa", limite, ""), admin, escuela).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("TEMPORADA_NO_ENCONTRADA"));

		UUID otraTemporada = datos.temporada(escuela, 2028, false);
		UUID deportista = datos.deportista(escuela, "20594201", "Persona", "Sintética");
		UUID inscripcion = jdbc.sql("""
				INSERT INTO gestion_patin.inscripcion_competencia (escuela_id, competencia_id, deportista_id, actualizado_por)
				VALUES (:e, CAST(:c AS uuid), :d, :a) RETURNING id
				""").param("e", escuela).param("c", id).param("d", deportista).param("a", admin).query(UUID.class).single();
		escribir(put(BASE + "/" + id), cuerpo(otraTemporada, "Copa", limite, ",\"versionEsperada\":\"0\""), admin, escuela)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("COMPETENCIA_CON_CONVOCADOS"));
		assertThat(inscripcion).isNotNull();

		jdbc.sql("""
				UPDATE gestion_patin.competencia SET estado = 'ABIERTA', version = 1, actualizado_por = :a WHERE id = CAST(:c AS uuid)
				""").param("a", admin).param("c", id).update();
		escribir(put(BASE + "/" + id), cuerpo(temporada, "Copa", limite, ",\"versionEsperada\":\"1\""), admin, escuela)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("COMPETENCIA_NO_EDITABLE"));
	}
}
