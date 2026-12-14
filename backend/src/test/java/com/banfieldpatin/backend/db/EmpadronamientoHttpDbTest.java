package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.banfieldpatin.backend.empadronamiento.RequisitosEmpadronamiento;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * U22-1 por HTTP real con PostgreSQL descartable: ciclo completo del trámite, historial escrito por V31 en la misma
 * transacción, CAS, transiciones prohibidas, requisitos consultados al marcar listo y al presentar, alcance por escuela y
 * auditoría sin la observación. El checklist real (U22-2) se prueba aparte: acá un doble controla si los requisitos están completos.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import({ SesionVigenteHttpDbTest.Soporte.class, EmpadronamientoHttpDbTest.Requisitos.class })
class EmpadronamientoHttpDbTest extends BaseDbTest {

	@TestConfiguration
	static class Requisitos {
		static final AtomicBoolean COMPLETOS = new AtomicBoolean();

		@Bean
		@Primary
		RequisitosEmpadronamiento requisitosControlados() {
			return (escuela, deportista, temporada) -> COMPLETOS.get() ? java.util.List.of() : java.util.List.of("APTO_FISICO");
		}
	}

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	@Autowired
	DataSource dataSource;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID deportista;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		Requisitos.COMPLETOS.set(false);
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22.invalid", true);
		deportista = datos.deportista(escuela, "20591001", "Persona", "Sintética");
		temporada = datos.temporada(escuela, 2027, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Sub 12", "101", "ACTIVO");
		datos.licenciaVigente(escuela, deportista, temporada, "FEDERATIVA", admin);
	}

	/**
	 * El trámite y su historial no se pueden borrar (V31), así que la escuela queda; se borran las filas del padrón interno,
	 * que otras pruebas cuentan en toda la tabla.
	 */
	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private String ruta(UUID dep, UUID temp) {
		return "/api/admin/deportistas/" + dep + "/temporadas/" + temp + "/empadronamiento";
	}

	private Cookie sesion(UUID actor, UUID esc) {
		return new Cookie("BP_SESION", tokens.emitir(actor, Rol.ADMIN, esc, null, 0));
	}

	private ResultActions abrir(UUID dep, UUID temp, UUID actor, UUID esc) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(ruta(dep, temp)).cookie(xsrf, sesion(actor, esc)).header("X-XSRF-TOKEN", xsrf.getValue()));
	}

	private ResultActions abrir() throws Exception {
		return abrir(deportista, temporada, admin, escuela);
	}

	private ResultActions transicion(UUID dep, UUID temp, UUID actor, String accion, String version, String observacion)
			throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		String json = "{\"accion\":\"" + accion + "\",\"versionEsperada\":\"" + version + "\""
				+ (observacion == null ? "" : ",\"observacion\":\"" + observacion + "\"") + "}";
		return mvc.perform(post(ruta(dep, temp) + "/transicion").cookie(xsrf, sesion(actor, escuela))
				.header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions transicion(String accion, String version, String observacion) throws Exception {
		return transicion(deportista, temporada, admin, accion, version, observacion);
	}

	private ResultActions conflicto(ResultActions r, String codigo) throws Exception {
		return r.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	private String estado() {
		return jdbc.sql("SELECT estado || ':' || version FROM gestion_patin.empadronamiento WHERE deportista_id=:d AND temporada_id=:t")
				.param("d", deportista).param("t", temporada).query(String.class).single();
	}

	private List<String> historial() {
		return jdbc.sql("""
				SELECT coalesce(h.estado_anterior, '-') || '>' || h.estado_nuevo
				FROM gestion_patin.empadronamiento_historial h JOIN gestion_patin.empadronamiento e ON e.id = h.empadronamiento_id
				WHERE e.deportista_id = :d AND e.temporada_id = :t ORDER BY h.secuencia
				""").param("d", deportista).param("t", temporada).query(String.class).list();
	}

	private long eventos(String accion) {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND accion=:a")
				.param("e", escuela).param("a", accion).query(Long.class).single();
	}

	/** Otra transacción retiene la fila: la transición no puede decidir sobre datos que se están cambiando. */
	private void conFilaTomada(String consulta, UUID id, Accion accion) throws Exception {
		try (Connection otra = dataSource.getConnection()) {
			otra.setAutoCommit(false);
			try (var toma = otra.prepareStatement(consulta)) {
				toma.setObject(1, id);
				assertThat(toma.executeQuery().next()).isTrue();
				accion.ejecutar();
			} finally {
				otra.rollback();
			}
		}
	}

	private interface Accion {
		void ejecutar() throws Exception;
	}

	@Test
	void unaFilaTomadaPorOtraOperacionEsConflictoDeConcurrenciaYNoCambiaNada() throws Exception {
		Requisitos.COMPLETOS.set(true);
		abrir().andExpect(status().isCreated());
		UUID tramite = jdbc.sql("SELECT id FROM gestion_patin.empadronamiento WHERE deportista_id=:d")
				.param("d", deportista).query(UUID.class).single();
		UUID licencia = jdbc.sql("SELECT id FROM gestion_patin.licencia WHERE deportista_id=:d")
				.param("d", deportista).query(UUID.class).single();
		UUID documento = datos.comprobante(escuela, deportista, admin);
		String antes = estado();
		// El propio trámite, el deportista (una baja), un documento (una observación) y la licencia (una anulación).
		for (var fila : List.of(java.util.Map.entry("empadronamiento", tramite), java.util.Map.entry("deportista", deportista),
				java.util.Map.entry("documento", documento), java.util.Map.entry("licencia", licencia))) {
			conFilaTomada("SELECT id FROM gestion_patin." + fila.getKey() + " WHERE id = ? FOR NO KEY UPDATE",
					fila.getValue(), () -> conflicto(transicion("MARCAR_LISTO", "0", null), "CONFLICTO_CONCURRENCIA"));
			assertThat(estado()).as(fila.getKey()).isEqualTo(antes);
		}
		transicion("MARCAR_LISTO", "0", null).andExpect(status().isOk());
	}

	@Test
	void cicloCompletoConHistorialCasYRequisitosEnCadaPaso() throws Exception {
		abrir().andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.historial.length()").value(1))
				.andExpect(jsonPath("$.historial[0].estadoAnterior").doesNotExist())
				.andExpect(jsonPath("$.historial[0].actorId").value(admin.toString()));
		conflicto(abrir(), "EMPADRONAMIENTO_YA_ABIERTO");

		// Sin checklist completo no se marca listo ni cambia nada.
		conflicto(transicion("MARCAR_LISTO", "0", null), "REQUISITOS_INCOMPLETOS");
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		Requisitos.COMPLETOS.set(true);
		transicion("MARCAR_LISTO", "0", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("LISTO_PARA_PRESENTAR")).andExpect(jsonPath("$.version").value("1"));
		conflicto(transicion("MARCAR_LISTO", "0", null), "EDICION_DESACTUALIZADA");
		conflicto(transicion("REGISTRAR_CONFIRMACION", "1", null), "TRANSICION_NO_PERMITIDA");

		// La presentación vuelve a exigir el checklist: un LISTO desactualizado no se presenta.
		Requisitos.COMPLETOS.set(false);
		conflicto(transicion("REGISTRAR_PRESENTACION", "1", null), "REQUISITOS_INCOMPLETOS");
		Requisitos.COMPLETOS.set(true);
		transicion("REGISTRAR_PRESENTACION", "1", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("PRESENTADO")).andExpect(jsonPath("$.fechaPresentacion").isNotEmpty())
				.andExpect(jsonPath("$.fechaConfirmacion").doesNotExist());

		transicion("REGISTRAR_OBSERVACION", "2", "  ").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("VALIDACION"));
		transicion("REGISTRAR_OBSERVACION", "2", "  Falta firma  ").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("OBSERVADO")).andExpect(jsonPath("$.observacion").value("Falta firma"));
		transicion("RETOMAR", "3", null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.observacion").doesNotExist());
		transicion("MARCAR_LISTO", "4", null).andExpect(status().isOk());
		transicion("REGISTRAR_PRESENTACION", "5", null).andExpect(status().isOk());
		transicion("REGISTRAR_CONFIRMACION", "6", "Confirmado por la Asociación").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("EMPADRONADO")).andExpect(jsonPath("$.fechaConfirmacion").isNotEmpty());

		// EMPADRONADO es terminal: ninguna acción lo cambia.
		for (String accion : List.of("MARCAR_LISTO", "VOLVER_A_PENDIENTE", "REGISTRAR_PRESENTACION", "REGISTRAR_CONFIRMACION",
				"RETOMAR")) {
			conflicto(transicion(accion, "7", null), "TRANSICION_NO_PERMITIDA");
		}
		conflicto(transicion("REGISTRAR_OBSERVACION", "7", "x"), "TRANSICION_NO_PERMITIDA");
		assertThat(estado()).isEqualTo("EMPADRONADO:7");
		assertThat(historial()).containsExactly("->PENDIENTE", "PENDIENTE>LISTO_PARA_PRESENTAR",
				"LISTO_PARA_PRESENTAR>PRESENTADO", "PRESENTADO>OBSERVADO", "OBSERVADO>PENDIENTE",
				"PENDIENTE>LISTO_PARA_PRESENTAR", "LISTO_PARA_PRESENTAR>PRESENTADO", "PRESENTADO>EMPADRONADO");

		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.historial.length()").value(8))
				.andExpect(jsonPath("$.historial[3].observacion").value("Falta firma"))
				.andExpect(jsonPath("$.historial[7].observacion").value("Confirmado por la Asociación"));
		assertThat(eventos("EMPADRONAMIENTO_ABIERTO")).isEqualTo(1);
		assertThat(eventos("EMPADRONAMIENTO_TRANSICIONADO")).isEqualTo(7);
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE escuela_id=:e AND (detalle::text LIKE '%Falta%' OR detalle::text LIKE '%Asociación%')
				""").param("e", escuela).query(Long.class).single()).isZero();
		assertThat(jdbc.sql("""
				SELECT detalle = jsonb_build_object('deportistaId', CAST(:d AS text), 'temporadaId', CAST(:t AS text),
				    'accion', 'REGISTRAR_CONFIRMACION', 'estadoAnterior', 'PRESENTADO', 'estadoNuevo', 'EMPADRONADO')
				FROM gestion_patin.auditoria
				WHERE escuela_id=:e AND accion='EMPADRONAMIENTO_TRANSICIONADO' ORDER BY id DESC LIMIT 1
				""").param("e", escuela).param("d", deportista.toString()).param("t", temporada.toString())
				.query(Boolean.class).single()).isTrue();
	}

	@Test
	void volverAPendienteDesdeListoYElActorDeCadaTransicionQuedaEnElHistorial() throws Exception {
		UUID otroAdmin = datos.admin(escuela, "otro@u22.invalid", true);
		Requisitos.COMPLETOS.set(true);
		abrir().andExpect(status().isCreated());
		transicion("MARCAR_LISTO", "0", null).andExpect(status().isOk());
		transicion(deportista, temporada, otroAdmin, "VOLVER_A_PENDIENTE", "1", "Revisar domicilio").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("PENDIENTE"));
		assertThat(jdbc.sql("""
				SELECT h.actor_id FROM gestion_patin.empadronamiento_historial h
				JOIN gestion_patin.empadronamiento e ON e.id = h.empadronamiento_id
				WHERE e.deportista_id = :d ORDER BY h.secuencia
				""").param("d", deportista).query(UUID.class).list()).containsExactly(admin, admin, otroAdmin);
	}

	@Test
	void cadaTemporadaTieneSuTramiteYSuHistorial() throws Exception {
		UUID otra = datos.temporada(escuela, 2026, false);
		datos.datosDeportivos(escuela, deportista, otra, "Sub 12", "102", "ACTIVO");
		datos.licenciaVigente(escuela, deportista, otra, "NACIONAL", admin);
		abrir().andExpect(status().isCreated());
		abrir(deportista, otra, admin, escuela).andExpect(status().isCreated());
		Requisitos.COMPLETOS.set(true);
		transicion(deportista, otra, admin, "MARCAR_LISTO", "0", null).andExpect(status().isOk());
		assertThat(estado()).isEqualTo("PENDIENTE:0");
		assertThat(historial()).containsExactly("->PENDIENTE");
	}

	@Test
	void precondicionesYAlcancePorEscuela() throws Exception {
		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(admin, escuela))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_NO_ENCONTRADO"));
		conflictoNoEncontrado(transicion("MARCAR_LISTO", "0", null), "EMPADRONAMIENTO_NO_ENCONTRADO");

		UUID sinPadron = datos.deportista(escuela, "20591002", "Otra", "Sintética");
		conflictoNoEncontrado(abrir(sinPadron, temporada, admin, escuela), "DEPORTISTA_TEMPORADA_NO_ENCONTRADA");
		// Quien no tiene licencia competitiva vigente no entra al circuito (recreativo), aunque esté en el padrón interno.
		UUID recreativo = datos.deportista(escuela, "20591004", "Otra", "Sintética");
		datos.datosDeportivos(escuela, recreativo, temporada, "Sub 12", "104", "ACTIVO");
		conflicto(abrir(recreativo, temporada, admin, escuela), "LICENCIA_COMPETITIVA_REQUERIDA");
		assertThat(eventos("EMPADRONAMIENTO_ABIERTO")).isZero();
		UUID inactivo = datos.deportista(escuela, "20591003", "Otra", "Sintética", false);
		conflicto(abrir(inactivo, temporada, admin, escuela), "DEPORTISTA_INACTIVO");

		UUID ajena = datos.escuela("u22-ajena-" + UUID.randomUUID());
		UUID adminAjeno = datos.admin(ajena, "admin@ajena.invalid", true);
		UUID temporadaAjena = datos.temporada(ajena, 2027, true);
		abrir().andExpect(status().isCreated());
		conflictoNoEncontrado(abrir(deportista, temporadaAjena, adminAjeno, ajena), "DEPORTISTA_NO_ENCONTRADO");
		conflictoNoEncontrado(abrir(deportista, temporadaAjena, admin, escuela), "TEMPORADA_NO_ENCONTRADA");
		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(adminAjeno, ajena))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(post(ruta(deportista, temporada) + "/transicion").cookie(xsrf, sesion(adminAjeno, ajena))
				.header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
		assertThat(historial()).containsExactly("->PENDIENTE");
		assertThat(eventos("EMPADRONAMIENTO_TRANSICIONADO")).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.empadronamiento WHERE escuela_id IN (:e, :a)")
				.param("e", escuela).param("a", ajena).query(Long.class).single()).isEqualTo(1);
	}

	private void conflictoNoEncontrado(ResultActions r, String codigo) throws Exception {
		r.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value(codigo));
	}
}
