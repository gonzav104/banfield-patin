package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.responsabilidades.habilitado=true",
		"banfield.autoservicio.responsabilidades.tope-claves=3", "banfield.autoservicio.responsabilidades.tope-abiertas=1",
		"banfield.autoservicio.solicitudes.habilitado=true", "banfield.autoservicio.solicitudes.tope-abiertas=1",
		"banfield.autoservicio.solicitudes.tope-claves-protegidas=1"})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class SolicitudesResponsabilidadesHttpDbTest extends BaseDbTest {
	private static final String RUTA = "/api/familia/solicitudes/responsabilidades";
	private record Familia(UUID escuela, UUID id, UUID cuenta, UUID tutor) { }

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired SesionVigenteHttpDbTest.Contador contador;
	@MockitoBean AlmacenDocumentos almacen;
	private DatosDb datos;
	private Familia propia;
	private Familia otra;
	private Familia externa;
	private UUID admin;
	private UUID deportista;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		var escuela = datos.escuela("c4-" + UUID.randomUUID());
		propia = familia(escuela);
		otra = familia(escuela);
		externa = familia(datos.escuela("c4-" + UUID.randomUUID()));
		admin = datos.admin(escuela, UUID.randomUUID() + "@c4.invalid", true);
		deportista = datos.deportista(escuela, "20598764", "Patinador", "Sintético");
		for (var f : List.of(propia, otra)) {
			datos.vinculo(escuela, f.id(), deportista, "ACTIVO", f == propia, admin);
		}
		jdbc.sql("UPDATE gestion_patin.tutor SET origen='FAMILIA', verificacion='DECLARADO', declarado_por=:cuenta WHERE id=:id")
				.param("cuenta", propia.cuenta()).param("id", propia.tutor()).update();
	}

	@AfterEach
	void limpiar() {
		// La vigencia sembrada está protegida contra DELETE; su escenario usa rollback.
		if (org.springframework.test.context.transaction.TestTransaction.isActive()) {
			return;
		}
		for (var e : List.of(propia.escuela(), externa.escuela())) {
			for (String tabla : List.of("solicitud_responsabilidad_clave", "solicitud_responsabilidad",
					"solicitud_idempotencia", "solicitud_deportista", "solicitud_familiar")) {
				var tablaExiste = jdbc.sql("SELECT to_regclass(:n) IS NOT NULL")
						.param("n", "gestion_patin." + tabla).query(Boolean.class).single();
				if (tablaExiste) {
					jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", e).update();
				}
			}
			datos.limpiarEscuela(e);
		}
	}

	@Test
	void familiaComparteDeportistaPeroNoSolicitudesNiAdultosYAdmiteAdultoSinCuenta() throws Exception {
		var id = id(postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID())
				.andExpect(status().isCreated()).andReturn());
		postear(otra, otra.tutor(), deportista, "OTRO_RESPONSABLE", UUID.randomUUID()).andExpect(status().isCreated());
		mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElementos").value(1)).andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].tutorId").doesNotHaveJsonPath());
		mvc.perform(get(RUTA).cookie(sesion(externa))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
		for (var ajena : List.of(otra, externa)) {
			var fuera = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(ajena))).andExpect(status().isNotFound()).andReturn();
			var falta = mvc.perform(get(RUTA + "/{id}", UUID.randomUUID()).cookie(sesion(ajena)))
					.andExpect(status().isNotFound()).andReturn();
			assertThat(cuerpo(fuera)).isEqualTo(cuerpo(falta));
		}
		var fuera = postear(propia, otra.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isNotFound()).andReturn();
		var falta = postear(propia, UUID.randomUUID(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isNotFound()).andReturn();
		assertThat(cuerpo(fuera)).isEqualTo(cuerpo(falta));
		postear(externa, externa.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isNotFound());
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.tutor_deportista WHERE deportista_id=:d")
				.param("d", deportista).query(Long.class).single()).isZero();
	}

	@Test
	void listaDetalleYCorreccionIdentificanSoloLasPersonasPropiasConNombresMinimos() throws Exception {
		jdbc.sql("UPDATE gestion_patin.tutor SET nombre='Ajena', apellido='Reservada' WHERE id=:id").param("id", otra.tutor()).update();
		var id = id(postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		var lista = mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk()).andReturn();
		var detalle = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk()).andReturn();
		var correccion = corregir(id, "{\"tipoDeclarado\":\"PADRE\",\"versionEsperada\":\"0\"}").andExpect(status().isOk()).andReturn();
		var esperadas = java.util.Map.of("adulto", java.util.Map.of("nombre", "Adulto", "apellido", "Sintético"),
				"deportista", java.util.Map.of("nombre", "Patinador", "apellido", "Sintético"));
		assertThat((Object) JsonPath.read(cuerpo(lista), "$.contenido[0].referencias")).isEqualTo(esperadas);
		for (var respuesta : List.of(detalle, correccion)) {
			assertThat((Object) JsonPath.read(cuerpo(respuesta), "$.referencias")).isEqualTo(esperadas);
		}
		for (var respuesta : List.of(lista, detalle, correccion)) {
			assertThat(cuerpo(respuesta)).doesNotContain("20598764", "Reservada", "@c4.invalid");
		}
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {
			"UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false WHERE familia_id=:f AND deportista_id=:d",
			"UPDATE gestion_patin.tutor SET activo=false WHERE familia_id=:f AND :d::uuid IS NOT NULL",
			"UPDATE gestion_patin.deportista SET activo=false WHERE id=:d AND :f::uuid IS NOT NULL"})
	void lasReferenciasQueDejanDeSerAccesiblesSeOmitenEnListaYDetalle(String perdida) throws Exception {
		var id = id(postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(jsonPath("$.contenido[0].referencias").exists());
		jdbc.sql(perdida).param("f", propia.id()).param("d", deportista).update();
		var lista = mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElementos").value(1)).andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].referencias").doesNotHaveJsonPath()).andReturn();
		var detalle = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.referencias").doesNotHaveJsonPath()).andReturn();
		assertThat(cuerpo(lista) + cuerpo(detalle)).doesNotContain("Patinador", "Adulto");
	}

	@Test
	void laListaPaginadaResuelveLasReferenciasSinConsultasPorFila() throws Exception {
		crearDirecta(propia.tutor());
		var una = sentenciasDeLaLista(1);
		for (var nombre : List.of("Segundo", "Tercero", "Cuarto")) {
			crearDirecta(datos.tutor(propia.escuela(), propia.id(), nombre, "Sintético"));
		}
		assertThat(sentenciasDeLaLista(4)).isEqualTo(una);
		mvc.perform(get(RUTA).param("size", "2").param("page", "1").cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido.length()").value(2))
				.andExpect(jsonPath("$.contenido[0].referencias.adulto.nombre").exists())
				.andExpect(jsonPath("$.contenido[1].referencias.adulto.nombre").exists());
	}

	private int sentenciasDeLaLista(int filas) throws Exception {
		var cookie = sesion(propia);
		contador.sentencias.set(0);
		mvc.perform(get(RUTA).cookie(cookie)).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido.length()").value(filas))
				.andExpect(jsonPath("$.contenido[" + (filas - 1) + "].referencias.deportista.nombre").value("Patinador"));
		return contador.sentencias.get();
	}

	private void crearDirecta(UUID tutor) {
		jdbc.sql("SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),10,100,30)")
				.param("e", propia.escuela()).param("f", propia.id()).param("u", propia.cuenta()).param("t", tutor)
				.param("d", deportista).param("k", UUID.randomUUID()).query(UUID.class).single();
	}

	@Test
	void replaysYCuotasSeAislanDeC3InclusoConLaMismaClave() throws Exception {
		var clave = UUID.randomUUID();
		var rutaC3 = "/api/familia/solicitudes/deportistas";
		var altaC3 = csrf(post(rutaC3), propia).header("Idempotency-Key", clave).contentType("application/json")
				.content(SolicitudesFamiliaHttpDbTest.altaJson("20598342"));
		var c3 = mvc.perform(altaC3).andExpect(status().isCreated()).andReturn();
		var c4 = postear(propia, propia.tutor(), deportista, "MADRE", clave).andExpect(status().isCreated()).andReturn();
		var alterna = UUID.randomUUID();
		var alias = postear(propia, propia.tutor(), deportista, "MADRE", alterna).andExpect(status().isOk()).andReturn();
		assertThat(id(alias)).isEqualTo(id(c4)).isNotEqualTo(id(c3));
		postear(propia, propia.tutor(), deportista, "PADRE", clave).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		postear(propia, propia.tutor(), deportista, "PADRE", UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_ABIERTA_DUPLICADA"));
		var otroTutor = datos.tutor(propia.escuela(), propia.id(), "Otro", "Sintético");
		postear(propia, otroTutor, deportista, "PADRE", UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("TOPE_SOLICITUDES_ALCANZADO"));
		postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isOk());
		postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isTooManyRequests());
		var replay = postear(propia, propia.tutor(), deportista, "MADRE", clave).andExpect(status().isCreated()).andReturn();
		assertThat(cuerpo(replay)).isEqualTo(cuerpo(c4));
		assertThat(replay.getResponse().getHeader("Location")).isEqualTo(c4.getResponse().getHeader("Location"));
		assertThat(cuerpo(postear(propia, propia.tutor(), deportista, "MADRE", alterna)
				.andExpect(status().isOk()).andReturn())).isEqualTo(cuerpo(alias));
		assertThat(cuerpo(mvc.perform(altaC3).andExpect(status().isCreated()).andReturn())).isEqualTo(cuerpo(c3));
	}

	@Test
	void correccionYRetiroSonVersionadosYNoPuedenCambiarPersonas() throws Exception {
		var id = id(postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		var revision = """
				{"tipoDeclarado":"TUTOR_LEGAL","versionEsperada":"0"}
				""";
		corregir(id, revision.replace("}", ",\"tutorId\":\"" + otra.tutor() + "\"}")).andExpect(status().isBadRequest());
		corregir(id, revision).andExpect(status().isOk()).andExpect(jsonPath("$.tipoDeclarado").value("TUTOR_LEGAL"))
				.andExpect(jsonPath("$.version").value("1"));
		corregir(id, revision).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		retirar(id, 0).andExpect(status().isConflict());
		retirar(id, 1).andExpect(status().isNoContent());
		retirar(id, 2).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("CANCELADA")).andExpect(jsonPath("$.version").value("2"));
	}

	@Test
	void perdidaDeElegibilidadOcultaLasReferenciasPeroNoCancelaYPermiteRetirar() throws Exception {
		var clave = UUID.randomUUID();
		var alta = postear(propia, propia.tutor(), deportista, "MADRE", clave).andExpect(status().isCreated()).andReturn();
		var id = id(alta);
		// El guard de V23.4 también protege el sobre nuevo; T1 no habilita resoluciones.
		assertThatThrownBy(() -> jdbc.sql("""
				UPDATE gestion_patin.solicitud_familiar SET estado='OBSERVADA', motivo_codigo='DATOS_INCOMPLETOS',
				       resuelta_por=:a, resuelta_en=now(), version=1 WHERE id=:id
				""").param("a", admin).param("id", UUID.fromString(id)).update())
				.isInstanceOfSatisfying(org.springframework.dao.DataAccessException.class, e ->
						assertThat(((java.sql.SQLException) e.getMostSpecificCause()).getSQLState()).isEqualTo("42501"));
		jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false WHERE familia_id=:f")
				.param("f", propia.id()).update();
		var detalle = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.tutorId").doesNotExist())
				.andExpect(jsonPath("$.motivoDetalle").doesNotExist())
				.andExpect(jsonPath("$.deportistaId").doesNotExist()).andExpect(jsonPath("$.tipoDeclarado").doesNotExist()).andReturn();
		assertThat(cuerpo(detalle)).doesNotContain(deportista.toString(), propia.tutor().toString(), "Patinador");
		postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andExpect(status().isNotFound());
		assertThat(cuerpo(postear(propia, propia.tutor(), deportista, "MADRE", clave)
				.andExpect(status().isCreated()).andReturn())).isEqualTo(cuerpo(alta));
		retirar(id, 0).andExpect(status().isNoContent());
	}

	@Test
	@org.springframework.transaction.annotation.Transactional
	void rechazaUnaResponsabilidadVigenteSinModificarla() throws Exception {
		jdbc.sql("""
				INSERT INTO gestion_patin.tutor_deportista
				    (escuela_id,familia_id,tutor_id,deportista_id,tipo,solicitud_id,huella_solicitud,creado_por)
				VALUES (:e,:f,:t,:d,'MADRE',:clave,repeat('a',64),:admin)
				""").param("e", propia.escuela()).param("f", propia.id()).param("t", propia.tutor())
				.param("d", deportista).param("clave", UUID.randomUUID()).param("admin", admin).update();
		postear(propia, propia.tutor(), deportista, "PADRE", UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("RESPONSABILIDAD_YA_VIGENTE"));
		assertThat(jdbc.sql("SELECT tipo FROM gestion_patin.tutor_deportista WHERE deportista_id=:d")
				.param("d", deportista).query(String.class).single()).isEqualTo("MADRE");
	}

	@Test
	void vencimientoLiberaLaClaveSinPurgarSolicitudesNiConsumirElCupoDeC3() throws Exception {
		var clave = UUID.randomUUID();
		var inicial = id(postear(propia, propia.tutor(), deportista, "MADRE", clave).andExpect(status().isCreated()).andReturn());
		var duracion = jdbc.sql("""
				SELECT EXTRACT(EPOCH FROM vence_en - creada_en)::bigint
				FROM gestion_patin.solicitud_responsabilidad_clave WHERE clave=:k
				""").param("k", clave).query(Long.class).single();
		assertThat(duracion).isEqualTo(30 * 24 * 60 * 60);
		retirar(inicial, 0).andExpect(status().isNoContent());
		jdbc.sql("""
				UPDATE gestion_patin.solicitud_responsabilidad_clave
				   SET creada_en=clock_timestamp()-interval '31 days', vence_en=clock_timestamp()-interval '1 day'
				 WHERE clave=:k
				""").param("k", clave).update();
		var nuevo = id(postear(propia, propia.tutor(), deportista, "MADRE", clave).andExpect(status().isCreated()).andReturn());
		assertThat(nuevo).isNotEqualTo(inicial);
		mvc.perform(get(RUTA + "/{id}", inicial).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("CANCELADA"));
		mvc.perform(csrf(post("/api/familia/solicitudes/deportistas"), propia).header("Idempotency-Key", clave)
				.contentType("application/json").content(SolicitudesFamiliaHttpDbTest.altaJson("20598342")))
				.andExpect(status().isCreated());
	}

	@Test
	void altasConcurrentesConClavesDistintasDevuelvenUnaSolaSolicitud() throws Exception {
		var barrera = new CyclicBarrier(2);
		try (var ejecutor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<MvcResult> alta = () -> {
				barrera.await(5, TimeUnit.SECONDS);
				return postear(propia, propia.tutor(), deportista, "MADRE", UUID.randomUUID()).andReturn();
			};
			var uno = ejecutor.submit(alta);
			var dos = ejecutor.submit(alta);
			var r1 = uno.get(15, TimeUnit.SECONDS);
			var r2 = dos.get(15, TimeUnit.SECONDS);
			assertThat(List.of(r1.getResponse().getStatus(), r2.getResponse().getStatus())).containsExactlyInAnyOrder(201, 200);
			assertThat(id(r1)).isEqualTo(id(r2));
		}
	}

	private Familia familia(UUID escuela) {
		var f = datos.familia(escuela, "Familia sintética", true);
		return new Familia(escuela, f, datos.usuarioFamilia(escuela, f, UUID.randomUUID() + "@c4.invalid"),
				datos.tutor(escuela, f, "Adulto", "Sintético"));
	}

	private Cookie sesion(Familia f) {
		return new Cookie("BP_SESION", tokens.emitir(f.cuenta(), Rol.FAMILIA, f.escuela(), f.id(), 0));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T req, Familia f) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(cookie, sesion(f)).header("X-XSRF-TOKEN", cookie.getValue());
	}

	private ResultActions postear(Familia f, UUID tutor, UUID dep, String tipo, UUID clave) throws Exception {
		return mvc.perform(csrf(post(RUTA), f).header("Idempotency-Key", clave).contentType("application/json").content("""
				{"tutorId":"%s","deportistaId":"%s","tipoDeclarado":"%s"}
				""".formatted(tutor, dep, tipo)));
	}

	private ResultActions corregir(String id, String json) throws Exception {
		return mvc.perform(csrf(put(RUTA + "/{id}", id), propia).contentType("application/json").content(json));
	}

	private ResultActions retirar(String id, int v) throws Exception {
		return mvc.perform(csrf(delete(RUTA + "/{id}", id), propia).param("versionEsperada", String.valueOf(v)));
	}

	private static String cuerpo(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString();
	}

	private static String id(MvcResult r) throws Exception {
		return JsonPath.read(cuerpo(r), "$.id");
	}
}
