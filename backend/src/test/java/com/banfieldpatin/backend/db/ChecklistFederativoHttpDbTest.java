package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * U22-2 por HTTP real: el checklist federativo identifica cada requisito con su estado, se revalida al marcar listo y al
 * presentar (409 con los requisitos incumplidos), señala un trámite listo desactualizado y la incidencia de uno ya empadronado
 * sin cambiar su estado, aplica el WADA y los responsables según la edad y no cuenta OTRO_RESPONSABLE.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true",
		"banfield.federacion.correo-institucional=club@example.invalid", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ChecklistFederativoHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	/** Fechas relativas al año actual (zona de la vigencia del apto), para que la prueba no venza con el tiempo. */
	private final int anio = java.time.LocalDate.now(com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto.ZONA).getYear();
	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID deportista;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-2-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-2.invalid", true);
		deportista = datos.deportista(escuela, "20592001", "Persona", "Sintética");
		temporada = datos.temporada(escuela, anio, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Mayores", "201", "ACTIVO");
		datos.licenciaVigente(escuela, deportista, temporada, "FEDERATIVA", admin);
	}

	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private ResultActions checklist() throws Exception {
		return mvc.perform(get("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/checklist-federativo")
				.cookie(sesion())).andExpect(status().isOk());
	}

	private String estadoDe(ResultActions r, String codigo) throws Exception {
		String json = r.andReturn().getResponse().getContentAsString();
		java.util.List<String> estados = com.jayway.jsonpath.JsonPath.read(json, "$.requisitos[?(@.codigo=='" + codigo + "')].estado");
		return estados.getFirst();
	}

	private ResultActions escribir(String sufijo, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var pedido = post("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/empadronamiento" + sufijo)
				.cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue());
		return mvc.perform(json == null ? pedido : pedido.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions transicion(String accion, int version) throws Exception {
		return escribir("/transicion", "{\"accion\":\"" + accion + "\",\"versionEsperada\":\"" + version + "\"}");
	}

	private void datosPersonales(String nacimiento) {
		jdbc.sql("""
				UPDATE gestion_patin.deportista SET cuil = '20-20592001-3', fecha_nacimiento = CAST(:n AS date),
				    nacionalidad = 'Argentina', domicilio = 'Calle Sintética 123', localidad = 'Banfield', partido = 'Lomas de Zamora',
				    codigo_postal = '1828', telefono_contacto = '1100000000'
				WHERE id = :d
				""").param("n", nacimiento).param("d", deportista).update();
	}

	/** Documento vigente del deportista; aprobado por ADMIN si corresponde (con las fechas del WADA en esa sentencia). */
	private UUID documento(String tipo, String estado, String emisionWada, String vencimientoWada) {
		boolean apto = tipo.equals("APTO_FISICO");
		UUID id = jdbc.sql("""
				INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
				    tamanio_bytes, estado, cargado_por, temporada_id, fecha_emision, medico_nombre, medico_matricula)
				VALUES (:e, :d, :tipo, 'archivo.pdf', :key, 'application/pdf', 100, 'CARGADO', :a, :t,
				        CAST(:emision AS date), :medico, :matricula)
				RETURNING id
				""").param("e", escuela).param("d", deportista).param("tipo", tipo).param("key", UUID.randomUUID().toString())
				.param("a", admin).param("t", apto ? temporada : null).param("emision", apto ? anio + "-01-01" : null)
				.param("medico", apto ? "Médica Sintética" : null).param("matricula", apto ? "MP-123" : null)
				.query(UUID.class).single();
		if (!estado.equals("CARGADO")) {
			jdbc.sql("""
					UPDATE gestion_patin.documento SET estado = :estado, revisado_por = :a, revisado_en = now(),
					    motivo_observacion = CASE WHEN :estado = 'OBSERVADO' THEN 'Ilegible' END, version = version + 1,
					    fecha_emision_wada = CAST(:ew AS date), fecha_vencimiento = CAST(:vw AS date)
					WHERE id = :id
					""").param("estado", estado).param("a", admin).param("ew", emisionWada).param("vw", vencimientoWada)
					.param("id", id).update();
		}
		return id;
	}

	@Test
	void cadaRequisitoSeIdentificaSeRevalidaAlTransicionarYSeSenalaLaIncidenciaSinTocarElEstado() throws Exception {
		var inicial = checklist().andExpect(jsonPath("$.completo").value(false)).andExpect(jsonPath("$.anio").value(anio))
				.andExpect(jsonPath("$.estadoTramite").doesNotExist());
		assertThat(estadoDe(inicial, "DATOS_PERSONALES")).isEqualTo("FALTA");
		inicial.andExpect(jsonPath("$.requisitos[?(@.codigo=='DATOS_PERSONALES')].detalle[*]").value(org.hamcrest.Matchers.hasItems("cuil", "fechaNacimiento")));
		assertThat(estadoDe(inicial, "LICENCIA_COMPETITIVA")).isEqualTo("CUMPLIDO");
		assertThat(estadoDe(inicial, "PAGO_LICENCIA")).isEqualTo("FALTA");
		assertThat(estadoDe(inicial, "APTO_FISICO")).isEqualTo("FALTA");
		assertThat(estadoDe(inicial, "CERTIFICADO_WADA")).isEqualTo("FALTA");

		// Mayor de edad: WADA exigido, responsables no aplican. Solicitud en revisión, WADA vencido, apto con matrícula no numérica.
		datosPersonales("2000-05-01");
		documento("DNI_DEPORTISTA_FRENTE", "APROBADO", null, null);
		documento("DNI_DEPORTISTA_DORSO", "APROBADO", null, null);
		UUID solicitud = documento("SOLICITUD_LICENCIA", "CARGADO", null, null);
		documento("APTO_FISICO", "APROBADO", null, null);
		documento("CERTIFICADO_WADA", "APROBADO", (anio - 2) + "-01-01", (anio - 1) + "-01-01");
		UUID comprobante = datos.comprobante(escuela, deportista, admin);
		UUID licencia = jdbc.sql("SELECT id FROM gestion_patin.licencia WHERE deportista_id = :d AND situacion = 'VIGENTE'")
				.param("d", deportista).query(UUID.class).single();
		jdbc.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				VALUES (:e, :l, CAST(:fecha AS date), :c, :a)
				""").param("e", escuela).param("l", licencia).param("fecha", anio + "-01-01").param("c", comprobante)
				.param("a", admin).update();

		var parcial = checklist().andExpect(jsonPath("$.completo").value(false))
				.andExpect(jsonPath("$.avisos").value(org.hamcrest.Matchers.hasItem("MATRICULA_MEDICO_NO_NUMERICA")));
		assertThat(estadoDe(parcial, "DATOS_PERSONALES")).isEqualTo("CUMPLIDO");
		assertThat(estadoDe(parcial, "PAGO_LICENCIA")).isEqualTo("CUMPLIDO");
		assertThat(estadoDe(parcial, "SOLICITUD_LICENCIA")).isEqualTo("EN_REVISION");
		assertThat(estadoDe(parcial, "APTO_FISICO")).isEqualTo("CUMPLIDO");
		assertThat(estadoDe(parcial, "CERTIFICADO_WADA")).isEqualTo("VENCIDO");
		assertThat(estadoDe(parcial, "RESPONSABLES")).isEqualTo("NO_APLICA");

		// Marcar listo revalida y nombra cada requisito incumplido.
		escribir("", null).andExpect(status().isCreated());
		transicion("MARCAR_LISTO", 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("REQUISITOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.detalles[*].campo").value(org.hamcrest.Matchers.containsInAnyOrder(
						"SOLICITUD_LICENCIA", "CERTIFICADO_WADA")));

		jdbc.sql("UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), version = version + 1 WHERE id = :id")
				.param("a", admin).param("id", solicitud).update();
		documento("CERTIFICADO_WADA", "APROBADO", anio + "-01-01", (anio + 1) + "-12-31");
		checklist().andExpect(jsonPath("$.completo").value(true)).andExpect(jsonPath("$.estadoTramite").value("PENDIENTE"));
		transicion("MARCAR_LISTO", 0).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("LISTO_PARA_PRESENTAR"));

		// Un DNI observado después deja el trámite listo desactualizado y la presentación vuelve a exigir el checklist.
		UUID frente = jdbc.sql("SELECT id FROM gestion_patin.documento WHERE deportista_id = :d AND tipo = 'DNI_DEPORTISTA_FRENTE' AND vigente")
				.param("d", deportista).query(UUID.class).single();
		jdbc.sql("UPDATE gestion_patin.documento SET estado = 'OBSERVADO', motivo_observacion = 'Ilegible', version = version + 1 WHERE id = :id")
				.param("id", frente).update();
		var desactualizado = checklist().andExpect(jsonPath("$.desactualizado").value(true))
				.andExpect(jsonPath("$.estadoTramite").value("LISTO_PARA_PRESENTAR"));
		assertThat(estadoDe(desactualizado, "DNI_DEPORTISTA_FRENTE")).isEqualTo("OBSERVADO");
		transicion("REGISTRAR_PRESENTACION", 1).andExpect(status().isConflict())
				.andExpect(jsonPath("$.detalles[*].campo").value(org.hamcrest.Matchers.contains("DNI_DEPORTISTA_FRENTE")));

		jdbc.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", frente).update();
		documento("DNI_DEPORTISTA_FRENTE", "APROBADO", null, null);
		transicion("REGISTRAR_PRESENTACION", 1).andExpect(status().isOk());
		transicion("REGISTRAR_CONFIRMACION", 2).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EMPADRONADO"));

		// Un comprobante que deja de ser válido no satisface el pago: se conserva el pago y el empadronamiento, con incidencia.
		jdbc.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", comprobante).update();
		var incidencia = checklist().andExpect(jsonPath("$.completo").value(false)).andExpect(jsonPath("$.incidencia").value(true))
				.andExpect(jsonPath("$.estadoTramite").value("EMPADRONADO"));
		assertThat(estadoDe(incidencia, "PAGO_LICENCIA")).isEqualTo("OBSERVADO");
		incidencia.andExpect(jsonPath("$.requisitos[?(@.codigo=='PAGO_LICENCIA')].detalle[0]").value("COMPROBANTE_INVALIDO"));
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.pago_licencia WHERE licencia_id = :l").param("l", licencia)
				.query(Long.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT estado FROM gestion_patin.empadronamiento WHERE deportista_id = :d").param("d", deportista)
				.query(String.class).single()).isEqualTo("EMPADRONADO");
	}

	@Test
	void unMenorNecesitaUnResponsableVerificadoYOtroResponsableNoCuentaYElWadaNoAplica() throws Exception {
		datosPersonales((anio - 10) + "-03-01");
		var sinResponsables = checklist();
		assertThat(estadoDe(sinResponsables, "CERTIFICADO_WADA")).isEqualTo("NO_APLICA");
		assertThat(estadoDe(sinResponsables, "RESPONSABLES")).isEqualTo("FALTA");

		UUID familia = datos.familia(escuela, "Familia sintética", true);
		datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		UUID otro = datos.tutor(escuela, familia, "Otra", "Persona");
		UUID madre = datos.tutor(escuela, familia, "Madre", "Sintética");
		responsable(familia, otro, "OTRO_RESPONSABLE");
		var soloOtro = checklist();
		assertThat(estadoDe(soloOtro, "RESPONSABLES")).isEqualTo("FALTA");
		soloOtro.andExpect(jsonPath("$.requisitos[?(@.codigo=='RESPONSABLES')].detalle[0]")
				.value("OTRO_RESPONSABLE_NO_ALCANZA"));

		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion = 'DECLARADO' WHERE id = :t").param("t", madre).update();
		responsable(familia, madre, "MADRE");
		assertThat(estadoDe(checklist(), "RESPONSABLES")).isEqualTo("EN_REVISION");
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion = 'VERIFICADO' WHERE id = :t").param("t", madre).update();
		assertThat(estadoDe(checklist(), "RESPONSABLES")).isEqualTo("CUMPLIDO");
	}

	@Test
	void sinFechaDeNacimientoNoFallaYLaTransicionNombraLosRequisitos() throws Exception {
		jdbc.sql("""
				UPDATE gestion_patin.deportista SET cuil = '20-20592001-3', nacionalidad = 'Argentina', domicilio = 'Calle 1',
				    localidad = 'Banfield', partido = 'Lomas de Zamora', codigo_postal = '1828', telefono_contacto = '1100000000',
				    fecha_nacimiento = NULL
				WHERE id = :d
				""").param("d", deportista).update();
		var sinNacimiento = checklist().andExpect(jsonPath("$.requisitos[?(@.codigo=='DATOS_PERSONALES')].detalle[*]").value(
				org.hamcrest.Matchers.contains("fechaNacimiento")));
		assertThat(estadoDe(sinNacimiento, "CERTIFICADO_WADA")).isEqualTo("FALTA");
		assertThat(estadoDe(sinNacimiento, "RESPONSABLES")).isEqualTo("FALTA");
		escribir("", null).andExpect(status().isCreated());
		transicion("MARCAR_LISTO", 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("REQUISITOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.detalles[*].campo").value(org.hamcrest.Matchers.hasItem("DATOS_PERSONALES")));
	}

	@Test
	void soloAdminLeeElChecklistYOtraEscuelaNoLoEncuentra() throws Exception {
		UUID familia = datos.familia(escuela, "Familia sintética", true);
		UUID cuenta = datos.usuarioFamilia(escuela, familia, "familia@u22-2.invalid");
		String ruta = "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/checklist-federativo";
		mvc.perform(get(ruta).cookie(new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0))))
				.andExpect(status().isForbidden());
		UUID otra = datos.escuela("u22-2-otra-" + UUID.randomUUID());
		UUID otroAdmin = datos.admin(otra, "admin-otra@u22-2.invalid", true);
		mvc.perform(get(ruta).cookie(new Cookie("BP_SESION", tokens.emitir(otroAdmin, Rol.ADMIN, otra, null, 0))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
	}

	@Test
	void unDeportistaInactivoYUnCorreoInstitucionalSinConfigurarNoCumplenYElConfiguradoSeAvisaComoCompartido() throws Exception {
		var configurado = checklist().andExpect(jsonPath("$.avisos").value(
				org.hamcrest.Matchers.hasItem("CORREO_INSTITUCIONAL_COMPARTIDO")));
		assertThat(estadoDe(configurado, "DEPORTISTA_ACTIVO")).isEqualTo("CUMPLIDO");
		assertThat(estadoDe(configurado, "CORREO_FEDERATIVO")).isEqualTo("CUMPLIDO");
		assertThat(configurado.andReturn().getResponse().getContentAsString()).doesNotContain("club@example.invalid");

		datos.desactivarDeportista(deportista);
		assertThat(estadoDe(checklist(), "DEPORTISTA_ACTIVO")).isEqualTo("FALTA");

		var sinCorreo = new com.banfieldpatin.backend.empadronamiento.checklist.ChecklistFederativoService(jdbc,
				java.time.Clock.systemUTC(),
				new com.banfieldpatin.backend.empadronamiento.checklist.CorreoFederativoPropiedades(" "));
		assertThat(sinCorreo.incumplidos(escuela, deportista, temporada)).contains("CORREO_FEDERATIVO", "DEPORTISTA_ACTIVO");
	}

	private void responsable(UUID familia, UUID tutor, String tipo) {
		jdbc.sql("""
				INSERT INTO gestion_patin.tutor_deportista
				    (escuela_id, familia_id, tutor_id, deportista_id, tipo, solicitud_id, huella_solicitud, creado_por)
				VALUES (:e, :f, :t, :d, :tipo, :s, repeat('a', 64), :a)
				""").param("e", escuela).param("f", familia).param("t", tutor).param("d", deportista).param("tipo", tipo)
				.param("s", UUID.randomUUID()).param("a", admin).update();
	}
}
