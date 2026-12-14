package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
 * U21-BIS C5-4 over HTTP with the full security chain and PostgreSQL 17: a family asks to correct the identity of one of its
 * verified adults. A request is a declaration: it never compares with, nor changes, any adult.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.autoservicio.correcciones.habilitado=true",
		"banfield.autoservicio.correcciones.tope-abiertas=3", "banfield.autoservicio.correcciones.tope-claves=6",
		"banfield.autoservicio.solicitudes.habilitado=true", "banfield.autoservicio.responsabilidades.habilitado=true",
		"banfield.autoservicio.perfil-habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
@ExtendWith(OutputCaptureExtension.class)
class SolicitudesCorreccionAdultoHttpDbTest extends BaseDbTest {

	private static final String RUTA = "/api/familia/solicitudes/correcciones";
	private static final String RUTA_ADMIN = "/api/admin/solicitudes-familiares";
	private static final String DNI = "20599001";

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
	private UUID adulto;

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
		}
		datos = new DatosDb(jdbc);
		var escuela = datos.escuela("c54-" + UUID.randomUUID());
		propia = familia(escuela);
		otra = familia(escuela);
		externa = familia(datos.escuela("c54-" + UUID.randomUUID()));
		admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
		adulto = adulto("Adulta", "Ficha");
	}

	@AfterEach
	void limpiar() {
		for (var e : List.of(propia.escuela(), externa.escuela())) {
			for (String tabla : List.of("solicitud_correccion_adulto_clave", "solicitud_correccion_adulto",
					"solicitud_correccion_clave", "solicitud_correccion", "solicitud_familiar")) {
				if (jdbc.sql("SELECT to_regclass(:n) IS NOT NULL").param("n", "gestion_patin." + tabla)
						.query(Boolean.class).single()) {
					jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", e).update();
				}
			}
			datos.limpiarEscuela(e);
		}
	}

	// ---------- creation and own reading ----------

	@Test
	void identidadNormalizadaSeLeePropiaConDniEnmascaradoSinTocarAlAdulto() throws Exception {
		var antes = ficha(adulto);
		var alta = crear(propia, cuerpoAlta(adulto, "\"dni\":\" 20.599.001 \",\"nombre\":\"  Propuesta  \",\"apellido\":\"   \""),
				UUID.randomUUID()).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(header().string("Cache-Control", "no-store")).andReturn();
		var id = id(alta);
		assertThat(alta.getResponse().getHeader("Location")).isEqualTo(RUTA + "/" + id);
		assertThat(claves(alta, "$")).containsExactlyInAnyOrder("id", "estado");

		var detalle = leer(propia, id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.tipo").value("CORRECCION_IDENTIDAD_ADULTO")).andExpect(jsonPath("$.version").value("0"))
				.andExpect(jsonPath("$.tutorId").value(adulto.toString()))
				.andExpect(jsonPath("$.adulto.nombre").value("Adulta"))
				.andExpect(jsonPath("$.adulto.apellido").value("Ficha"))
				.andExpect(jsonPath("$.identidad.nombre").value("Propuesta"))
				.andExpect(jsonPath("$.identidad.dniEnmascarado").value("•••••001")).andReturn();
		assertThat(claves(detalle, "$.identidad")).containsExactlyInAnyOrder("nombre", "dniEnmascarado");
		assertThat(claves(detalle, "$")).containsExactlyInAnyOrder("id", "tipo", "estado", "version", "creadaEn",
				"actualizadaEn", "tutorId", "adulto", "identidad");
		assertThat(cuerpo(detalle)).doesNotContain(DNI);

		var lista = lista(propia).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.contenido[0].tipo").value("CORRECCION_IDENTIDAD_ADULTO"))
				.andExpect(jsonPath("$.contenido[0].adulto.nombre").value("Adulta"))
				.andExpect(jsonPath("$.contenido[0].deportista").doesNotHaveJsonPath()).andReturn();
		assertThat(sinIdsNiFechas(cuerpo(lista))).doesNotContain("Propuesta", "001", "identidad\"");
		assertThat(ficha(adulto)).isEqualTo(antes);
		assertThat(texto("SELECT dni || ' ' || nombre FROM gestion_patin.solicitud_correccion_adulto WHERE solicitud_id=:id", id))
				.isEqualTo(DNI + " Propuesta");
	}

	@Test
	void cuerpoCerradoYValidacionSinEcoNiFilas(CapturedOutput salida) throws Exception {
		var secreto = "secreto-77";
		var base = "{\"tutorId\":\"" + adulto + "\",\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",";
		for (var json : List.of(
				base + "\"identidad\":{}}",
				base + "\"identidad\":{\"nombre\":\"  \",\"dni\":\"\"}}",
				base + "\"identidad\":{\"dni\":\"" + secreto + "\"}}",
				base + "\"identidad\":{\"cuil\":\"20205990012\"}}",
				base + "\"identidad\":{\"nombre\":\"x\",\"fechaNacimiento\":\"2012-03-04\"}}",
				base + "\"identidad\":{\"nombre\":\"x\",\"email\":\"" + secreto + "\"}}",
				base + "\"identidad\":{\"nombre\":\"" + secreto + "\\u0000\"}}",
				base + "\"identidad\":{\"apellido\":\"" + secreto + "x".repeat(100) + "\"}}",
				base + "\"contacto\":{}}",
				base + "\"identidad\":{\"nombre\":\"x\"},\"contacto\":{}}",
				base + "\"identidad\":{\"nombre\":\"x\"},\"deportistaId\":\"" + adulto + "\"}",
				base + "\"identidad\":{\"nombre\":\"x\"},\"familiaId\":\"" + secreto + "\"}",
				"{\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",\"identidad\":{\"nombre\":\"x\"}}",
				"{\"tutorId\":\"" + adulto + "\",\"deportistaId\":\"" + adulto + "\",\"tipo\":\"CORRECCION_IDENTIDAD\","
						+ "\"identidad\":{\"nombre\":\"x\"}}",
				"{\"tutorId\":\"" + adulto + "\",\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{}}")) {
			var r = crear(propia, json, UUID.randomUUID()).andReturn();
			assertThat(r.getResponse().getStatus()).as(json).isEqualTo(400);
			assertThat(cuerpo(r)).doesNotContain(secreto);
		}
		// A missing target keeps naming the field that is missing.
		crear(propia, "{\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{}}", UUID.randomUUID()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0].campo").value("deportistaId"));
		crear(propia, "{\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",\"identidad\":{\"nombre\":\"x\"}}", UUID.randomUUID())
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detalles[0].campo").value("tutorId"));
		assertThat(cantidad(propia)).isZero();

		var id = id(crear(propia, cuerpoAlta(adulto, "\"nombre\":\"X\""), UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		for (var json : List.of("{\"contacto\":{},\"versionEsperada\":\"0\"}",
				cambio("\"cuil\":\"20205990012\"", 0), cambio("\"nombre\":\"Y\",\"fechaNacimiento\":\"2012-03-04\"", 0),
				cambio("", 0), "{\"identidad\":{\"nombre\":\"Y\"},\"tutorId\":\"" + adulto + "\",\"versionEsperada\":\"0\"}")) {
			var r = corregir(propia, id, json).andReturn();
			assertThat(r.getResponse().getStatus()).as(json).isEqualTo(400);
		}
		leer(propia, id).andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.identidad.nombre").value("X"));
		assertThat(salida.getAll()).doesNotContain(secreto);
	}

	// ---------- eligibility ----------

	@Test
	void soloAdultosActivosVerificadosDeLaPropiaFamiliaElRestoEsElMismo404() throws Exception {
		var esperado = cuerpo(leer(propia, UUID.randomUUID().toString()).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA")).andReturn());
		var deOtra = datos.tutor(otra.escuela(), otra.id(), "Ajena", "Sintética");
		var deExterna = datos.tutor(externa.escuela(), externa.id(), "Externa", "Sintética");
		var declarado = adulto("Declarada", "Sintética");
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion='DECLARADO' WHERE id=:t").param("t", declarado).update();
		var observado = adulto("Observada", "Sintética");
		jdbc.sql("""
				UPDATE gestion_patin.tutor SET verificacion='OBSERVADO', motivo_observacion='x', verificado_por=:a,
				       verificado_en=now() WHERE id=:t
				""").param("a", admin).param("t", observado).update();
		var inactivo = adulto("Inactiva", "Sintética");
		jdbc.sql("UPDATE gestion_patin.tutor SET activo=false WHERE id=:t").param("t", inactivo).update();
		var segunda = segundaCuenta(propia);
		var ajeno = adulto("Cuenta", "Propia");
		asignarCuenta(ajeno, segunda.cuenta());

		for (var t : List.of(deOtra, deExterna, declarado, observado, inactivo, ajeno, UUID.randomUUID())) {
			iguales(esperado, crear(propia, cuerpoAlta(t, "\"nombre\":\"X\""), UUID.randomUUID()));
		}
		iguales(esperado, crear(externa, cuerpoAlta(adulto, "\"nombre\":\"X\""), UUID.randomUUID()));
		assertThat(cantidad(propia)).isZero();

		// The account of that adult can ask; an adult without account is open to any account of the family.
		crear(segunda, cuerpoAlta(ajeno, "\"nombre\":\"X\""), UUID.randomUUID()).andExpect(status().isCreated());
		crear(segunda, cuerpoAlta(adulto, "\"nombre\":\"X\""), UUID.randomUUID()).andExpect(status().isCreated());

		var id = id(lista(segunda).andReturn(), "$.contenido[0].id");
		for (var ajena : List.of(otra, externa)) {
			iguales(esperado, leer(ajena, id));
			iguales(esperado, corregir(ajena, id, cambio("\"nombre\":\"Y\"", 0)));
			iguales(esperado, retirar(ajena, id, 0));
			lista(ajena).andExpect(jsonPath("$.totalElementos").value(0));
		}
	}

	@Test
	void otraCuentaDeLaFamiliaNoLeeDatosNiOperaSobreElAdultoConCuentaPropia() throws Exception {
		var segunda = segundaCuenta(propia);
		asignarCuenta(adulto, segunda.cuenta());
		var id = id(crear(segunda, cuerpoAlta(adulto, "\"nombre\":\"Propuesta\""), UUID.randomUUID())
				.andExpect(status().isCreated()).andReturn());
		observar(id);
		var lista = lista(propia).andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].adulto").doesNotHaveJsonPath()).andReturn();
		var detalle = leer(propia, id).andExpect(status().isOk()).andReturn();
		sinDatosDelAdulto(detalle);
		assertThat(cuerpo(lista) + cuerpo(detalle)).doesNotContain("Adulta", "Propuesta", adulto.toString());
		var esperado = cuerpo(leer(propia, UUID.randomUUID().toString()).andReturn());
		iguales(esperado, corregir(propia, id, cambio("\"nombre\":\"Otra\"", 1)));
		iguales(esperado, retirar(propia, id, 1));
		// Not even a stale version tells that account anything else.
		iguales(esperado, retirar(propia, id, 0));
		leer(segunda, id).andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.adulto.nombre").value("Adulta"));
		retirar(segunda, id, 1).andExpect(status().isNoContent());
	}

	@Test
	void adultoQueDejaDeSerElegibleDejaVerYRetirarSinSusDatos() throws Exception {
		var clave = UUID.randomUUID();
		var json = cuerpoAlta(adulto, "\"nombre\":\"Propuesta\",\"dni\":\"" + DNI + "\"");
		var alta = crear(propia, json, clave).andReturn();
		var id = id(alta);
		observar(id);
		var segunda = segundaCuenta(propia);
		for (String cambioDeEstado : List.of("activo=false", "verificacion='DECLARADO'",
				"usuario_id='" + segunda.cuenta() + "', vinculo_cuenta='VERIFICADO'")) {
			jdbc.sql("UPDATE gestion_patin.tutor SET " + cambioDeEstado + " WHERE id=:t").param("t", adulto).update();
			var lista = lista(propia).andExpect(jsonPath("$.contenido[0].adulto").doesNotHaveJsonPath()).andReturn();
			var detalle = leer(propia, id).andExpect(status().isOk()).andReturn();
			sinDatosDelAdulto(detalle);
			assertThat(cuerpo(lista) + cuerpo(detalle)).as(cambioDeEstado).doesNotContain(adulto.toString());
			assertThat(sinIdsNiFechas(cuerpo(lista) + cuerpo(detalle))).as(cambioDeEstado)
					.doesNotContain("Adulta", "Propuesta", "001");
			corregir(propia, id, cambio("\"nombre\":\"Otra\"", 1)).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
			crear(propia, json, UUID.randomUUID()).andExpect(status().isNotFound());
			assertThat(cuerpo(crear(propia, json, clave).andExpect(status().isCreated()).andReturn())).isEqualTo(cuerpo(alta));
			jdbc.sql("UPDATE gestion_patin.tutor SET activo=true, verificacion='VERIFICADO', usuario_id=NULL, vinculo_cuenta=NULL WHERE id=:t")
					.param("t", adulto).update();
		}
		jdbc.sql("UPDATE gestion_patin.tutor SET activo=false WHERE id=:t").param("t", adulto).update();
		retirar(propia, id, 1).andExpect(status().isNoContent());
	}

	/** S40: once the adult has an account, a request somebody else opened can no longer be edited nor taken over. */
	@Test
	void trasElReclamoLaSolicitudAbiertaPorOtraCuentaSoloSePuedeRetirar() throws Exception {
		var reclamante = segundaCuenta(propia);
		var json = cuerpoAlta(adulto, "\"nombre\":\"Propuesta\"");
		var clave = UUID.randomUUID();
		var id = id(crear(propia, json, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		// The claimant repeated it while the adult had no account: that key keeps replaying its result.
		crear(reclamante, json, clave).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		observar(id);
		reclamar(reclamante, adulto);
		var antes = foto(id);

		for (var cuenta : List.of(reclamante, propia)) {
			var lista = lista(cuenta).andExpect(jsonPath("$.contenido[0].id").value(id))
					.andExpect(jsonPath("$.contenido[0].adulto").doesNotHaveJsonPath()).andReturn();
			var detalle = leer(cuenta, id).andExpect(status().isOk()).andReturn();
			sinDatosDelAdulto(detalle);
			assertThat(cuerpo(lista) + cuerpo(detalle)).doesNotContain("Adulta", "Propuesta", adulto.toString());
			corregir(cuenta, id, cambio("\"nombre\":\"Otra\"", 1)).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
		}
		// The function refuses it too, whatever the application does.
		assertThat(jdbc.sql("""
				SELECT gestion_patin.c5_transicionar_solicitud_adulto(:e,:f,:u,:id,1,'CORRECCION_IDENTIDAD_ADULTO',
				    '{"nombre":"Otra"}'::jsonb)
				""").param("e", propia.escuela()).param("f", propia.id()).param("u", reclamante.cuenta())
				.param("id", UUID.fromString(id)).query(String.class).single()).isEqualTo("SOLICITUD_NO_ENCONTRADA");
		for (var pedido : List.of(json, cuerpoAlta(adulto, "\"nombre\":\"Distinta\""))) {
			crear(reclamante, pedido, UUID.randomUUID()).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("SOLICITUD_ABIERTA_DUPLICADA"));
		}
		crear(reclamante, json, clave).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		assertThat(foto(id)).isEqualTo(antes);

		retirar(reclamante, id, 1).andExpect(status().isNoContent());
		var nueva = id(crear(reclamante, json, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		assertThat(nueva).isNotEqualTo(id);
		leer(reclamante, nueva).andExpect(jsonPath("$.identidad.nombre").value("Propuesta"));
	}

	@Test
	void trasElReclamoLaCreadoraPuedeRetirarYLaPropiaDeQuienReclamaSigueVigente() throws Exception {
		var reclamante = segundaCuenta(propia);
		var otroAdulto = adulto("Segunda", "Persona");
		var ajena = id(crear(propia, cuerpoAlta(adulto, "\"nombre\":\"Propuesta\""), UUID.randomUUID()).andReturn());
		reclamar(reclamante, adulto);
		retirar(propia, ajena, 0).andExpect(status().isNoContent());

		var tercera = segundaCuenta(propia);
		var suya = id(crear(tercera, cuerpoAlta(otroAdulto, "\"nombre\":\"Suya\""), UUID.randomUUID()).andReturn());
		reclamar(tercera, otroAdulto);
		leer(tercera, suya).andExpect(jsonPath("$.identidad.nombre").value("Suya"));
		corregir(tercera, suya, cambio("\"nombre\":\"Corregida\"", 0)).andExpect(status().isOk())
				.andExpect(jsonPath("$.identidad.nombre").value("Corregida"));
		crear(tercera, cuerpoAlta(otroAdulto, "\"nombre\":\"Corregida\""), UUID.randomUUID()).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(suya));
	}

	/** «Soy yo», over the real route. */
	private void reclamar(Familia cuenta, UUID tutor) throws Exception {
		var version = jdbc.sql("SELECT version FROM gestion_patin.tutor WHERE id=:t").param("t", tutor).query(Long.class).single();
		mvc.perform(csrf(post("/api/familia/mi-perfil/reclamar-tutor"), cuenta).contentType("application/json")
				.content("{\"tutorId\":\"" + tutor + "\",\"versionEsperada\":\"" + version + "\"}"))
				.andExpect(status().isOk());
	}

	private String foto(String id) {
		return texto("""
				SELECT row_to_json(s)::text || row_to_json(a)::text FROM gestion_patin.solicitud_familiar s
				JOIN gestion_patin.solicitud_correccion_adulto a ON a.solicitud_id=s.id WHERE s.id=:id
				""", id);
	}

	// ---------- no oracle ----------

	@Test
	void crearYCorregirSonIgualesExistaONoUnDuplicado() throws Exception {
		var segundo = adulto("Segunda", "Persona");
		// The proposed identity already belongs to an adult of the own family and to one of another family.
		for (var f : List.of(propia, otra)) {
			var t = datos.tutor(f.escuela(), f.id(), "Repetida", "Sintética");
			jdbc.sql("UPDATE gestion_patin.tutor SET dni=:d WHERE id=:t").param("d", DNI).param("t", t).update();
		}
		var con = medir(csrf(post(RUTA), propia).header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
				.content(cuerpoAlta(adulto, "\"nombre\":\"Repetida\",\"apellido\":\"Sintética\",\"dni\":\"" + DNI + "\"")));
		var sin = medir(csrf(post(RUTA), propia).header("Idempotency-Key", UUID.randomUUID()).contentType("application/json")
				.content(cuerpoAlta(segundo, "\"nombre\":\"Nueva\",\"apellido\":\"Distinta\",\"dni\":\"20599002\"")));
		assertThat(con.estado()).isEqualTo(201).isEqualTo(sin.estado());
		assertThat(con.sentencias()).isPositive().isEqualTo(sin.sentencias());
		assertThat(sinId(con.cuerpo())).isEqualTo(sinId(sin.cuerpo()));

		var conCambio = medir(csrf(put(RUTA + "/{id}", (Object) JsonPath.read(con.cuerpo(), "$.id")), propia)
				.contentType("application/json").content(cambio("\"dni\":\"" + DNI + "\"", 0)));
		var sinCambio = medir(csrf(put(RUTA + "/{id}", (Object) JsonPath.read(sin.cuerpo(), "$.id")), propia)
				.contentType("application/json").content(cambio("\"dni\":\"20599003\"", 0)));
		assertThat(conCambio.estado()).isEqualTo(200).isEqualTo(sinCambio.estado());
		assertThat(conCambio.sentencias()).isEqualTo(sinCambio.sentencias());
		assertThat(conCambio.cuerpo()).doesNotContain("Repetida");
	}

	// ---------- idempotency, duplicates, quotas ----------

	@Test
	void reenvioDuplicadoAbiertoYClaveCompartidaConLasOtrasCorrecciones() throws Exception {
		var clave = UUID.randomUUID();
		var json = cuerpoAlta(adulto, "\"dni\":\"20.599.001\"");
		var alta = crear(propia, json, clave).andExpect(status().isCreated()).andReturn();
		var id = id(alta);
		var replay = crear(propia, cuerpoAlta(adulto, "\"dni\":\"" + DNI + "\""), clave).andExpect(status().isCreated()).andReturn();
		assertThat(cuerpo(replay)).isEqualTo(cuerpo(alta));
		var deportista = vinculado("30111222");
		for (var otroEnvio : List.of(cuerpoAlta(adulto, "\"dni\":\"20599002\""), contacto(deportista))) {
			crear(propia, otroEnvio, clave).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		}
		var claveDeportista = UUID.randomUUID();
		crear(propia, contacto(deportista), claveDeportista).andExpect(status().isCreated());
		crear(propia, json, claveDeportista).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));

		crear(propia, json, UUID.randomUUID()).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
				.andExpect(header().doesNotExist("Location"));
		crear(propia, cuerpoAlta(adulto, "\"dni\":\"20599002\""), UUID.randomUUID()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_ABIERTA_DUPLICADA"));

		retirar(propia, id, 0).andExpect(status().isNoContent());
		crear(propia, json, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.estado").value("PENDIENTE"));
		jdbc.sql("UPDATE gestion_patin.solicitud_correccion_adulto_clave SET creada_en=clock_timestamp()-interval '31 days', vence_en=clock_timestamp()-interval '1 day' WHERE clave=:k")
				.param("k", clave).update();
		assertThat(id(crear(propia, json, clave).andExpect(status().isCreated()).andReturn())).isNotEqualTo(id);
	}

	@Test
	void cuposCompartidosConLasCorreccionesDeDeportistas() throws Exception {
		var primera = cuerpoAlta(adulto, "\"nombre\":\"Uno\"");
		var deportista = vinculado("30111222");
		crear(propia, primera, UUID.randomUUID()).andExpect(status().isCreated());
		crear(propia, contacto(deportista), UUID.randomUUID()).andExpect(status().isCreated());
		crear(propia, cuerpoAlta(adulto("Segunda", "Persona"), "\"nombre\":\"Dos\""), UUID.randomUUID())
				.andExpect(status().isCreated());
		var tercero = adulto("Tercera", "Persona");
		for (var pedido : List.of(cuerpoAlta(tercero, "\"nombre\":\"Tres\""), contacto(vinculado("30111333")))) {
			crear(propia, pedido, UUID.randomUUID()).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("TOPE_SOLICITUDES_ALCANZADO"));
		}
		for (var pedido : List.of(primera, contacto(deportista), primera)) {
			crear(propia, pedido, UUID.randomUUID()).andExpect(status().isOk());
		}
		for (var pedido : List.of(primera, contacto(deportista))) {
			crear(propia, pedido, UUID.randomUUID()).andExpect(status().isTooManyRequests())
					.andExpect(jsonPath("$.codigo").value("TOPE_CLAVES_IDEMPOTENTES_ALCANZADO"));
		}
		lista(propia).andExpect(jsonPath("$.totalElementos").value(3));
	}

	// ---------- lifecycle and audit ----------

	@Test
	void cicloVersionadoYAuditoriaSinValores(CapturedOutput salida) throws Exception {
		var clave = UUID.randomUUID();
		var id = id(crear(propia, cuerpoAlta(adulto, "\"nombre\":\"Reservado77\",\"dni\":\"" + DNI + "\""), clave).andReturn());
		observar(id);
		leer(propia, id).andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.motivoCodigo").value("DATOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.motivoDetalle").value("Revisá tu pedido."));
		var cambio = cambio("\"apellido\":\"Reservado88\"", 1);
		corregir(propia, id, cambio).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.version").value("2"))
				.andExpect(jsonPath("$.identidad.apellido").value("Reservado88"))
				.andExpect(jsonPath("$.identidad.nombre").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.dniEnmascarado").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.motivoCodigo").doesNotHaveJsonPath());
		corregir(propia, id, cambio).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		retirar(propia, id, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		var antes = ficha(adulto);
		retirar(propia, id, 2).andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
		retirar(propia, id, 3).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
		corregir(propia, id, cambio("\"nombre\":\"Z\"", 3)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
		leer(propia, id).andExpect(jsonPath("$.estado").value("CANCELADA")).andExpect(jsonPath("$.version").value("3"));
		assertThat(ficha(adulto)).isEqualTo(antes);

		assertThat(jdbc.sql("SELECT accion FROM gestion_patin.auditoria WHERE recurso_id=:id ORDER BY id")
				.param("id", UUID.fromString(id)).query(String.class).list())
				.containsExactly("SOLICITUD_CORRECCION_CREADA", "SOLICITUD_CORRECCION_CORREGIDA", "SOLICITUD_CORRECCION_CANCELADA");
		var filas = jdbc.sql("SELECT row_to_json(a)::text FROM gestion_patin.auditoria a WHERE escuela_id=:e")
				.param("e", propia.escuela()).query(String.class).list().toString();
		var huella = texto("SELECT huella FROM gestion_patin.solicitud_correccion_adulto_clave WHERE solicitud_id=:id", id);
		assertThat(filas).doesNotContain("Reservado", DNI, huella, clave.toString(), "Adulta");
		assertThat(salida.getAll()).doesNotContain("Reservado", DNI, huella);
	}

	// ---------- the other ADMIN inboxes never include an adult correction ----------

	@Test
	void lasOtrasBandejasAdministrativasNoListanLaCorreccionDeAdulto() throws Exception {
		crear(propia, cuerpoAlta(adulto, "\"nombre\":\"X\""), UUID.randomUUID()).andExpect(status().isCreated());
		var cuentaAdmin = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, propia.escuela(), null, 0));
		for (String tipo : List.of("ALTA_DEPORTISTA", "RESPONSABILIDAD", "CORRECCION_IDENTIDAD", "CORRECCION_CONTACTO")) {
			mvc.perform(get(RUTA_ADMIN).param("tipo", tipo).cookie(cuentaAdmin)).andExpect(status().isOk())
					.andExpect(jsonPath("$.totalElementos").value(0)).andExpect(jsonPath("$.pendientes").value(0));
		}
	}

	private void sinDatosDelAdulto(MvcResult detalle) throws Exception {
		assertThat(claves(detalle, "$")).doesNotContain("tutorId", "adulto", "identidad", "motivoDetalle");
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

	private Familia segundaCuenta(Familia f) {
		return new Familia(f.escuela(), f.id(), datos.usuarioFamilia(f.escuela(), f.id(), UUID.randomUUID() + "@c5.invalid"));
	}

	/** An adult loaded by the club: active, verified and without account. */
	private UUID adulto(String nombre, String apellido) {
		return datos.tutor(propia.escuela(), propia.id(), nombre, apellido);
	}

	private void asignarCuenta(UUID tutor, UUID cuenta) {
		jdbc.sql("UPDATE gestion_patin.tutor SET usuario_id=:u, vinculo_cuenta='VERIFICADO' WHERE id=:t")
				.param("u", cuenta).param("t", tutor).update();
	}

	private UUID vinculado(String dni) {
		var d = datos.deportista(propia.escuela(), dni, "Patinadora", "Ficha");
		datos.vinculo(propia.escuela(), propia.id(), d, "ACTIVO", true, admin);
		return d;
	}

	private Map<String, Object> ficha(UUID tutor) {
		return jdbc.sql("SELECT * FROM gestion_patin.tutor WHERE id=:t").param("t", tutor).query().singleRow();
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

	private ResultActions lista(Familia f) throws Exception {
		return mvc.perform(get(RUTA).cookie(sesion(f))).andExpect(status().isOk());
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

	private static String cuerpoAlta(UUID tutor, String campos) {
		return "{\"tutorId\":\"" + tutor + "\",\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",\"identidad\":{" + campos + "}}";
	}

	private static String contacto(UUID deportista) {
		return "{\"deportistaId\":\"" + deportista + "\",\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{}}";
	}

	private static String cambio(String campos, int version) {
		return "{\"identidad\":{" + campos + "},\"versionEsperada\":\"" + version + "\"}";
	}

	private static void iguales(String esperado, ResultActions resultado) throws Exception {
		assertThat(cuerpo(resultado.andExpect(status().isNotFound()).andReturn())).isEqualTo(esperado);
	}

	private static List<String> claves(MvcResult r, String ruta) throws Exception {
		return ((Map<?, ?>) JsonPath.read(cuerpo(r), ruta)).keySet().stream().map(String::valueOf).toList();
	}

	/**
	 * Los identificadores y las fechas son aleatorios y a veces contienen «001», la cola del DNI que se busca: se quitan antes
	 * de buscarla. Todo lo demás, incluido el DNI entero o enmascarado, queda.
	 */
	private static String sinIdsNiFechas(String cuerpo) {
		return cuerpo.replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "")
				.replaceAll("\\d{4}-\\d{2}-\\d{2}(T[0-9:.]+(Z|[+-][0-9:]+)?)?", "");
	}

	@Test
	void laBusquedaDeLaColaDelDniIgnoraSoloIdentificadoresYFechas() {
		assertThat(sinIdsNiFechas("{\"id\":\"a001b001-0010-4001-8001-001001001001\",\"en\":\"2001-05-04T10:00:00.001Z\"}"))
				.doesNotContain("001");
		for (String fuga : List.of("\"20599001\"", "\"20.599.001\"", "\"•••••001\"")) {
			assertThat(sinIdsNiFechas(fuga)).isEqualTo(fuga);
		}
	}

	private static String cuerpo(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
	}

	private static String id(MvcResult r) throws Exception {
		return id(r, "$.id");
	}

	private static String id(MvcResult r, String ruta) throws Exception {
		return JsonPath.read(cuerpo(r), ruta);
	}
}
