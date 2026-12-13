package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;


/** U22-8 T8-2 por HTTP real: el paquete de preparación sale de los datos actuales y no inventa responsables. */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true",
		"banfield.federacion.correo-institucional=club@example.invalid", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class PresentacionFederativaDbTest extends BaseDbTest {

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
		PerfilesDePrueba.paraElAnio(anio);
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-8-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-8.invalid", true);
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

	private ResultActions paquete(String tramite) throws Exception {
		return mvc.perform(get("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada
				+ "/presentacion-federativa/" + tramite).cookie(sesion()));
	}

	private <T> T leer(ResultActions r, String ruta) throws Exception {
		return com.jayway.jsonpath.JsonPath.read(r.andReturn().getResponse().getContentAsString(), ruta);
	}

	private java.util.List<String> valores(ResultActions r, String clave) throws Exception {
		return leer(r, "$.secciones[*].campos[?(@.codigo=='" + clave + "')].valor");
	}

	private void todoAprobadoYPagado(String nacimiento) {
		datosPersonales(nacimiento);
		for (String tipo : new String[] { "DNI_DEPORTISTA_FRENTE", "DNI_DEPORTISTA_DORSO", "APTO_FISICO" }) {
			documento(tipo, "APROBADO", null, null);
		}
		documento("SOLICITUD_LICENCIA", "APROBADO", null, null);
		documento("CERTIFICADO_WADA", "APROBADO", anio + "-01-01", (anio + 1) + "-12-31");
		UUID comprobante = datos.comprobante(escuela, deportista, admin);
		jdbc.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				SELECT :e, id, CAST(:fecha AS date), :c, :a FROM gestion_patin.licencia
				WHERE deportista_id = :d AND situacion = 'VIGENTE'
				""").param("e", escuela).param("d", deportista).param("fecha", anio + "-01-01").param("c", comprobante)
				.param("a", admin).update();
	}

	private UUID progenitorVerificado(UUID familia, String nombre, String tipo) {
		UUID tutor = datos.tutor(escuela, familia, nombre, "Sintética");
		jdbc.sql("UPDATE gestion_patin.tutor SET verificacion = 'VERIFICADO', dni = '30000000' WHERE id = :t")
				.param("t", tutor).update();
		responsable(familia, tutor, tipo);
		for (String doc : new String[] { "DNI_TUTOR_FRENTE", "DNI_TUTOR_DORSO" }) {
			jdbc.sql("""
					INSERT INTO gestion_patin.documento (escuela_id, tutor_id, tipo, nombre_original, storage_key, mime_type,
					    tamanio_bytes, estado, cargado_por, revisado_por, revisado_en)
					VALUES (:e, :tutor, :tipo, 'archivo.pdf', :key, 'application/pdf', 100, 'APROBADO', :a, :a, now())
					""").param("e", escuela).param("tutor", tutor).param("tipo", doc).param("key", UUID.randomUUID().toString())
					.param("a", admin).update();
		}
		return tutor;
	}

	private UUID familiaVinculada() {
		UUID familia = datos.familia(escuela, "Familia sintética", true);
		datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		return familia;
	}

	@Test
	void unAdultoCompletoQuedaListoConLosDatosDelFormularioYLaHuellaCambiaConLosDatos() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		var antes = paquete("EMPADRONAMIENTO").andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.listo").value(false))
				.andExpect(jsonPath("$.formulario").value("AG_Padron_2026"))
				.andExpect(jsonPath("$.requisitosIncumplidos").isEmpty()).andExpect(jsonPath("$.camposFaltantes").isEmpty())
				.andExpect(jsonPath("$.casos").isEmpty()).andExpect(jsonPath("$.responsables").isEmpty())
				.andExpect(jsonPath("$.secciones[*].titulo").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.hasItem("Datos Padres"))));
		assertThat(valores(antes, "deportista.email")).containsExactly("club@example.invalid");
		assertThat(valores(antes, "deportista.telefono")).containsExactly("1100000000");
		assertThat(valores(antes, "licencia.tipo")).containsExactly("Federativa");
		assertThat(valores(antes, "apto.tiene")).containsExactly("Sí");
		assertThat(valores(antes, "apto.medicoMatricula")).containsExactly("MP-123");
		assertThat(valores(antes, "wada.fechaEmision")).containsExactly(anio + "-01-01");
		assertThat(valores(antes, "deportista.esMenor")).containsExactly("No");

		// Listo solo con el trámite marcado; la huella es estable y cambia si cambia un dato.
		escribir("", null).andExpect(status().isCreated());
		transicion("MARCAR_LISTO", 0).andExpect(status().isOk());
		var listo = paquete("EMPADRONAMIENTO").andExpect(jsonPath("$.listo").value(true));
		String huella = leer(listo, "$.huella");
		assertThat(huella).isEqualTo(leer(antes, "$.huella"));
		jdbc.sql("UPDATE gestion_patin.deportista SET domicilio = 'Calle Cambiada 1' WHERE id = :d").param("d", deportista)
				.update();
		assertThat((String) leer(paquete("EMPADRONAMIENTO"), "$.huella")).isNotEqualTo(huella);

		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE escuela_id = :e AND accion = 'PRESENTACION_FEDERATIVA_CONSULTADA' AND usuario_id = :a
				""").param("e", escuela).param("a", admin).query(Long.class).single()).isEqualTo(3);
	}

	@Test
	void unMenorConUnSoloProgenitorNoLoRepiteYQuedaComoCasoAResolver() throws Exception {
		todoAprobadoYPagado((anio - 10) + "-03-01");
		UUID familia = familiaVinculada();
		UUID madre = progenitorVerificado(familia, "Madre", "MADRE");

		var paquete = paquete("EMPADRONAMIENTO").andExpect(status().isOk())
				.andExpect(jsonPath("$.casos").value(org.hamcrest.Matchers.contains("PROGENITOR_UNICO")))
				.andExpect(jsonPath("$.camposFaltantes").value(org.hamcrest.Matchers.containsInAnyOrder(
						"tutor.padre.nombreCompleto", "tutor.padre.dni", "documento.DNI_TUTOR_PADRE_FRENTE",
						"documento.DNI_TUTOR_PADRE_DORSO")))
				.andExpect(jsonPath("$.responsables[0].tutorId").value(madre.toString()));
		assertThat(valores(paquete, "tutor.madre.nombreCompleto")).containsExactly("Sintética, Madre");
		assertThat(valores(paquete, "tutor.padre.nombreCompleto")).containsExactly((String) null);
		assertThat((java.util.List<String>) leer(paquete,
				"$.secciones[*].campos[?(@.codigo=='documento.DNI_TUTOR_MADRE_FRENTE')].archivo.tutorId"))
				.containsExactly(madre.toString());

		// Con el trámite listo, el caso no impide el envío (lo resuelve ADMIN al iniciarlo).
		escribir("", null).andExpect(status().isCreated());
		transicion("MARCAR_LISTO", 0).andExpect(status().isOk());
		paquete("EMPADRONAMIENTO").andExpect(jsonPath("$.listo").value(true));

		progenitorVerificado(familia, "Padre", "PADRE");
		paquete("EMPADRONAMIENTO").andExpect(jsonPath("$.casos").isEmpty()).andExpect(jsonPath("$.camposFaltantes").isEmpty());
	}

	@Test
	void elCasoDeUnProgenitorFaltanteNoEximeLosDatosDelQueSiEsta() throws Exception {
		todoAprobadoYPagado((anio - 10) + "-03-01");
		UUID madre = progenitorVerificado(familiaVinculada(), "Madre", "MADRE");
		jdbc.sql("UPDATE gestion_patin.documento SET vigente = false WHERE tutor_id = :t AND tipo = 'DNI_TUTOR_FRENTE'")
				.param("t", madre).update();
		String huella = listoParaPresentar();

		paquete("EMPADRONAMIENTO").andExpect(jsonPath("$.casos").value(org.hamcrest.Matchers.contains("PROGENITOR_UNICO")))
				.andExpect(jsonPath("$.listo").value(false));
		iniciar(huella, "La federación aceptó el caso").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("PREPARACION_INCOMPLETA"));
	}

	@Test
	void unTutorLegalNoSeConvierteEnMadreNiPadre() throws Exception {
		todoAprobadoYPagado((anio - 10) + "-03-01");
		UUID tutor = progenitorVerificado(familiaVinculada(), "Tutor", "TUTOR_LEGAL");

		var paquete = paquete("EMPADRONAMIENTO")
				.andExpect(jsonPath("$.casos").value(org.hamcrest.Matchers.contains("SOLO_TUTOR_LEGAL")))
				.andExpect(jsonPath("$.responsables[0].tutorId").value(tutor.toString()))
				.andExpect(jsonPath("$.responsables[0].tipo").value("TUTOR_LEGAL"));
		assertThat(valores(paquete, "tutor.madre.nombreCompleto")).containsExactly((String) null);
		assertThat(valores(paquete, "tutor.padre.nombreCompleto")).containsExactly((String) null);
		assertThat((java.util.List<Object>) leer(paquete, "$.secciones[*].campos[?(@.codigo =~ /documento.DNI_TUTOR.*/)].archivo"))
				.hasSize(4).containsOnlyNulls();
	}

	@Test
	void elAptoExigeElEmpadronamientoConfirmadoYSoloPideSusCampos() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		paquete("APTO").andExpect(status().isOk()).andExpect(jsonPath("$.formulario").value("AG_AptosFisicos2026"))
				.andExpect(jsonPath("$.requisitosIncumplidos").value(
						org.hamcrest.Matchers.contains("EMPADRONAMIENTO_NO_CONFIRMADO")))
				.andExpect(jsonPath("$.camposFaltantes").isEmpty())
				.andExpect(jsonPath("$.secciones[*].campos[*].codigo").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.hasItem("deportista.domicilio"))));
	}

	@Test
	void soloAdminDeLaEscuelaLoPreparaYUnAnioSinFormularioSeRechaza() throws Exception {
		UUID familia = datos.familia(escuela, "Familia sintética", true);
		UUID cuenta = datos.usuarioFamilia(escuela, familia, "familia@u22-8.invalid");
		String base = "/api/admin/deportistas/" + deportista + "/temporadas/";
		mvc.perform(get(base + temporada + "/presentacion-federativa/EMPADRONAMIENTO")
				.cookie(new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0))))
				.andExpect(status().isForbidden());
		UUID otra = datos.escuela("u22-8-otra-" + UUID.randomUUID());
		UUID otroAdmin = datos.admin(otra, "admin-otra@u22-8.invalid", true);
		mvc.perform(get(base + temporada + "/presentacion-federativa/EMPADRONAMIENTO")
				.cookie(new Cookie("BP_SESION", tokens.emitir(otroAdmin, Rol.ADMIN, otra, null, 0))))
				.andExpect(status().isNotFound());
		UUID sinFormulario = datos.temporada(escuela, anio + 7, false);
		mvc.perform(get(base + sinFormulario + "/presentacion-federativa/EMPADRONAMIENTO").cookie(sesion()))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("FORMULARIO_SIN_PERFIL"));
	}

	private ResultActions enviar(String tramite, String ruta, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada
				+ "/presentacion-federativa/" + tramite + ruta).cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions iniciar(String huella, String observacion) throws Exception {
		return enviar("EMPADRONAMIENTO", "/envios", "{\"huella\":\"" + huella + "\""
				+ (observacion == null ? "" : ",\"observacion\":\"" + observacion + "\"") + "}");
	}

	private ResultActions resolver(String id, String resultado, int version, String observacion) throws Exception {
		return enviar("EMPADRONAMIENTO", "/envios/" + id + "/resolucion", "{\"resultado\":\"" + resultado
				+ "\",\"versionEsperada\":\"" + version + "\""
				+ (observacion == null ? "" : ",\"observacion\":\"" + observacion + "\"") + "}");
	}

	private String estadoDelTramite() {
		return jdbc.sql("SELECT estado FROM gestion_patin.empadronamiento WHERE deportista_id = :d").param("d", deportista)
				.query(String.class).single();
	}

	private String listoParaPresentar() throws Exception {
		escribir("", null).andExpect(status().isCreated());
		transicion("MARCAR_LISTO", 0).andExpect(status().isOk());
		return leer(paquete("EMPADRONAMIENTO"), "$.huella");
	}

	private ResultActions entrega(String envio, String sufijo) throws Exception {
		return mvc.perform(get("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada
				+ "/presentacion-federativa/EMPADRONAMIENTO/envios/" + envio + sufijo).cookie(sesion()));
	}

	private long entregas() {
		return jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE escuela_id = :e AND accion = 'PRESENTACION_FEDERATIVA_ENTREGADA' AND usuario_id = :a
				""").param("e", escuela).param("a", admin).query(Long.class).single();
	}

	@Test
	void laExtensionSoloRecibeDatosDeUnEnvioHabilitadoYCadaEntregaQuedaAuditada() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		String huella = listoParaPresentar();
		entrega(UUID.randomUUID().toString(), "/entrega").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ENVIO_NO_HABILITADO"));
		String id = leer(iniciar(huella, null), "$.envio.id");

		var datosEntregados = entrega(id, "/entrega").andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.envioId").value(id))
				.andExpect(jsonPath("$.huella").value(huella)).andExpect(jsonPath("$.deportista").value("Sintética, Persona"))
				.andExpect(jsonPath("$.formulario.titulo").value("AG_Padron_2026"))
				.andExpect(jsonPath("$.formulario.enlace").value(org.hamcrest.Matchers.startsWith(
						"https://docs.google.com/forms/d/e/")))
				.andExpect(jsonPath("$.paginas[0].titulo").value("Datos del federado"));
		assertThat((java.util.List<String>) leer(datosEntregados, "$.paginas[*].preguntas[?(@.titulo=='DNI')].tipo"))
				.containsExactly("texto");
		assertThat((java.util.List<String>) leer(datosEntregados,
				"$.paginas[*].preguntas[?(@.titulo=='FOTO FRENTE DEL DNI')].documentoId")).hasSize(1).doesNotContainNull();
		assertThat(entregas()).isEqualTo(1);

		// Un documento ajeno al envío no se entrega.
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(get("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada
				+ "/presentacion-federativa/EMPADRONAMIENTO/envios/" + id + "/documentos/" + UUID.randomUUID())
				.cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue())).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DOCUMENTO_NO_ENCONTRADO"));
		entrega(id, "/documentos/" + UUID.randomUUID()).andExpect(status().isForbidden());

		// Si cambian los datos revisados, no se entrega nada más.
		jdbc.sql("UPDATE gestion_patin.deportista SET domicilio = 'Calle Cambiada 1' WHERE id = :d").param("d", deportista)
				.update();
		entrega(id, "/entrega").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("PREPARACION_DESACTUALIZADA"));
		jdbc.sql("UPDATE gestion_patin.deportista SET domicilio = 'Calle Sintética 123' WHERE id = :d").param("d", deportista)
				.update();

		// Un resultado incierto deja de habilitar la entrega: no se completa dos veces el mismo trámite.
		resolver(id, "INCIERTO", 0, null).andExpect(status().isOk());
		entrega(id, "/entrega").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ENVIO_NO_HABILITADO"));
		assertThat(entregas()).isEqualTo(1);
	}

	@Test
	void unResultadoInciertoBloqueaReintentosYTransicionesHastaQueAdminLoResuelve() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		String huella = listoParaPresentar();

		iniciar("0".repeat(64), null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("PREPARACION_DESACTUALIZADA"));
		var iniciado = iniciar(huella, null).andExpect(status().isOk()).andExpect(jsonPath("$.envio.estado").value("EN_ENVIO"));
		String id = leer(iniciado, "$.envio.id");
		assertThat(estadoDelTramite()).isEqualTo("LISTO_PARA_PRESENTAR");
		iniciar(huella, null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ENVIO_FEDERATIVO_PENDIENTE"));
		transicion("REGISTRAR_PRESENTACION", 1).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ENVIO_FEDERATIVO_PENDIENTE"));

		resolver(id, "INCIERTO", 0, null).andExpect(status().isOk()).andExpect(jsonPath("$.envio.estado").value("INCIERTO"));
		iniciar(huella, null).andExpect(status().isConflict());
		transicion("VOLVER_A_PENDIENTE", 1).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("ENVIO_FEDERATIVO_PENDIENTE"));
		// Resolver un incierto exige decir cómo se verificó, y la versión vigente.
		resolver(id, "CONFIRMADO", 1, null).andExpect(status().isBadRequest());
		resolver(id, "CONFIRMADO", 0, "Verificado").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
		assertThat(estadoDelTramite()).isEqualTo("LISTO_PARA_PRESENTAR");

		resolver(id, "CONFIRMADO", 1, "La federación confirmó la recepción").andExpect(status().isOk())
				.andExpect(jsonPath("$.envio.estado").value("CONFIRMADO")).andExpect(jsonPath("$.estadoTramite").value("PRESENTADO"));
		assertThat(estadoDelTramite()).isEqualTo("PRESENTADO");
		resolver(id, "ANULADO", 2, "Tarde").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("TRANSICION_NO_PERMITIDA"));
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE escuela_id = :e AND accion IN ('ENVIO_FEDERATIVO_INICIADO', 'ENVIO_FEDERATIVO_RESUELTO')
				""").param("e", escuela).query(Long.class).single()).isEqualTo(3);
		// Cada respuesta que entrega los datos deja su lectura: la consulta, el inicio y las dos resoluciones.
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria
				WHERE escuela_id = :e AND accion = 'PRESENTACION_FEDERATIVA_CONSULTADA'
				""").param("e", escuela).query(Long.class).single()).isEqualTo(4);
	}

	@Test
	void anularPermiteReintentarYConfirmarSinRequisitosDejaElEnvioAbierto() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		String huella = listoParaPresentar();
		String primero = leer(iniciar(huella, null), "$.envio.id");
		resolver(primero, "ANULADO", 0, null).andExpect(status().isBadRequest());
		resolver(primero, "ANULADO", 0, "No llegué a enviarlo").andExpect(status().isOk());
		assertThat(estadoDelTramite()).isEqualTo("LISTO_PARA_PRESENTAR");

		String segundo = leer(iniciar(huella, null).andExpect(status().isOk()), "$.envio.id");
		jdbc.sql("UPDATE gestion_patin.deportista SET activo = false WHERE id = :d").param("d", deportista).update();
		resolver(segundo, "CONFIRMADO", 0, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("REQUISITOS_INCOMPLETOS"));
		assertThat(jdbc.sql("SELECT estado FROM gestion_patin.envio_federativo WHERE id = CAST(:id AS uuid)")
				.param("id", segundo).query(String.class).single()).isEqualTo("EN_ENVIO");
		assertThat(estadoDelTramite()).isEqualTo("LISTO_PARA_PRESENTAR");
	}

	@Test
	void unCasoSinResolverExigeObservacionYLaBaseImpideDosEnviosAbiertos() throws Exception {
		todoAprobadoYPagado((anio - 10) + "-03-01");
		progenitorVerificado(familiaVinculada(), "Madre", "MADRE");
		String huella = listoParaPresentar();
		iniciar(huella, null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RESOLUCION_REQUERIDA"));
		iniciar(huella, "La federación aceptó el caso por correo").andExpect(status().isOk());

		assertThatThrownBy(() -> jdbc.sql("""
				INSERT INTO gestion_patin.envio_federativo
				    (escuela_id, deportista_id, temporada_id, tramite, huella, iniciado_por, actualizado_por)
				VALUES (:e, :d, :t, 'EMPADRONAMIENTO', repeat('a', 64), :a, :a)
				""").param("e", escuela).param("d", deportista).param("t", temporada).param("a", admin).update())
				.hasMessageContaining("uq_envio_abierto");
		assertThatThrownBy(() -> jdbc.sql("DELETE FROM gestion_patin.envio_federativo WHERE deportista_id = :d")
				.param("d", deportista).update()).hasMessageContaining("U22_ENVIO_INMUTABLE");
	}

	@Test
	void elAptoSeEnviaSoloSiEsElPreparadoYAlConfirmarseQuedaPresentado() throws Exception {
		todoAprobadoYPagado("2000-05-01");
		String huellaEmpadronamiento = listoParaPresentar();
		String envio = leer(iniciar(huellaEmpadronamiento, null), "$.envio.id");
		resolver(envio, "CONFIRMADO", 0, null).andExpect(status().isOk());
		transicion("REGISTRAR_CONFIRMACION", 2).andExpect(status().isOk());

		apto("", null).andExpect(status().isCreated());
		apto("/transicion", "{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}").andExpect(status().isOk());

		// El documento cambia después de preparado: aunque se relean los datos, no se puede enviar.
		jdbc.sql("UPDATE gestion_patin.documento SET version = version + 1 WHERE deportista_id = :d AND tipo = 'APTO_FISICO'")
				.param("d", deportista).update();
		enviar("APTO", "/envios", "{\"huella\":\"" + leer(paquete("APTO"), "$.huella") + "\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("APTO_DISTINTO_DEL_PREPARADO"));

		apto("/transicion", "{\"accion\":\"VOLVER_A_PENDIENTE\",\"versionEsperada\":\"1\"}").andExpect(status().isOk());
		apto("/transicion", "{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"2\"}").andExpect(status().isOk());
		var iniciado = enviar("APTO", "/envios", "{\"huella\":\"" + leer(paquete("APTO"), "$.huella") + "\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.envio.estado").value("EN_ENVIO"));
		String id = leer(iniciado, "$.envio.id");
		apto("/transicion", "{\"accion\":\"REGISTRAR_PRESENTACION\",\"versionEsperada\":\"3\"}")
				.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ENVIO_FEDERATIVO_PENDIENTE"));
		enviar("APTO", "/envios/" + id + "/resolucion", "{\"resultado\":\"CONFIRMADO\",\"versionEsperada\":\"0\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.estadoTramite").value("PRESENTADO"));
	}

	@Test
	void dosMadresYUnPadreSeInformanSoloComoAmbiguo() throws Exception {
		todoAprobadoYPagado((anio - 10) + "-03-01");
		UUID familia = familiaVinculada();
		progenitorVerificado(familia, "Madre", "MADRE");
		progenitorVerificado(familia, "Otra", "MADRE");
		progenitorVerificado(familia, "Padre", "PADRE");

		paquete("EMPADRONAMIENTO").andExpect(jsonPath("$.casos")
				.value(org.hamcrest.Matchers.contains("PROGENITOR_AMBIGUO")));
	}

	private ResultActions apto(String sufijo, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		var pedido = post("/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/apto-presentacion" + sufijo)
				.cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue());
		return mvc.perform(json == null ? pedido : pedido.contentType(MediaType.APPLICATION_JSON).content(json));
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
