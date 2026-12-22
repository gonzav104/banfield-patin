package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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

/**
 * U21-BIS C5-2 over HTTP with the full security chain and PostgreSQL 17: a family asks for identity or contact
 * corrections of a linked athlete. A request is a declaration: it never compares with, nor changes, the athlete.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.autoservicio.correcciones.habilitado=true",
		"banfield.autoservicio.correcciones.tope-abiertas=3", "banfield.autoservicio.correcciones.tope-claves=6",
		"banfield.autoservicio.solicitudes.habilitado=true", "banfield.autoservicio.solicitudes.tope-abiertas=1",
		"banfield.autoservicio.responsabilidades.habilitado=true",
		"banfield.autoservicio.responsabilidades.tope-abiertas=1",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
@ExtendWith(OutputCaptureExtension.class)
class SolicitudesCorreccionesHttpDbTest extends BaseDbTest {

	private static final String RUTA = "/api/familia/solicitudes/correcciones";
	private static final String RUTA_C3 = "/api/familia/solicitudes/deportistas";
	private static final String RUTA_C4 = "/api/familia/solicitudes/responsabilidades";
	private static final String RUTA_ADMIN = "/api/admin/solicitudes-familiares";
	private static final String DNI = "20599001";
	private static final String CUIL = "20205990012";

	private record Familia(UUID escuela, UUID id, UUID cuenta) { }

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@Autowired SesionVigenteHttpDbTest.Contador contador;
	@MockitoBean AlmacenDocumentos almacen;

	private DatosDb datos;
	private Familia propia;
	private Familia otra;
	private Familia externa;
	private UUID admin;
	private UUID deportista;

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
		}
		datos = new DatosDb(jdbc);
		var escuela = datos.escuela("c5-" + UUID.randomUUID());
		propia = familia(escuela);
		otra = familia(escuela);
		externa = familia(datos.escuela("c5-" + UUID.randomUUID()));
		admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
		deportista = vinculado("30111222", "Patinadora", "Ficha");
	}

	@AfterEach
	void limpiar() {
		for (var e : List.of(propia.escuela(), externa.escuela())) {
			for (String tabla : List.of("solicitud_correccion_adulto_clave", "solicitud_correccion_adulto",
					"solicitud_correccion_clave", "solicitud_correccion",
					"solicitud_responsabilidad_clave", "solicitud_responsabilidad", "solicitud_idempotencia",
					"solicitud_deportista", "solicitud_familiar")) {
				if (jdbc.sql("SELECT to_regclass(:n) IS NOT NULL").param("n", "gestion_patin." + tabla)
						.query(Boolean.class).single()) {
					jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", e).update();
				}
			}
			datos.limpiarEscuela(e);
		}
	}

	// ---------- unified inbox ----------

	@Test
	void bandejaTodasPaginaEntreTiposSinRepetirYAisladaPorEscuela() throws Exception {
		var adulto = datos.tutor(propia.escuela(), propia.id(), "Adulta", "Sintética");
		var contacto = jdbc.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,'CORRECCION_CONTACTO','{}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", propia.escuela()).param("f", propia.id()).param("u", propia.cuenta())
				.param("d", deportista).param("k", UUID.randomUUID()).query(UUID.class).single();
		var deAdulto = jdbc.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,'{"nombre":"Otra"}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", propia.escuela()).param("f", propia.id()).param("u", propia.cuenta())
				.param("t", adulto).param("k", UUID.randomUUID()).query(UUID.class).single();
		var sesion = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, propia.escuela(), null, 0));

		for (int page = 0; page < 2; page++) {
			mvc.perform(get(RUTA_ADMIN).param("tipo", "TODAS").param("size", "1").param("page", String.valueOf(page))
					.cookie(sesion)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(2))
					.andExpect(jsonPath("$.pendientes").value(2))
					.andExpect(jsonPath("$.contenido[0].id").value((page == 0 ? contacto : deAdulto).toString()))
					.andExpect(jsonPath("$.contenido[0].tipo")
							.value(page == 0 ? "CORRECCION_CONTACTO" : "CORRECCION_IDENTIDAD_ADULTO"));
		}
		var adminExterno = datos.admin(externa.escuela(), UUID.randomUUID() + "@c5.invalid", true);
		mvc.perform(get(RUTA_ADMIN).param("tipo", "TODAS").cookie(
				new Cookie("BP_SESION", tokens.emitir(adminExterno, Rol.ADMIN, externa.escuela(), null, 0))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
	}

	// ---------- creation and own reading ----------

	@Test
	void identidadNormalizadaSeLeePropiaConDniEnmascaradoSinCuilYSinTocarAlDeportista() throws Exception {
		var antes = ficha();
		var alta = crear(propia, identidad(deportista, "\"dni\":\" 20.599.001 \",\"cuil\":\"20-20599001-2\","
				+ "\"nombre\":\"  Propuesta  \",\"apellido\":\"   \",\"fechaNacimiento\":\"2012-03-04\""), UUID.randomUUID())
				.andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(header().string("Cache-Control", "no-store")).andReturn();
		var id = id(alta);
		assertThat(alta.getResponse().getHeader("Location")).isEqualTo(RUTA + "/" + id);
		assertThat(((Map<?, ?>) JsonPath.read(cuerpo(alta), "$")).keySet().stream().map(String::valueOf))
				.containsExactlyInAnyOrder("id", "estado");

		var detalle = leer(propia, id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.tipo").value("CORRECCION_IDENTIDAD")).andExpect(jsonPath("$.version").value("0"))
				.andExpect(jsonPath("$.deportistaId").value(deportista.toString()))
				.andExpect(jsonPath("$.deportista.nombre").value("Patinadora"))
				.andExpect(jsonPath("$.deportista.apellido").value("Ficha"))
				.andExpect(jsonPath("$.identidad.nombre").value("Propuesta"))
				.andExpect(jsonPath("$.identidad.apellido").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.dniEnmascarado").value("•••••001"))
				.andExpect(jsonPath("$.identidad.cuilPropuesto").value(true))
				.andExpect(jsonPath("$.identidad.fechaNacimiento").value("2012-03-04"))
				.andExpect(jsonPath("$.contacto").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.motivoCodigo").doesNotHaveJsonPath()).andReturn();
		assertThat(cuerpo(detalle)).doesNotContain(DNI, CUIL, "30111222");

		var lista = mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].tipo").value("CORRECCION_IDENTIDAD"))
				.andExpect(jsonPath("$.contenido[0].deportista.nombre").value("Patinadora")).andReturn();
		assertThat(sinValoresAleatorios(cuerpo(lista), id))
				.doesNotContain("Propuesta", "001", "2012", "identidad\"", "contacto\"");
		assertThat(ficha()).isEqualTo(antes);
		assertThat(texto("SELECT dni || ' ' || cuil || ' ' || nombre FROM gestion_patin.solicitud_correccion WHERE solicitud_id=:id", id))
				.isEqualTo(DNI + " " + CUIL + " Propuesta");
	}

	@Test
	void contactoEsReemplazoCompletoDeLosSeisParaCompartidoOInactivo() throws Exception {
		datos.vinculo(propia.escuela(), otra.id(), deportista, "ACTIVO", false, admin);
		var antes = ficha();
		var id = id(crear(propia, contacto(deportista, "\"domicilio\":\" Calle Sintetica 5 \",\"localidad\":\"   \""),
				UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		leer(propia, id).andExpect(status().isOk()).andExpect(jsonPath("$.tipo").value("CORRECCION_CONTACTO"))
				.andExpect(jsonPath("$.contacto.domicilio").value("Calle Sintetica 5"))
				.andExpect(jsonPath("$.contacto.localidad").isEmpty())
				.andExpect(jsonPath("$.contacto.telefonoContacto").isEmpty())
				.andExpect(jsonPath("$.identidad").doesNotHaveJsonPath());
		assertThat(ficha()).isEqualTo(antes);

		var inactivo = vinculado("30111333", "Inactiva", "Ficha");
		jdbc.sql("UPDATE gestion_patin.deportista SET activo=false WHERE id=:d").param("d", inactivo).update();
		crear(propia, contacto(inactivo, ""), UUID.randomUUID()).andExpect(status().isCreated());
		crear(propia, identidad(inactivo, "\"nombre\":\"Otro\""), UUID.randomUUID()).andExpect(status().isCreated());
	}

	// ---------- isolation and security ----------

	@Test
	void ajenoOtraEscuelaInexistenteYSinVinculoActivoSonElMismo404() throws Exception {
		var id = id(crear(propia, identidad(deportista, "\"nombre\":\"Propuesta\""), UUID.randomUUID())
				.andExpect(status().isCreated()).andReturn());
		var esperado = cuerpo(leer(propia, UUID.randomUUID().toString()).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA")).andReturn());
		for (var ajena : List.of(otra, externa)) {
			iguales(esperado, leer(ajena, id));
			iguales(esperado, corregir(ajena, id, cambioIdentidad("\"nombre\":\"X\"", 0)));
			iguales(esperado, retirar(ajena, id, 0));
			iguales(esperado, crear(ajena, identidad(deportista, "\"nombre\":\"X\""), UUID.randomUUID()));
			mvc.perform(get(RUTA).cookie(sesion(ajena))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
		}
		iguales(esperado, crear(propia, identidad(UUID.randomUUID(), "\"nombre\":\"X\""), UUID.randomUUID()));
		for (String estado : List.of("PENDIENTE", "REVOCADO")) {
			var d = datos.deportista(propia.escuela(), "3" + (estado.equals("PENDIENTE") ? "0111444" : "0111555"), "N", "A");
			datos.vinculo(propia.escuela(), propia.id(), d, estado, false, estado.equals("PENDIENTE") ? null : admin);
			iguales(esperado, crear(propia, identidad(d, "\"nombre\":\"X\""), UUID.randomUUID()));
		}
		assertThat(cantidad(propia)).isOne();
	}

	@Test
	void anonimoAdminYSinCsrfNoOperan() throws Exception {
		var id = UUID.randomUUID();
		var cuentaAdmin = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, propia.escuela(), null, 0));
		mvc.perform(get(RUTA)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA + "/{id}", id)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA).cookie(cuentaAdmin)).andExpect(status().isForbidden());
		mvc.perform(get(RUTA + "/{id}", id).cookie(cuentaAdmin)).andExpect(status().isForbidden());
		mvc.perform(post(RUTA).cookie(sesion(propia)).header("Idempotency-Key", UUID.randomUUID())
				.contentType("application/json").content(identidad(deportista, "\"nombre\":\"X\"")))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
		mvc.perform(put(RUTA + "/{id}", id).cookie(sesion(propia)).contentType("application/json")
				.content(cambioIdentidad("\"nombre\":\"X\"", 0))).andExpect(status().isForbidden());
		mvc.perform(delete(RUTA + "/{id}", id).cookie(sesion(propia)).param("versionEsperada", "0"))
				.andExpect(status().isForbidden());
		assertThat(cantidad(propia)).isZero();
	}

	// ---------- validation ----------

	@Test
	void cuerpoCerradoYValidacionSinEcoNiFilas(CapturedOutput salida) throws Exception {
		var secreto = "secreto-77";
		var d = deportista.toString();
		var base = "{\"deportistaId\":\"" + d + "\",\"tipo\":\"CORRECCION_IDENTIDAD\",";
		var baseContacto = "{\"deportistaId\":\"" + d + "\",\"tipo\":\"CORRECCION_CONTACTO\",";
		var cuerpos = List.of(
				base + "\"identidad\":{\"nombre\":\"" + secreto + "\"},\"familiaId\":\"" + secreto + "\"}",
				base + "\"identidad\":{\"nombre\":\"x\",\"nacionalidad\":\"" + secreto + "\"}}",
				base + "\"identidad\":{\"nombre\":\"x\",\"emailFederativo\":\"" + secreto + "\"}}",
				base + "\"identidad\":{}}",
				base + "\"identidad\":{\"nombre\":\"  \",\"dni\":\"\"}}",
				base + "\"identidad\":{\"dni\":\"" + secreto + "\"}}",
				base + "\"identidad\":{\"cuil\":\"20205990019\"}}",
				base + "\"identidad\":{\"nombre\":\"" + secreto + "\\u0000\"}}",
				base + "\"identidad\":{\"apellido\":\"" + secreto + "x".repeat(100) + "\"}}",
				base + "\"identidad\":{\"fechaNacimiento\":\"2999-01-01\"}}",
				base + "\"identidad\":{\"fechaNacimiento\":\"" + secreto + "\"}}",
				base + "\"contacto\":{\"domicilio\":\"" + secreto + "\"}}",
				base + "\"identidad\":{\"nombre\":\"" + secreto + "\"},\"contacto\":{}}",
				baseContacto + "\"identidad\":{\"nombre\":\"" + secreto + "\"}}",
				baseContacto.substring(0, baseContacto.length() - 1) + "}",
				baseContacto + "\"contacto\":{\"emailFederativo\":\"" + secreto + "\"}}",
				baseContacto + "\"contacto\":{\"domicilio\":\"" + secreto + "\\u0007\"}}",
				baseContacto + "\"contacto\":{\"codigoPostal\":\"" + secreto + "-largo-de-mas\"}}",
				"{\"deportistaId\":\"" + d + "\",\"tipo\":\"" + secreto + "\",\"contacto\":{}}",
				"{\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{}}",
				"{\"deportistaId\":\"" + d + "\",\"contacto\":{}}");
		for (var json : cuerpos) {
			var r = crear(propia, json, UUID.randomUUID()).andReturn();
			assertThat(r.getResponse().getStatus()).as(json).isEqualTo(400);
			assertThat(cuerpo(r)).doesNotContain(secreto);
		}
		mvc.perform(csrf(post(RUTA), propia).contentType("application/json").content(identidad(deportista, "\"nombre\":\"X\"")))
				.andExpect(status().isBadRequest());
		mvc.perform(csrf(post(RUTA), propia).header("Idempotency-Key", secreto).contentType("application/json")
				.content(identidad(deportista, "\"nombre\":\"X\""))).andExpect(status().isBadRequest());
		assertThat(cantidad(propia)).isZero();

		var id = id(crear(propia, identidad(deportista, "\"nombre\":\"X\""), UUID.randomUUID()).andReturn());
		for (var json : List.of("{\"identidad\":{\"nombre\":\"Y\"}}",
				"{\"identidad\":{\"nombre\":\"Y\"},\"versionEsperada\":0}",
				"{\"versionEsperada\":\"0\"}",
				"{\"identidad\":{},\"versionEsperada\":\"0\"}",
				"{\"identidad\":{\"nombre\":\"Y\"},\"contacto\":{},\"versionEsperada\":\"0\"}",
				// The stored type never changes.
				"{\"contacto\":{\"domicilio\":\"" + secreto + "\"},\"versionEsperada\":\"0\"}",
				"{\"identidad\":{\"nombre\":\"Y\"},\"deportistaId\":\"" + d + "\",\"versionEsperada\":\"0\"}",
				"{\"identidad\":{\"nombre\":\"Y\"},\"tipo\":\"CORRECCION_IDENTIDAD\",\"versionEsperada\":\"0\"}")) {
			var r = corregir(propia, id, json).andReturn();
			assertThat(r.getResponse().getStatus()).as(json).isEqualTo(400);
			assertThat(cuerpo(r)).doesNotContain(secreto);
		}
		mvc.perform(csrf(delete(RUTA + "/{id}", id), propia)).andExpect(status().isBadRequest());
		retirar(propia, id, -1).andExpect(status().isBadRequest());
		leer(propia, id).andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.identidad.nombre").value("X"));
		assertThat(salida.getAll()).doesNotContain(secreto);
	}

	// ---------- no oracle ----------

	@Test
	void crearYCorregirSonIgualesExistaONoElDniOCuilPropuesto() throws Exception {
		var segundo = vinculado("30111666", "Segunda", "Ficha");
		// The proposed document belongs to another athlete and is already requested by another family.
		datos.deportista(propia.escuela(), DNI, "Reservada", "Ajena");
		jdbc.sql("UPDATE gestion_patin.deportista SET cuil=:c WHERE escuela_id=:e AND dni=:d").param("c", CUIL)
				.param("e", propia.escuela()).param("d", DNI).update();
		datos.vinculo(propia.escuela(), otra.id(), deportista, "ACTIVO", false, admin);
		crear(otra, identidad(deportista, "\"dni\":\"" + DNI + "\",\"cuil\":\"" + CUIL + "\""), UUID.randomUUID())
				.andExpect(status().isCreated());

		var con = medir(csrf(post(RUTA), propia).header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
				.content(identidad(deportista, "\"dni\":\"" + DNI + "\",\"cuil\":\"" + CUIL + "\"")));
		var sin = medir(csrf(post(RUTA), propia).header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
				.content(identidad(segundo, "\"dni\":\"20599002\",\"cuil\":\"20205990020\"")));
		assertThat(con.estado()).isEqualTo(201).isEqualTo(sin.estado());
		assertThat(con.sentencias()).isPositive().isEqualTo(sin.sentencias());
		assertThat(sinId(con.cuerpo())).isEqualTo(sinId(sin.cuerpo()));

		var conCambio = medir(csrf(put(RUTA + "/{id}", (Object) JsonPath.read(con.cuerpo(), "$.id")), propia)
				.contentType("application/json").content(cambioIdentidad("\"dni\":\"" + DNI + "\"", 0)));
		var sinCambio = medir(csrf(put(RUTA + "/{id}", (Object) JsonPath.read(sin.cuerpo(), "$.id")), propia)
				.contentType("application/json").content(cambioIdentidad("\"dni\":\"20599003\"", 0)));
		assertThat(conCambio.estado()).isEqualTo(200).isEqualTo(sinCambio.estado());
		assertThat(conCambio.sentencias()).isEqualTo(sinCambio.sentencias());
		assertThat(conCambio.cuerpo()).doesNotContain("Reservada", "Ajena");
		for (String funcion : List.of("c5_crear_solicitud", "c5_transicionar_solicitud")) {
			assertThat(jdbc.sql("SELECT prosrc FROM pg_proc WHERE proname=:n").param("n", funcion).query(String.class).single())
					.doesNotContainPattern("gestion_patin\\.deportista\\b").doesNotContain("solicitud_deportista");
		}
	}

	// ---------- idempotency, duplicates, quotas ----------

	@Test
	void reenvioDuplicadoAbiertoYOtraHuella() throws Exception {
		var clave = UUID.randomUUID();
		var json = identidad(deportista, "\"dni\":\"20.599.001\"");
		var alta = crear(propia, json, clave).andExpect(status().isCreated()).andReturn();
		var id = id(alta);
		var replay = crear(propia, identidad(deportista, "\"dni\":\"" + DNI + "\""), clave).andExpect(status().isCreated())
				.andReturn();
		assertThat(cuerpo(replay)).isEqualTo(cuerpo(alta));
		assertThat(replay.getResponse().getHeader("Location")).isEqualTo(RUTA + "/" + id);
		crear(propia, identidad(deportista, "\"dni\":\"20599002\""), clave).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		crear(propia, contacto(deportista, ""), clave).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		var alias = UUID.randomUUID();
		crear(propia, json, alias).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
				.andExpect(header().doesNotExist("Location"));
		for (var distinta : List.of("\"dni\":\"20599002\"", "\"dni\":\"" + DNI + "\",\"nombre\":\"Mas\"")) {
			crear(propia, identidad(deportista, distinta), UUID.randomUUID()).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("SOLICITUD_ABIERTA_DUPLICADA"));
		}
		// One open request per athlete AND type.
		var deContacto = id(crear(propia, contacto(deportista, "\"localidad\":\"Banfield\""), UUID.randomUUID())
				.andExpect(status().isCreated()).andReturn());
		assertThat(deContacto).isNotEqualTo(id);
		crear(propia, contacto(deportista, "\"localidad\":\" Banfield \""), UUID.randomUUID()).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(deContacto));
		crear(propia, contacto(deportista, ""), UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_ABIERTA_DUPLICADA"));

		// The replay reproduces the original result after the request changed; the key is protected 30 days.
		retirar(propia, id, 0).andExpect(status().isNoContent());
		crear(propia, json, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.id").value(id));
		assertThat(jdbc.sql("SELECT EXTRACT(EPOCH FROM vence_en-creada_en)::bigint FROM gestion_patin.solicitud_correccion_clave WHERE clave=:k")
				.param("k", clave).query(Long.class).single()).isEqualTo(30 * 86400L);
		jdbc.sql("UPDATE gestion_patin.solicitud_correccion_clave SET creada_en=clock_timestamp()-interval '31 days', vence_en=clock_timestamp()-interval '1 day' WHERE clave=:k")
				.param("k", clave).update();
		assertThat(id(crear(propia, json, clave).andExpect(status().isCreated()).andReturn())).isNotEqualTo(id);
	}

	@Test
	void cuotasPropiasDeAbiertasYClavesSinConsumirLasDeC3NiC4() throws Exception {
		var clave = UUID.randomUUID();
		var primera = identidad(deportista, "\"nombre\":\"Uno\"");
		crear(propia, primera, clave).andExpect(status().isCreated());
		crear(propia, contacto(deportista, ""), UUID.randomUUID()).andExpect(status().isCreated());
		var segundo = vinculado("30111777", "Segunda", "Ficha");
		crear(propia, contacto(segundo, ""), UUID.randomUUID()).andExpect(status().isCreated());
		crear(propia, identidad(segundo, "\"nombre\":\"Dos\""), UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("TOPE_SOLICITUDES_ALCANZADO"));
		for (int i = 0; i < 3; i++) {
			crear(propia, primera, UUID.randomUUID()).andExpect(status().isOk());
		}
		crear(propia, primera, UUID.randomUUID()).andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.codigo").value("TOPE_CLAVES_IDEMPOTENTES_ALCANZADO"));
		crear(propia, primera, clave).andExpect(status().isCreated());
		assertThat(cantidad(propia)).isEqualTo(3);
		// Other families and the other kinds of request keep their own budget.
		datos.vinculo(propia.escuela(), otra.id(), segundo, "ACTIVO", false, admin);
		crear(otra, contacto(segundo, ""), UUID.randomUUID()).andExpect(status().isCreated());
		altaC3(propia, "20599009", clave).andExpect(status().isCreated());
		altaC4(propia, datos.tutor(propia.escuela(), propia.id(), "Adulto", "Sintético"), clave).andExpect(status().isCreated());
	}

	// ---------- lifecycle ----------

	@Test
	void corregirYRetirarSonVersionadosYTerminalesYLaObservadaVuelveAPendiente() throws Exception {
		var id = id(crear(propia, contacto(deportista, "\"localidad\":\"Banfield\""), UUID.randomUUID()).andReturn());
		observar(id);
		leer(propia, id).andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.motivoCodigo").value("DATOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.motivoDetalle").value("Revisá tu pedido."));
		var cambio = "{\"contacto\":{\"partido\":\"Lomas\"},\"versionEsperada\":\"1\"}";
		corregir(propia, id, cambio).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.version").value("2"))
				.andExpect(jsonPath("$.contacto.partido").value("Lomas")).andExpect(jsonPath("$.contacto.localidad").isEmpty())
				.andExpect(jsonPath("$.motivoCodigo").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.motivoDetalle").doesNotHaveJsonPath());
		corregir(propia, id, cambio).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		retirar(propia, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		retirar(propia, id, 2).andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
		retirar(propia, id, 3).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
		corregir(propia, id, cambio.replace("\"1\"", "\"3\"")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
		leer(propia, id).andExpect(jsonPath("$.estado").value("CANCELADA")).andExpect(jsonPath("$.version").value("3"));

		var deIdentidad = id(crear(propia, identidad(deportista, "\"nombre\":\"Uno\",\"dni\":\"" + DNI + "\""), UUID.randomUUID()).andReturn());
		corregir(propia, deIdentidad, cambioIdentidad("\"apellido\":\"Dos\"", 0)).andExpect(status().isOk())
				.andExpect(jsonPath("$.identidad.apellido").value("Dos"))
				.andExpect(jsonPath("$.identidad.nombre").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.dniEnmascarado").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.cuilPropuesto").value(false));
		retirar(propia, deIdentidad, 1).andExpect(status().isNoContent());
	}

	@Test
	void vinculoRevocadoDejaVerYRetirarSinDatosDelDeportistaPeroNoCorregirNiCrear() throws Exception {
		var clave = UUID.randomUUID();
		var json = identidad(deportista, "\"nombre\":\"Propuesta\"");
		var alta = crear(propia, json, clave).andReturn();
		var id = id(alta);
		observar(id);
		revocar();
		var lista = mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].deportista").doesNotHaveJsonPath()).andReturn();
		var detalle = leer(propia, id).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OBSERVADA"))
				.andExpect(jsonPath("$.motivoCodigo").value("DATOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.motivoDetalle").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.deportistaId").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.deportista").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad").doesNotHaveJsonPath()).andReturn();
		assertThat(cuerpo(lista) + cuerpo(detalle)).doesNotContain("Patinadora", "Propuesta", deportista.toString());
		corregir(propia, id, cambioIdentidad("\"nombre\":\"Otra\"", 1)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
		crear(propia, json, UUID.randomUUID()).andExpect(status().isNotFound());
		assertThat(cuerpo(crear(propia, json, clave).andExpect(status().isCreated()).andReturn())).isEqualTo(cuerpo(alta));
		retirar(propia, id, 1).andExpect(status().isNoContent());
	}

	@Test
	void listaPaginadaSinConsultasPorFila() throws Exception {
		crear(propia, contacto(deportista, ""), UUID.randomUUID()).andExpect(status().isCreated());
		var una = medir(get(RUTA).cookie(sesion(propia)));
		crear(propia, identidad(deportista, "\"nombre\":\"A\""), UUID.randomUUID()).andExpect(status().isCreated());
		crear(propia, contacto(vinculado("30111888", "Segunda", "Ficha"), ""), UUID.randomUUID()).andExpect(status().isCreated());
		assertThat(medir(get(RUTA).cookie(sesion(propia))).sentencias()).isEqualTo(una.sentencias());
		mvc.perform(get(RUTA).param("size", "2").param("page", "1").cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido.length()").value(1)).andExpect(jsonPath("$.pagina").value(1))
				.andExpect(jsonPath("$.tamanio").value(2)).andExpect(jsonPath("$.totalElementos").value(3));
	}

	@Test
	void auditaCreadaCorregidaYRetiradaSinValores(CapturedOutput salida) throws Exception {
		var clave = UUID.randomUUID();
		var id = id(crear(propia, identidad(deportista, "\"nombre\":\"Reservado77\",\"dni\":\"" + DNI + "\""), clave).andReturn());
		crear(propia, identidad(deportista, "\"nombre\":\"Reservado77\",\"dni\":\"" + DNI + "\""), clave).andExpect(status().isCreated());
		corregir(propia, id, cambioIdentidad("\"nombre\":\"Reservado88\"", 0)).andExpect(status().isOk());
		corregir(propia, id, cambioIdentidad("\"nombre\":\"Reservado99\"", 0)).andExpect(status().isConflict());
		retirar(propia, id, 1).andExpect(status().isNoContent());
		assertThat(jdbc.sql("SELECT accion FROM gestion_patin.auditoria WHERE recurso_id=:id ORDER BY id")
				.param("id", UUID.fromString(id)).query(String.class).list())
				.containsExactly("SOLICITUD_CORRECCION_CREADA", "SOLICITUD_CORRECCION_CORREGIDA", "SOLICITUD_CORRECCION_CANCELADA");
		var filas = jdbc.sql("SELECT row_to_json(a)::text FROM gestion_patin.auditoria a WHERE escuela_id=:e")
				.param("e", propia.escuela()).query(String.class).list().toString();
		var huella = texto("SELECT huella FROM gestion_patin.solicitud_correccion_clave WHERE solicitud_id=:id", id);
		assertThat(filas).doesNotContain("Reservado", DNI, huella, clave.toString(), "Patinadora");
		assertThat(salida.getAll()).doesNotContain("Reservado", DNI, huella);
	}

	// ---------- C3 and C4 keep ignoring corrections ----------

	@Test
	void lasBandejasDeOtrosTiposSiguenIgnorandoLasCorrecciones() throws Exception {
		var identidad = id(crear(propia, identidad(deportista, "\"nombre\":\"X\""), UUID.randomUUID()).andReturn());
		var contacto = id(crear(propia, contacto(deportista, ""), UUID.randomUUID()).andReturn());
		mvc.perform(get(RUTA_C3).cookie(sesion(propia))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get(RUTA_C4).cookie(sesion(propia))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
		var cuentaAdmin = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, propia.escuela(), null, 0));
		for (String tipo : List.of("ALTA_DEPORTISTA", "RESPONSABILIDAD")) {
			mvc.perform(get(RUTA_ADMIN).param("tipo", tipo).cookie(cuentaAdmin)).andExpect(status().isOk())
					.andExpect(jsonPath("$.totalElementos").value(0)).andExpect(jsonPath("$.pendientes").value(0));
		}
		for (var id : List.of(identidad, contacto)) {
			// ADMIN reaches them since C5-3, but never with the actions of other types.
			for (String orden : List.of("{\"accion\":\"CREAR_Y_VINCULAR\",\"versionEsperada\":\"0\"}",
					"{\"accion\":\"CONFIRMAR\",\"versionEsperada\":\"0\"}")) {
				mvc.perform(csrfDe(post(RUTA_ADMIN + "/{id}/resolucion", id), cuentaAdmin).contentType("application/json")
						.content(orden)).andExpect(status().isBadRequest());
			}
			// Neither do the C3 and C4 family routes reach a correction.
			mvc.perform(get(RUTA_C3 + "/{id}", id).cookie(sesion(propia))).andExpect(status().isNotFound());
			mvc.perform(get(RUTA_C4 + "/{id}", id).cookie(sesion(propia))).andExpect(status().isNotFound());
			mvc.perform(csrf(delete(RUTA_C3 + "/{id}", id).param("versionEsperada", "0"), propia)).andExpect(status().isNotFound());
			mvc.perform(csrf(delete(RUTA_C4 + "/{id}", id).param("versionEsperada", "0"), propia)).andExpect(status().isNotFound());
			leer(propia, id).andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.version").value("0"));
		}
		altaC3(propia, "20599010", UUID.randomUUID()).andExpect(status().isCreated());
		var deC3 = id(mvc.perform(get(RUTA_C3).cookie(sesion(propia))).andReturn(), "$[0].id");
		var esperado = cuerpo(leer(propia, UUID.randomUUID().toString()).andReturn());
		iguales(esperado, leer(propia, deC3));
		iguales(esperado, retirar(propia, deC3, 0));
		mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(jsonPath("$.totalElementos").value(2));
	}

	// ---------- concurrency ----------

	@Test
	void dosEnviosSimultaneosProducenUnaSolaSolicitud() throws Exception {
		var json = identidad(deportista, "\"nombre\":\"X\"");
		var r = enCola("c5_crear_solicitud", List.of(() -> crear(propia, json, UUID.randomUUID()).andReturn(),
				() -> crear(propia, json, UUID.randomUUID()).andReturn()));
		assertThat(r.stream().map(x -> x.getResponse().getStatus())).containsExactlyInAnyOrder(201, 200);
		assertThat(id(r.get(0))).isEqualTo(id(r.get(1)));
		assertThat(cantidad(propia)).isOne();
	}

	@ParameterizedTest
	@ValueSource(booleans = { true, false })
	void corregirYRetirarLaMismaVersionTienenUnSoloGanadorEnElOrdenDeLlegada(boolean primeroCorrige) throws Exception {
		var id = id(crear(propia, contacto(deportista, ""), UUID.randomUUID()).andReturn());
		Callable<MvcResult> correccion = () -> corregir(propia, id, "{\"contacto\":{\"partido\":\"Lomas\"},\"versionEsperada\":\"0\"}").andReturn();
		Callable<MvcResult> retiro = () -> retirar(propia, id, 0).andReturn();
		var r = enCola("c5_transicionar_solicitud", primeroCorrige ? List.of(correccion, retiro) : List.of(retiro, correccion));
		assertThat(r.get(0).getResponse().getStatus()).isEqualTo(primeroCorrige ? 200 : 204);
		assertThat(r.get(1).getResponse().getStatus()).isEqualTo(409);
		assertThat(cuerpo(r.get(1))).contains("EDICION_DESACTUALIZADA");
		leer(propia, id).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.estado").value(primeroCorrige ? "PENDIENTE" : "CANCELADA"));
	}

	@Test
	void elBloqueoDeLaFamiliaTieneEsperaAcotada() throws Exception {
		try (var traba = fuente.getConnection()) {
			retenerFamilia(traba);
			crear(propia, contacto(deportista, ""), UUID.randomUUID()).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("CONFLICTO_CONCURRENCIA"));
			traba.rollback();
		}
		assertThat(cantidad(propia)).isZero();
	}

	// ---------- helpers ----------

	/** Holds the family row, queues each call in order (observed blocked in PostgreSQL) and releases. */
	private List<MvcResult> enCola(String funcion, List<Callable<MvcResult>> llamadas) throws Exception {
		try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var traba = fuente.getConnection()) {
			retenerFamilia(traba);
			var futuros = new ArrayList<Future<MvcResult>>();
			try {
				for (var llamada : llamadas) {
					futuros.add(pool.submit(llamada));
					int esperadas = futuros.size();
					int bloqueadas = 0;
					for (int i = 0; i < 100 && bloqueadas != esperadas; i++) {
						bloqueadas = jdbc.sql("""
								SELECT count(*) FROM pg_stat_activity WHERE datname=current_database()
								  AND wait_event_type='Lock' AND cardinality(pg_blocking_pids(pid)) > 0 AND query LIKE :q
								""").param("q", "%" + funcion + "%").query(Integer.class).single();
						if (bloqueadas != esperadas) {
							Thread.sleep(20);
						}
					}
					assertThat(bloqueadas).isEqualTo(esperadas);
				}
				traba.commit();
			} finally {
				traba.rollback();
			}
			var resultados = new ArrayList<MvcResult>();
			for (var f : futuros) {
				resultados.add(f.get(15, TimeUnit.SECONDS));
			}
			return resultados;
		}
	}

	private void retenerFamilia(Connection c) throws Exception {
		c.setAutoCommit(false);
		try (var s = c.prepareStatement("SELECT id FROM gestion_patin.familia WHERE id=? FOR UPDATE")) {
			s.setObject(1, propia.id());
			s.executeQuery();
		}
	}

	/** Seeds the observed state around the resolution guard, without the dedicated connection. */
	private void observar(String id) throws Exception {
		try (var c = fuente.getConnection()) {
			c.setAutoCommit(false);
			try (var s = c.createStatement()) {
				s.execute("ALTER TABLE gestion_patin.solicitud_familiar DISABLE TRIGGER auditar_resolucion_solicitud_admin");
				try (var u = c.prepareStatement("""
						UPDATE gestion_patin.solicitud_familiar SET estado='OBSERVADA', motivo_codigo='DATOS_INCOMPLETOS',
						       motivo_detalle='Revisá tu pedido.', resuelta_por=?, resuelta_en=now(), version=version+1 WHERE id=?
						""")) {
					u.setObject(1, admin);
					u.setObject(2, UUID.fromString(id));
					assertThat(u.executeUpdate()).isOne();
				}
				s.execute("ALTER TABLE gestion_patin.solicitud_familiar ENABLE TRIGGER auditar_resolucion_solicitud_admin");
				c.commit();
			} finally {
				c.rollback();
			}
		}
	}

	private record Medida(int estado, String cuerpo, int sentencias) { }

	private Medida medir(AbstractMockHttpServletRequestBuilder<?> pedido) throws Exception {
		contador.sentencias.set(0);
		var r = mvc.perform(pedido).andReturn();
		return new Medida(r.getResponse().getStatus(), cuerpo(r), contador.sentencias.get());
	}

	private static String sinId(String json) {
		return json.replaceAll("\"id\":\"[^\"]+\"", "\"id\":\"*\"");
	}

	private Familia familia(UUID escuela) {
		var f = datos.familia(escuela, "Familia sintética", true);
		return new Familia(escuela, f, datos.usuarioFamilia(escuela, f, UUID.randomUUID() + "@c5.invalid"));
	}

	private UUID vinculado(String dni, String nombre, String apellido) {
		var d = datos.deportista(propia.escuela(), dni, nombre, apellido);
		datos.vinculo(propia.escuela(), propia.id(), d, "ACTIVO", true, admin);
		return d;
	}

	private void revocar() {
		jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false WHERE familia_id=:f AND deportista_id=:d")
				.param("f", propia.id()).param("d", deportista).update();
	}

	private Map<String, Object> ficha() {
		return jdbc.sql("SELECT * FROM gestion_patin.deportista WHERE id=:d").param("d", deportista).query().singleRow();
	}

	private long cantidad(Familia f) {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_familiar WHERE familia_id=:f")
				.param("f", f.id()).query(Long.class).single();
	}

	private String texto(String sql, String id) {
		return jdbc.sql(sql).param("id", UUID.fromString(id)).query(String.class).list().getFirst();
	}

	private Cookie sesion(Familia f) {
		return new Cookie("BP_SESION", tokens.emitir(f.cuenta(), Rol.FAMILIA, f.escuela(), f.id(), 0));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T req, Familia f) throws Exception {
		return csrfDe(req, sesion(f));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrfDe(T req, Cookie sesion) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(cookie, sesion).header("X-XSRF-TOKEN", cookie.getValue());
	}

	private ResultActions crear(Familia f, String json, UUID clave) throws Exception {
		return mvc.perform(csrf(post(RUTA), f).header("Idempotency-Key", clave).contentType("application/json").content(json));
	}

	private ResultActions leer(Familia f, String id) throws Exception {
		return mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(f)));
	}

	private ResultActions corregir(Familia f, String id, String json) throws Exception {
		return mvc.perform(csrf(put(RUTA + "/{id}", id), f).contentType("application/json").content(json));
	}

	private ResultActions retirar(Familia f, String id, int version) throws Exception {
		return mvc.perform(csrf(delete(RUTA + "/{id}", id), f).param("versionEsperada", Integer.toString(version)));
	}

	private ResultActions altaC3(Familia f, String dni, UUID clave) throws Exception {
		return mvc.perform(csrf(post(RUTA_C3), f).header("Idempotency-Key", clave).contentType("application/json")
				.content(SolicitudesFamiliaHttpDbTest.altaJson(dni)));
	}

	private ResultActions altaC4(Familia f, UUID tutor, UUID clave) throws Exception {
		return mvc.perform(csrf(post(RUTA_C4), f).header("Idempotency-Key", clave).contentType("application/json")
				.content("{\"tutorId\":\"" + tutor + "\",\"deportistaId\":\"" + deportista + "\",\"tipoDeclarado\":\"MADRE\"}"));
	}

	private static String identidad(UUID deportista, String campos) {
		return "{\"deportistaId\":\"" + deportista + "\",\"tipo\":\"CORRECCION_IDENTIDAD\",\"identidad\":{" + campos + "}}";
	}

	private static String contacto(UUID deportista, String campos) {
		return "{\"deportistaId\":\"" + deportista + "\",\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{" + campos + "}}";
	}

	private static String cambioIdentidad(String campos, int version) {
		return "{\"identidad\":{" + campos + "},\"versionEsperada\":\"" + version + "\"}";
	}

	private static void iguales(String esperado, ResultActions resultado) throws Exception {
		assertThat(cuerpo(resultado.andExpect(status().isNotFound()).andReturn())).isEqualTo(esperado);
	}

	private static String cuerpo(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
	}

	/**
	 * The single-row list without its server-generated values, whose digits can contain any short forbidden value by
	 * chance. Only the exact id and the two instants are masked, and only after checking they are instants of this run.
	 */
	private static String sinValoresAleatorios(String lista, String id) {
		String limpia = lista.replace("\"" + id + "\"", "\"<id>\"");
		for (String campo : List.of("creadaEn", "actualizadaEn")) {
			String instante = JsonPath.read(lista, "$.contenido[0]." + campo);
			assertThat(java.time.OffsetDateTime.parse(instante)).isAfter(java.time.OffsetDateTime.now().minusDays(1));
			limpia = limpia.replace("\"" + campo + "\":\"" + instante + "\"", "\"" + campo + "\":\"<instante>\"");
		}
		return limpia;
	}

	private static String id(MvcResult r) throws Exception {
		return id(r, "$.id");
	}

	private static String id(MvcResult r, String ruta) throws Exception {
		return JsonPath.read(cuerpo(r), ruta);
	}
}
