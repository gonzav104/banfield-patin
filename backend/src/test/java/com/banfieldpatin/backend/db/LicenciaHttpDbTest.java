package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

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

import com.banfieldpatin.backend.licencias.PagosLicencia;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * U22-3 por HTTP real con PostgreSQL descartable: alta de una sola licencia vigente, estados con historial escrito por V32,
 * CAS, cambio Federativa -> Nacional que no sustituye la vigente hasta que la nueva está aprobada y pagada, conservación de
 * la anterior, altas simultáneas, alcance por escuela y auditoría sin la observación. Los pagos llegan en U22-7a: acá un
 * doble controla si la licencia figura pagada.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=4",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import({ SesionVigenteHttpDbTest.Soporte.class, LicenciaHttpDbTest.Pagos.class })
class LicenciaHttpDbTest extends BaseDbTest {

	@TestConfiguration
	static class Pagos {
		static final AtomicBoolean PAGADA = new AtomicBoolean();
		static final List<UUID> CONSULTADAS = new CopyOnWriteArrayList<>();

		@Bean
		@Primary
		PagosLicencia pagosControlados() {
			return (escuela, licencia) -> {
				CONSULTADAS.add(licencia);
				return PAGADA.get();
			};
		}
	}

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID deportista;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		Pagos.PAGADA.set(false);
		Pagos.CONSULTADAS.clear();
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-3-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-3.invalid", true);
		deportista = datos.deportista(escuela, "20593001", "Persona", "Sintética");
		temporada = datos.temporada(escuela, 2027, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Sub 12", "301", "ACTIVO");
	}

	/** Las licencias y su historial no se pueden borrar (V32); se borra el padrón interno, que otras pruebas cuentan entero. */
	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private String ruta(UUID dep, UUID temp) {
		return "/api/admin/deportistas/" + dep + "/temporadas/" + temp + "/licencias";
	}

	private Cookie sesion(UUID actor, UUID esc) {
		return new Cookie("BP_SESION", tokens.emitir(actor, Rol.ADMIN, esc, null, 0));
	}

	private ResultActions enviar(String destino, String json, UUID actor, UUID esc) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(destino).cookie(xsrf, sesion(actor, esc)).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions registrar(String tipo) throws Exception {
		return enviar(ruta(deportista, temporada), "{\"tipo\":\"" + tipo + "\"}", admin, escuela);
	}

	private ResultActions cambio(String tipo) throws Exception {
		return enviar(ruta(deportista, temporada) + "/cambio", "{\"tipo\":\"" + tipo + "\"}", admin, escuela);
	}

	private ResultActions transicion(UUID licencia, String accion, String version, String observacion) throws Exception {
		return enviar(ruta(deportista, temporada) + "/" + licencia + "/transicion", "{\"accion\":\"" + accion
				+ "\",\"versionEsperada\":\"" + version + "\"" + (observacion == null ? "" : ",\"observacion\":\"" + observacion + "\"")
				+ "}", admin, escuela);
	}

	private ResultActions efectivizar(UUID licencia, String version) throws Exception {
		return enviar(ruta(deportista, temporada) + "/" + licencia + "/efectivizar", "{\"versionEsperada\":\"" + version + "\"}",
				admin, escuela);
	}

	private ResultActions cancelar(UUID licencia, String version, String motivo, Boolean confirmacion) throws Exception {
		return enviar(ruta(deportista, temporada) + "/" + licencia + "/cancelar", "{\"versionEsperada\":\"" + version + "\""
				+ (motivo == null ? "" : ",\"motivo\":\"" + motivo + "\"")
				+ (confirmacion == null ? "" : ",\"confirmacion\":" + confirmacion) + "}", admin, escuela);
	}

	private static ResultActions conflicto(ResultActions r, String codigo) throws Exception {
		return r.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	private static ResultActions noEncontrado(ResultActions r, String codigo) throws Exception {
		return r.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	private UUID id(ResultActions r) throws Exception {
		return UUID.fromString(com.jayway.jsonpath.JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id"));
	}

	private List<String> licencias() {
		return jdbc.sql("""
				SELECT tipo || ':' || estado || ':' || situacion || ':' || version FROM gestion_patin.licencia
				WHERE deportista_id = :d AND temporada_id = :t ORDER BY creado_en, id
				""").param("d", deportista).param("t", temporada).query(String.class).list();
	}

	private long eventos(String accion) {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND accion=:a")
				.param("e", escuela).param("a", accion).query(Long.class).single();
	}

	@Test
	void unaSolaLicenciaVigenteConSusEstadosEHistorial() throws Exception {
		UUID federativa = id(registrar("FEDERATIVA").andExpect(status().isCreated())
				.andExpect(jsonPath("$.tipo").value("FEDERATIVA")).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.situacion").value("VIGENTE")).andExpect(jsonPath("$.version").value("0"))
				.andExpect(jsonPath("$.historial.length()").value(1))
				.andExpect(jsonPath("$.historial[0].actorId").value(admin.toString())));
		conflicto(registrar("FEDERATIVA"), "LICENCIA_YA_REGISTRADA");
		conflicto(registrar("NACIONAL"), "LICENCIA_YA_REGISTRADA");

		conflicto(transicion(federativa, "APROBAR", "0", null), "TRANSICION_NO_PERMITIDA");
		transicion(federativa, "SOLICITAR", "0", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("SOLICITADA")).andExpect(jsonPath("$.fechaSolicitud").isNotEmpty());
		conflicto(transicion(federativa, "SOLICITAR", "0", null), "EDICION_DESACTUALIZADA");
		transicion(federativa, "OBSERVAR", "1", "  ").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("VALIDACION"));
		transicion(federativa, "OBSERVAR", "1", "  Falta firma  ").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.observacion").value("Falta firma"));
		transicion(federativa, "REENVIAR_SOLICITUD", "2", null).andExpect(status().isOk());
		transicion(federativa, "APROBAR", "3", null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.fechaAprobacion").isNotEmpty());
		for (String accion : List.of("SOLICITAR", "APROBAR", "REENVIAR_SOLICITUD")) {
			conflicto(transicion(federativa, accion, "4", null), "TRANSICION_NO_PERMITIDA");
		}
		assertThat(licencias()).containsExactly("FEDERATIVA:APROBADA:VIGENTE:4");

		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.licencias.length()").value(1))
				.andExpect(jsonPath("$.licencias[0].historial.length()").value(5))
				.andExpect(jsonPath("$.licencias[0].historial[2].observacion").value("Falta firma"));
		assertThat(eventos("LICENCIA_REGISTRADA")).isEqualTo(1);
		assertThat(eventos("LICENCIA_TRANSICIONADA")).isEqualTo(4);
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND detalle::text LIKE '%Falta%'")
				.param("e", escuela).query(Long.class).single()).isZero();
	}

	@Test
	void elCambioANacionalNoSustituyeLaVigenteHastaQueLaNuevaEstaAprobadaYPagada() throws Exception {
		UUID federativa = id(registrar("FEDERATIVA"));
		enviar("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/empadronamiento", "{}", admin, escuela)
				.andExpect(status().isCreated());
		conflicto(cambio("FEDERATIVA"), "CAMBIO_LICENCIA_NO_PERMITIDO");
		UUID nacional = id(cambio("NACIONAL").andExpect(status().isCreated()).andExpect(jsonPath("$.tipo").value("NACIONAL"))
				.andExpect(jsonPath("$.situacion").value("PENDIENTE_REEMPLAZO"))
				.andExpect(jsonPath("$.reemplazaA").value(federativa.toString())));
		conflicto(cambio("NACIONAL"), "CAMBIO_LICENCIA_EN_CURSO");

		// La vigente sigue siéndolo y admite sus propias transiciones mientras el cambio está en curso.
		transicion(federativa, "SOLICITAR", "0", null).andExpect(status().isOk());
		transicion(federativa, "OBSERVAR", "1", "Pendiente").andExpect(status().isOk());

		conflicto(efectivizar(nacional, "0"), "LICENCIA_NO_APROBADA");
		transicion(nacional, "SOLICITAR", "0", null).andExpect(status().isOk());
		transicion(nacional, "APROBAR", "1", null).andExpect(status().isOk());
		conflicto(efectivizar(nacional, "1"), "EDICION_DESACTUALIZADA");
		conflicto(efectivizar(federativa, "2"), "TRANSICION_NO_PERMITIDA");
		// Sin pago completo confirmado no se sustituye nada.
		conflicto(efectivizar(nacional, "2"), "PAGO_LICENCIA_INCOMPLETO");
		assertThat(Pagos.CONSULTADAS).containsExactly(nacional);
		assertThat(licencias()).containsExactly("FEDERATIVA:OBSERVADA:VIGENTE:2", "NACIONAL:APROBADA:PENDIENTE_REEMPLAZO:2");

		Pagos.PAGADA.set(true);
		efectivizar(nacional, "2").andExpect(status().isOk()).andExpect(jsonPath("$.licencias.length()").value(2))
				.andExpect(jsonPath("$.licencias[0].situacion").value("REEMPLAZADA"))
				.andExpect(jsonPath("$.licencias[1].situacion").value("VIGENTE"));
		// La anterior se conserva con su estado, su observación y su historial; la nueva es la única vigente.
		assertThat(licencias()).containsExactly("FEDERATIVA:OBSERVADA:REEMPLAZADA:3", "NACIONAL:APROBADA:VIGENTE:3");
		assertThat(jdbc.sql("SELECT observaciones FROM gestion_patin.licencia WHERE id = :id").param("id", federativa)
				.query(String.class).single()).isEqualTo("Pendiente");
		assertThat(jdbc.sql("""
				SELECT coalesce(situacion_anterior, '-') || '>' || situacion_nueva FROM gestion_patin.licencia_historial
				WHERE licencia_id = :id ORDER BY secuencia
				""").param("id", federativa).query(String.class).list())
				.containsExactly("->VIGENTE", "VIGENTE>VIGENTE", "VIGENTE>VIGENTE", "VIGENTE>REEMPLAZADA");
		// El reemplazo no hereda en el historial la observación del último cambio de estado.
		assertThat(jdbc.sql("""
				SELECT coalesce(observacion, '-') FROM gestion_patin.licencia_historial WHERE licencia_id = :id ORDER BY secuencia
				""").param("id", federativa).query(String.class).list()).containsExactly("-", "-", "Pendiente", "-");

		conflicto(transicion(federativa, "REENVIAR_SOLICITUD", "3", null), "TRANSICION_NO_PERMITIDA");
		conflicto(efectivizar(nacional, "3"), "TRANSICION_NO_PERMITIDA");
		conflicto(cambio("NACIONAL"), "CAMBIO_LICENCIA_NO_PERMITIDO");
		// El trámite abierto con la Federativa sigue intacto.
		assertThat(jdbc.sql("SELECT estado FROM gestion_patin.empadronamiento WHERE deportista_id = :d AND temporada_id = :t")
				.param("d", deportista).param("t", temporada).query(String.class).single()).isEqualTo("PENDIENTE");
		assertThat(eventos("LICENCIA_CAMBIO_SOLICITADO")).isEqualTo(1);
		assertThat(eventos("LICENCIA_CAMBIO_EFECTIVIZADO")).isEqualTo(1);
		assertThat(jdbc.sql("""
				SELECT detalle = jsonb_build_object('deportistaId', CAST(:d AS text), 'temporadaId', CAST(:t AS text),
				    'tipo', 'NACIONAL', 'licenciaAnteriorId', CAST(:f AS text))
				FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion = 'LICENCIA_CAMBIO_EFECTIVIZADO'
				""").param("e", escuela).param("d", deportista.toString()).param("t", temporada.toString())
				.param("f", federativa.toString()).query(Boolean.class).single()).isTrue();
	}

	@Test
	void unaSolicitudDeCambioPendienteSeCancelaConMotivoYConfirmacionYPuedeVolverAPedirse() throws Exception {
		UUID federativa = id(registrar("FEDERATIVA"));
		UUID nacional = id(cambio("NACIONAL"));
		// Motivo y confirmación explícita son obligatorios.
		cancelar(nacional, "0", "Desistió", null).andExpect(status().isBadRequest());
		cancelar(nacional, "0", "Desistió", false).andExpect(status().isBadRequest());
		cancelar(nacional, "0", null, true).andExpect(status().isBadRequest());
		cancelar(nacional, "0", "   ", true).andExpect(status().isBadRequest());
		// Con pago confirmado no se cancela (no hay devoluciones).
		Pagos.PAGADA.set(true);
		conflicto(cancelar(nacional, "0", "Desistió", true), "CAMBIO_LICENCIA_NO_CANCELABLE");
		Pagos.PAGADA.set(false);
		conflicto(cancelar(federativa, "0", "Desistió", true), "TRANSICION_NO_PERMITIDA");
		conflicto(cancelar(nacional, "1", "Desistió", true), "EDICION_DESACTUALIZADA");
		assertThat(licencias()).containsExactly("FEDERATIVA:PENDIENTE:VIGENTE:0", "NACIONAL:PENDIENTE:PENDIENTE_REEMPLAZO:0");

		cancelar(nacional, "0", "  El entrenador desistió  ", true).andExpect(status().isOk())
				.andExpect(jsonPath("$.licencias.length()").value(2))
				.andExpect(jsonPath("$.licencias[0].situacion").value("VIGENTE"))
				.andExpect(jsonPath("$.licencias[1].situacion").value("CANCELADA"))
				.andExpect(jsonPath("$.licencias[1].observacion").value("El entrenador desistió"));
		assertThat(licencias()).containsExactly("FEDERATIVA:PENDIENTE:VIGENTE:0", "NACIONAL:PENDIENTE:CANCELADA:1");
		assertThat(jdbc.sql("SELECT observacion FROM gestion_patin.licencia_historial WHERE licencia_id = :id ORDER BY secuencia DESC LIMIT 1")
				.param("id", nacional).query(String.class).single()).isEqualTo("El entrenador desistió");
		conflicto(cancelar(nacional, "1", "Otra vez", true), "TRANSICION_NO_PERMITIDA");
		conflicto(transicion(nacional, "SOLICITAR", "1", null), "TRANSICION_NO_PERMITIDA");
		conflicto(efectivizar(nacional, "1"), "TRANSICION_NO_PERMITIDA");

		// Se vuelve a pedir; una solicitud ya presentada a la federación no se cancela.
		UUID otra = id(cambio("NACIONAL").andExpect(status().isCreated()));
		transicion(otra, "SOLICITAR", "0", null).andExpect(status().isOk());
		conflicto(cancelar(otra, "1", "Tarde", true), "CAMBIO_LICENCIA_NO_CANCELABLE");
		assertThat(eventos("LICENCIA_CAMBIO_CANCELADO")).isEqualTo(1);
		assertThat(jdbc.sql("""
				SELECT detalle = jsonb_build_object('deportistaId', CAST(:d AS text), 'temporadaId', CAST(:t AS text),
				    'tipo', 'NACIONAL', 'licenciaAnteriorId', CAST(:f AS text))
				FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion = 'LICENCIA_CAMBIO_CANCELADO'
				""").param("e", escuela).param("d", deportista.toString()).param("t", temporada.toString())
				.param("f", federativa.toString()).query(Boolean.class).single()).isTrue();
	}

	@Test
	void dosCancelacionesSimultaneasCancelanUnaSolaVez() throws Exception {
		id(registrar("FEDERATIVA"));
		UUID nacional = id(cambio("NACIONAL"));
		var listos = new CountDownLatch(1);
		var pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> resultados = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				resultados.add(pool.submit(() -> {
					listos.await();
					return cancelar(nacional, "0", "Desistió", true).andReturn().getResponse().getStatus();
				}));
			}
			listos.countDown();
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> r : resultados) {
				estados.add(r.get());
			}
			assertThat(estados).containsExactlyInAnyOrder(200, 409);
		} finally {
			pool.shutdownNow();
		}
		assertThat(eventos("LICENCIA_CAMBIO_CANCELADO")).isEqualTo(1);
		assertThat(licencias()).containsExactly("FEDERATIVA:PENDIENTE:VIGENTE:0", "NACIONAL:PENDIENTE:CANCELADA:1");
	}

	@Test
	void dosAltasSimultaneasDejanUnaSolaLicenciaVigente() throws Exception {
		var listos = new CountDownLatch(1);
		var pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> resultados = new ArrayList<>();
			for (String tipo : List.of("FEDERATIVA", "NACIONAL")) {
				Callable<Integer> alta = () -> {
					listos.await();
					return registrar(tipo).andReturn().getResponse().getStatus();
				};
				resultados.add(pool.submit(alta));
			}
			listos.countDown();
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> r : resultados) {
				estados.add(r.get());
			}
			assertThat(estados).containsExactlyInAnyOrder(201, 409);
		} finally {
			pool.shutdownNow();
		}
		assertThat(licencias()).hasSize(1);
		assertThat(eventos("LICENCIA_REGISTRADA")).isEqualTo(1);
	}

	@Test
	void precondicionesYAlcancePorEscuela() throws Exception {
		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(admin, escuela))).andExpect(status().isOk())
				.andExpect(jsonPath("$.licencias.length()").value(0));
		noEncontrado(cambio("NACIONAL"), "LICENCIA_NO_ENCONTRADA");
		noEncontrado(transicion(UUID.randomUUID(), "SOLICITAR", "0", null), "LICENCIA_NO_ENCONTRADA");
		noEncontrado(efectivizar(UUID.randomUUID(), "0"), "LICENCIA_NO_ENCONTRADA");

		UUID sinPadron = datos.deportista(escuela, "20593002", "Otra", "Sintética");
		noEncontrado(enviar(ruta(sinPadron, temporada), "{\"tipo\":\"FEDERATIVA\"}", admin, escuela),
				"DEPORTISTA_TEMPORADA_NO_ENCONTRADA");
		UUID inactivo = datos.deportista(escuela, "20593003", "Otra", "Sintética", false);
		conflicto(enviar(ruta(inactivo, temporada), "{\"tipo\":\"FEDERATIVA\"}", admin, escuela), "DEPORTISTA_INACTIVO");

		UUID federativa = id(registrar("FEDERATIVA"));
		// La licencia de otro deportista no se alcanza por la ruta de este.
		UUID otro = datos.deportista(escuela, "20593004", "Otra", "Sintética");
		datos.datosDeportivos(escuela, otro, temporada, "Sub 12", "304", "ACTIVO");
		noEncontrado(enviar(ruta(otro, temporada) + "/" + federativa + "/transicion",
				"{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}", admin, escuela), "LICENCIA_NO_ENCONTRADA");

		UUID ajena = datos.escuela("u22-3-ajena-" + UUID.randomUUID());
		UUID adminAjeno = datos.admin(ajena, "admin@ajena-u22-3.invalid", true);
		UUID temporadaAjena = datos.temporada(ajena, 2027, true);
		noEncontrado(enviar(ruta(deportista, temporadaAjena), "{\"tipo\":\"FEDERATIVA\"}", adminAjeno, ajena),
				"DEPORTISTA_NO_ENCONTRADO");
		noEncontrado(enviar(ruta(deportista, temporadaAjena), "{\"tipo\":\"FEDERATIVA\"}", admin, escuela),
				"TEMPORADA_NO_ENCONTRADA");
		mvc.perform(get(ruta(deportista, temporada)).cookie(sesion(adminAjeno, ajena))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
		noEncontrado(enviar(ruta(deportista, temporada) + "/" + federativa + "/transicion",
				"{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}", adminAjeno, ajena), "DEPORTISTA_NO_ENCONTRADO");
		assertThat(licencias()).containsExactly("FEDERATIVA:PENDIENTE:VIGENTE:0");
		assertThat(eventos("LICENCIA_TRANSICIONADA")).isZero();
	}
}
