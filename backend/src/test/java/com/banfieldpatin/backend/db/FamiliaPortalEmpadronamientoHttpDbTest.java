package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * Empadronamiento de FAMILIA (U22-6) por HTTP real: cadena de seguridad completa, servicios REALES y PostgreSQL 17
 * descartable, con la bandera del módulo ENCENDIDA (la apagada está en {@link FamiliaPortalEmpadronamientoSinBanderaHttpDbTest}).
 * Fija el contrato de claves EXACTAS (lista cerrada), que ningún dato interno viaja y que todas las causas de rechazo son el
 * mismo 404.
 */
@Tag("db")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = { "banfield.empadronamiento.habilitado=true",
		"spring.datasource.hikari.maximum-pool-size=3", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class FamiliaPortalEmpadronamientoHttpDbTest extends BaseDbTest {

	private static final String COOKIE = "BP_SESION";
	private static final String NO_ENCONTRADO = "{\"codigo\":\"DEPORTISTA_TEMPORADA_NO_ENCONTRADA\","
			+ "\"mensaje\":\"El deportista no tiene datos cargados en esa temporada.\",\"detalles\":[]}";
	private static final String OBSERVACION_INTERNA = "OBSERVACION-INTERNA-CENTINELA";

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	private final JsonMapper json = JsonMapper.builder().build();
	@Autowired
	SesionVigenteHttpDbTest.Contador contador;

	private DatosDb datos;
	private UUID escuelaA;
	private UUID escuelaB;
	private UUID adminId;
	private UUID fa1;
	private UUID fa2;
	private UUID usuarioFa1;
	private UUID usuarioFa2;
	private UUID t26;
	private UUID t27;
	private UUID dPropio;
	private UUID dDeFa2;
	private UUID dDeB;
	private UUID vinculoPropio;
	private UUID comprobante;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		contador.baseCaida.set(false);
		escuelaA = datos.escuela("emp-fam-a-" + UUID.randomUUID());
		escuelaB = datos.escuela("emp-fam-b-" + UUID.randomUUID());
		adminId = datos.admin(escuelaA, "admin@emp-fam.example", true);
		UUID adminB = datos.admin(escuelaB, "admin@emp-fam-b.example", true);
		fa1 = datos.familia(escuelaA, "Familia Uno", true);
		fa2 = datos.familia(escuelaA, "Familia Dos", true);
		UUID fb1 = datos.familia(escuelaB, "Familia B", true);
		usuarioFa1 = datos.usuarioFamilia(escuelaA, fa1, "uno@emp-fam.example");
		usuarioFa2 = datos.usuarioFamilia(escuelaA, fa2, "dos@emp-fam.example");
		t26 = datos.temporada(escuelaA, 2026, true);
		t27 = datos.temporada(escuelaA, 2027, false);
		UUID tb26 = datos.temporada(escuelaB, 2026, true);
		dPropio = datos.deportista(escuelaA, "37000001", "Lola", "Propia", true);
		dDeFa2 = datos.deportista(escuelaA, "37000003", "Nico", "Ajeno", true);
		dDeB = datos.deportista(escuelaB, "37000004", "Beto", "DeB", true);
		vinculoPropio = datos.vinculo(escuelaA, fa1, dPropio, "ACTIVO", true, adminId);
		datos.vinculo(escuelaA, fa2, dDeFa2, "ACTIVO", true, adminId);
		datos.vinculo(escuelaB, fb1, dDeB, "ACTIVO", true, adminB);
		datos.datosDeportivos(escuelaA, dPropio, t26, "cat26", "007", "ACTIVO");
		datos.datosDeportivos(escuelaA, dPropio, t27, "cat27", null, "ACTIVO");
		datos.datosDeportivos(escuelaA, dDeFa2, t26, "cat26-fa2", null, "ACTIVO");
		datos.datosDeportivos(escuelaB, dDeB, tb26, "catB26", null, "ACTIVO");
		comprobante = datos.comprobante(escuelaA, dPropio, adminId);
	}

	/** Licencias, pagos y trámites son append-only: no se borra la escuela. Cada prueba usa escuelas de nombre único. */
	@AfterEach
	void restaurar() {
		contador.baseCaida.set(false);
	}

	private Cookie sesion(UUID usuario, UUID escuela, UUID familiaId) {
		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", usuario)
				.query(Long.class).single();
		return new Cookie(COOKIE, tokens.emitir(usuario, Rol.FAMILIA, escuela, familiaId, version));
	}

	private Cookie sesionFa1() {
		return sesion(usuarioFa1, escuelaA, fa1);
	}

	private static String ruta(UUID deportista, UUID temporada) {
		return "/api/familia/deportistas/" + deportista + "/temporadas/" + temporada + "/empadronamiento";
	}

	private MockHttpServletResponse pedir(String ruta, Cookie sesion) throws Exception {
		return mvc.perform(get(ruta).cookie(sesion)).andReturn().getResponse();
	}

	private JsonNode leer(MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).isEqualTo(200);
		return json.readTree(r.getContentAsString(StandardCharsets.UTF_8));
	}

	private static List<String> claves(JsonNode nodo) {
		List<String> claves = new ArrayList<>();
		claves.addAll(nodo.propertyNames());
		return claves;
	}

	/** El trámite solo se abre con licencia competitiva vigente (regla de la base): crea la licencia y devuelve su id. */
	private UUID abrirTramite() {
		UUID licencia = datos.licenciaVigente(escuelaA, dPropio, t26, "FEDERATIVA", adminId);
		jdbc.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, observaciones, actualizado_por)
				VALUES (:e, :d, :t, :o, :a)
				""").param("e", escuelaA).param("d", dPropio).param("t", t26).param("o", OBSERVACION_INTERNA)
				.param("a", adminId).update();
		return licencia;
	}

	private void pagar(UUID licencia, String fecha) {
		jdbc.sql("""
				INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)
				VALUES (:e, :l, CAST(:f AS date), :c, :a)
				""").param("e", escuelaA).param("l", licencia).param("f", fecha).param("c", comprobante).param("a", adminId)
				.update();
	}

	@Test
	void losIniciosInformanElEstadoDelTramiteSoloDeLoPropio() throws Exception {
		abrirTramite();

		JsonNode estados = leer(pedir("/api/familia/pendientes", sesionFa1())).get("estados");
		assertThat(estados).hasSize(1);
		// No key is named «dni»: the portal's privacy sweeps forbid it, and this field is a status, not a number.
		assertThat(claves(estados.get(0))).containsExactly("deportistaId", "estadoDni", "apto", "empadronamiento");
		assertThat(estados.get(0).get("deportistaId").asText()).isEqualTo(dPropio.toString());
		assertThat(estados.get(0).get("empadronamiento").asText()).isEqualTo("PENDIENTE");

		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", adminId)
				.query(Long.class).single();
		JsonNode porEstado = leer(pedir("/api/admin/inicio",
				new Cookie(COOKIE, tokens.emitir(adminId, Rol.ADMIN, escuelaA, null, version)))).get("empadronamientosPorEstado");
		// The other family's athlete counts for the club, without a case; the other school's one does not.
		assertThat(porEstado.get("pendiente").asInt()).isEqualTo(1);
		assertThat(porEstado.get("sinTramite").asInt()).isEqualTo(1);
		assertThat(porEstado.get("empadronado").asInt()).isZero();
	}

	@Test
	void sinTramiteNiLicenciaLaFamiliaVeSinIniciarYElChecklistCompleto() throws Exception {
		JsonNode r = leer(pedir(ruta(dPropio, t26), sesionFa1()));

		assertThat(claves(r)).containsExactly("habilitado", "anio", "estado", "fechaPresentacion", "fechaConfirmacion",
				"requisitos", "licencias");
		assertThat(r.get("habilitado").asBoolean()).isTrue();
		assertThat(r.get("anio").asInt()).isEqualTo(2026);
		assertThat(r.get("estado").asText()).isEqualTo("SIN_INICIAR");
		assertThat(r.get("fechaPresentacion").isNull()).isTrue();
		assertThat(r.get("licencias")).isEmpty();
		List<String> codigos = new ArrayList<>();
		r.get("requisitos").forEach(x -> codigos.add(x.get("codigo").asText()));
		assertThat(codigos).containsExactly("DEPORTISTA_ACTIVO", "DATOS_PERSONALES", "DNI_DEPORTISTA_FRENTE",
				"DNI_DEPORTISTA_DORSO", "LICENCIA_COMPETITIVA", "PAGO_LICENCIA", "SOLICITUD_LICENCIA", "APTO_FISICO",
				"CERTIFICADO_WADA", "RESPONSABLES", "CORREO_FEDERATIVO");
		r.get("requisitos").forEach(x -> assertThat(claves(x)).containsExactly("codigo", "estado"));
	}

	@Test
	void conTramiteLicenciaYPagoMuestraElImporteHistoricoYElEstadoDelPagoSinNingunDatoInterno() throws Exception {
		UUID licencia = abrirTramite();
		// Una transición válida (PENDIENTE -> SOLICITADA) que deja una observación interna del club.
		jdbc.sql("UPDATE gestion_patin.licencia SET estado = 'SOLICITADA', observaciones = :o, version = version + 1, actualizado_por = :a WHERE id = :l")
				.param("o", OBSERVACION_INTERNA).param("a", adminId).param("l", licencia).update();

		JsonNode sinPago = leer(pedir(ruta(dPropio, t26), sesionFa1()));
		assertThat(sinPago.get("estado").asText()).isEqualTo("PENDIENTE");
		JsonNode l = sinPago.get("licencias").get(0);
		assertThat(claves(l)).containsExactly("tipo", "estado", "situacion", "importe", "pagada", "fechaPago");
		assertThat(l.get("tipo").asText()).isEqualTo("FEDERATIVA");
		assertThat(l.get("estado").asText()).isEqualTo("SOLICITADA");
		assertThat(l.get("situacion").asText()).isEqualTo("VIGENTE");
		assertThat(l.get("importe").asText()).isEqualTo("1000.00");
		assertThat(l.get("pagada").asBoolean()).isFalse();
		assertThat(l.get("fechaPago").isNull()).isTrue();

		pagar(licencia, "2026-03-01");
		MockHttpServletResponse conPago = pedir(ruta(dPropio, t26), sesionFa1());
		JsonNode p = leer(conPago).get("licencias").get(0);
		assertThat(p.get("pagada").asBoolean()).isTrue();
		assertThat(p.get("fechaPago").asText()).isEqualTo("2026-03-01");
		String cuerpo = conPago.getContentAsString(StandardCharsets.UTF_8);
		for (String interno : List.of(OBSERVACION_INTERNA, comprobante.toString(), adminId.toString(), licencia.toString(),
				dPropio.toString(), "37000001", "Lola", "Propia", "comprobante", "historial", "observ")) {
			assertThat(cuerpo).as("no debe filtrar %s", interno).doesNotContain(interno);
		}
	}

	@Test
	void losRequisitosReflejanLosDatosRealesDelDeportista() throws Exception {
		UUID licencia = abrirTramite();

		JsonNode antes = leer(pedir(ruta(dPropio, t26), sesionFa1()));
		assertThat(estado(antes, "DEPORTISTA_ACTIVO")).isEqualTo("CUMPLIDO");
		assertThat(estado(antes, "LICENCIA_COMPETITIVA")).isEqualTo("CUMPLIDO");
		assertThat(estado(antes, "PAGO_LICENCIA")).isEqualTo("FALTA");
		assertThat(estado(antes, "DATOS_PERSONALES")).isEqualTo("FALTA"); // el deportista del fixture no tiene sus datos completos

		pagar(licencia, "2026-03-01");

		assertThat(estado(leer(pedir(ruta(dPropio, t26), sesionFa1())), "PAGO_LICENCIA")).isEqualTo("CUMPLIDO");
	}

	private static String estado(JsonNode respuesta, String codigo) {
		for (JsonNode r : respuesta.get("requisitos")) {
			if (codigo.equals(r.get("codigo").asText())) {
				return r.get("estado").asText();
			}
		}
		throw new AssertionError("falta el requisito " + codigo);
	}

	@Test
	void unaCuentaAdminNoPuedeUsarLaRutaDeLaFamilia() throws Exception {
		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", adminId)
				.query(Long.class).single();

		mvc.perform(get(ruta(dPropio, t26)).cookie(new Cookie(COOKIE, tokens.emitir(adminId, Rol.ADMIN, escuelaA, null, version))))
				.andExpect(status().isForbidden());
	}

	@Test
	void todasLasCausasDeRechazoSonElMismoCuerpo404() throws Exception {
		abrirTramite();
		List<MockHttpServletResponse> rechazos = new ArrayList<>();
		rechazos.add(pedir(ruta(dDeFa2, t26), sesionFa1())); // de otra familia
		rechazos.add(pedir(ruta(dDeB, t26), sesionFa1())); // de otra escuela
		rechazos.add(pedir(ruta(UUID.randomUUID(), t26), sesionFa1())); // inexistente
		rechazos.add(pedir(ruta(dPropio, UUID.randomUUID()), sesionFa1())); // temporada inexistente
		rechazos.add(pedir(ruta(dPropio, t27), sesionFa1())); // temporada futura: no visible
		rechazos.add(pedir(ruta(dPropio, t26), sesion(usuarioFa2, escuelaA, fa2))); // familia que no es la propia
		datos.estadoVinculo(vinculoPropio, "REVOCADO", adminId);
		rechazos.add(pedir(ruta(dPropio, t26), sesionFa1())); // vínculo ya no activo

		for (MockHttpServletResponse r : rechazos) {
			assertThat(r.getStatus()).isEqualTo(404);
			assertThat(r.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(NO_ENCONTRADO);
		}
	}

	@Test
	void sinSesionNoHayDatosYUnIdQueNoEsUuidEsUnaSolicitudInvalida() throws Exception {
		mvc.perform(get(ruta(dPropio, t26))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/familia/deportistas/no-es-uuid/temporadas/" + t26 + "/empadronamiento").cookie(sesionFa1()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void unaSolicitudNoEscribeNiAuditaNada() throws Exception {
		abrirTramite();
		long antes = jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id = :e").param("e", escuelaA)
				.query(Long.class).single();
		long historialAntes = jdbc.sql("SELECT count(*) FROM gestion_patin.empadronamiento_historial WHERE escuela_id = :e")
				.param("e", escuelaA).query(Long.class).single();

		pedir(ruta(dPropio, t26), sesionFa1());

		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id = :e").param("e", escuelaA)
				.query(Long.class).single()).isEqualTo(antes);
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.empadronamiento_historial WHERE escuela_id = :e")
				.param("e", escuelaA).query(Long.class).single()).isEqualTo(historialAntes);
	}
}
