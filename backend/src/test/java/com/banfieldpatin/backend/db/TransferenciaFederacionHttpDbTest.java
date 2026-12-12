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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
 * U22-7b por HTTP real: una marca de transferencia vigente por licencia pagada (también la reemplazada), anulación con motivo y
 * CAS que conserva el historial, totales por temporada sin duplicar licencias, registros simultáneos y alcance solo ADMIN.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=4",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class TransferenciaFederacionHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID ana;
	private UUID bruno;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-7b-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-7b.invalid", true);
		ana = datos.deportista(escuela, "20597001", "Ana", "Alfa");
		bruno = datos.deportista(escuela, "20597002", "Bruno", "Beta");
		temporada = datos.temporada(escuela, 2027, true);
		datos.datosDeportivos(escuela, ana, temporada, "Mayores", "701", "ACTIVO");
		datos.datosDeportivos(escuela, bruno, temporada, "Mayores", "702", "ACTIVO");
		datos.arancel(escuela, temporada, "FEDERATIVA", "15000.00", admin);
		datos.arancel(escuela, temporada, "NACIONAL", "42000.50", admin);
	}

	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private String licencias(UUID dep) {
		return "/api/admin/deportistas/" + dep + "/temporadas/" + temporada + "/licencias";
	}

	private String transferencia(UUID dep, UUID licencia) {
		return licencias(dep) + "/" + licencia + "/transferencia-federacion";
	}

	private String resumen() {
		return "/api/admin/temporadas/" + temporada + "/transferencias-federacion";
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private ResultActions enviar(String destino, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(destino).cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions registrar(UUID dep, UUID licencia, String fecha, String nota) throws Exception {
		return enviar(transferencia(dep, licencia), "{\"fechaTransferencia\":\"" + fecha + "\""
				+ (nota == null ? "" : ",\"nota\":\"" + nota + "\"") + "}");
	}

	private ResultActions anular(UUID dep, UUID licencia, UUID id, String version, String motivo) throws Exception {
		return enviar(transferencia(dep, licencia) + "/" + id + "/anulacion", "{\"versionEsperada\":\"" + version + "\""
				+ (motivo == null ? "" : ",\"motivo\":\"" + motivo + "\"") + "}");
	}

	private static ResultActions conflicto(ResultActions r, String codigo) throws Exception {
		return r.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	private static UUID id(ResultActions r, String ruta) throws Exception {
		return UUID.fromString(com.jayway.jsonpath.JsonPath.read(r.andReturn().getResponse().getContentAsString(), ruta));
	}

	private UUID pagar(UUID dep, UUID licencia) throws Exception {
		enviar(licencias(dep) + "/" + licencia + "/pago", "{\"fechaPago\":\"2026-03-01\",\"comprobanteId\":\""
				+ datos.comprobante(escuela, dep, admin) + "\"}").andExpect(status().isCreated());
		return licencia;
	}

	/**
	 * Ana: Federativa pagada y luego reemplazada por una Nacional aprobada y pagada (las dos cobradas). Bruno: Federativa vigente
	 * sin pagar y un cambio a Nacional cancelado (no se cobra ni figura). Devuelve [federativa de Ana, nacional de Ana, de Bruno].
	 */
	private UUID[] escenario() throws Exception {
		UUID federativaAna = pagar(ana, id(enviar(licencias(ana), "{\"tipo\":\"FEDERATIVA\"}"), "$.id"));
		UUID nacionalAna = id(enviar(licencias(ana) + "/cambio", "{\"tipo\":\"NACIONAL\"}"), "$.id");
		enviar(licencias(ana) + "/" + nacionalAna + "/transicion", "{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}")
				.andExpect(status().isOk());
		enviar(licencias(ana) + "/" + nacionalAna + "/transicion", "{\"accion\":\"APROBAR\",\"versionEsperada\":\"1\"}")
				.andExpect(status().isOk());
		pagar(ana, nacionalAna);
		enviar(licencias(ana) + "/" + nacionalAna + "/efectivizar", "{\"versionEsperada\":\"2\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.licencias[0].situacion").value("REEMPLAZADA"));
		UUID federativaBruno = id(enviar(licencias(bruno), "{\"tipo\":\"FEDERATIVA\"}"), "$.id");
		UUID nacionalBruno = id(enviar(licencias(bruno) + "/cambio", "{\"tipo\":\"NACIONAL\"}"), "$.id");
		enviar(licencias(bruno) + "/" + nacionalBruno + "/cancelar",
				"{\"versionEsperada\":\"0\",\"motivo\":\"Desistió\",\"confirmacion\":true}").andExpect(status().isOk());
		return new UUID[] {federativaAna, nacionalAna, federativaBruno};
	}

	@Test
	void unCambioPendienteSinPagoFiguraEnElDetalleSinDuplicarLoAdeudado() throws Exception {
		// Bruno: Federativa vigente sin pagar y un cambio a Nacional pendiente sin pagar. Si el cambio se hace efectivo la
		// Federativa deja de cobrarse, así que el total adeudado cuenta solo la que rige (15000), no las dos (57000.50).
		UUID federativa = id(enviar(licencias(bruno), "{\"tipo\":\"FEDERATIVA\"}"), "$.id");
		UUID nacional = id(enviar(licencias(bruno) + "/cambio", "{\"tipo\":\"NACIONAL\"}"), "$.id");
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(status().isOk())
				.andExpect(jsonPath("$.pendienteCobro").value("15000.00")).andExpect(jsonPath("$.recaudado").value("0.00"))
				// El importe del cambio se informa aparte: ni se suma a lo adeudado por la Federativa ni se oculta.
				.andExpect(jsonPath("$.pendienteCambio").value("42000.50"))
				.andExpect(jsonPath("$.licencias.length()").value(2))
				.andExpect(jsonPath("$.licencias[?(@.situacion=='PENDIENTE_REEMPLAZO')].estado")
						.value(org.hamcrest.Matchers.contains("COBRO_PENDIENTE")))
				.andExpect(jsonPath("$.licencias[?(@.situacion=='VIGENTE')].importe").value(org.hamcrest.Matchers.contains("15000.00")));
		// Al pagarse la Nacional pasa a recaudado y el detalle sigue mostrando las dos licencias.
		enviar(licencias(bruno) + "/" + nacional + "/transicion", "{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}").andExpect(status().isOk());
		enviar(licencias(bruno) + "/" + nacional + "/transicion", "{\"accion\":\"APROBAR\",\"versionEsperada\":\"1\"}").andExpect(status().isOk());
		pagar(bruno, nacional);
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(jsonPath("$.pendienteCobro").value("15000.00"))
				.andExpect(jsonPath("$.pendienteCambio").value("0.00")) // pagado el cambio, ya no queda nada pendiente de él
				.andExpect(jsonPath("$.recaudado").value("42000.50")).andExpect(jsonPath("$.licencias.length()").value(2));
		assertThat(federativa).isNotEqualTo(nacional);
	}

	@Test
	void seRegistraSeAnulaYSeVuelveARegistrarConTotalesSinDuplicarYConLaLicenciaReemplazadaIncluida() throws Exception {
		UUID[] l = escenario();
		UUID federativaAna = l[0], nacionalAna = l[1], federativaBruno = l[2];
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(status().isOk())
				.andExpect(jsonPath("$.recaudado").value("57000.50")).andExpect(jsonPath("$.pendienteCobro").value("15000.00"))
				.andExpect(jsonPath("$.transferido").value("0.00")).andExpect(jsonPath("$.pendienteTransferir").value("57000.50"))
				.andExpect(jsonPath("$.licencias.length()").value(3))
				.andExpect(jsonPath("$.licencias[?(@.situacion=='REEMPLAZADA')].estado").value(
						org.hamcrest.Matchers.contains("TRANSFERENCIA_PENDIENTE")))
				.andExpect(jsonPath("$.licencias[?(@.apellido=='Beta')].estado").value(org.hamcrest.Matchers.contains("COBRO_PENDIENTE")));

		// Sin pago no hay nada que transferir; la fecha no es futura ni anterior al pago.
		conflicto(registrar(bruno, federativaBruno, "2026-03-05", null), "TRANSFERENCIA_SIN_PAGO");
		registrar(ana, federativaAna, "2026-02-28", null).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("VALIDACION"));
		String futura = jdbc.sql("SELECT (current_date + 1)::text").query(String.class).single();
		registrar(ana, federativaAna, futura, null).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("VALIDACION"));
		enviar(transferencia(ana, federativaAna), "{\"fechaTransferencia\":\"2026-03-05\",\"nota\":\"" + "x".repeat(501) + "\"}")
				.andExpect(status().isBadRequest());

		// La licencia reemplazada, cobrada, se transfiere con su importe histórico.
		ResultActions alta = registrar(ana, federativaAna, "2026-03-05", "Drive: 2026/marzo").andExpect(status().isCreated())
				.andExpect(jsonPath("$.vigente.importe").value("15000.00")).andExpect(jsonPath("$.vigente.version").value("0"))
				.andExpect(jsonPath("$.vigente.nota").value("Drive: 2026/marzo"))
				.andExpect(jsonPath("$.vigente.registradoPor").value(admin.toString()))
				.andExpect(jsonPath("$.situacion").value("REEMPLAZADA")).andExpect(jsonPath("$.historial.length()").value(1));
		UUID primera = id(alta, "$.vigente.id");
		conflicto(registrar(ana, federativaAna, "2026-03-06", null), "TRANSFERENCIA_YA_REGISTRADA");
		registrar(ana, nacionalAna, "2026-03-06", null).andExpect(status().isCreated());
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(jsonPath("$.transferido").value("57000.50"))
				.andExpect(jsonPath("$.pendienteTransferir").value("0.00")).andExpect(jsonPath("$.recaudado").value("57000.50"));

		// Anulación: motivo obligatorio y CAS; la anulada queda en el historial y se puede registrar otra.
		anular(ana, federativaAna, primera, "0", null).andExpect(status().isBadRequest());
		anular(ana, federativaAna, primera, "0", "   ").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("VALIDACION"));
		conflicto(anular(ana, federativaAna, primera, "1", "Fecha equivocada"), "EDICION_DESACTUALIZADA");
		anular(ana, federativaAna, primera, "0", "Fecha equivocada").andExpect(status().isOk())
				.andExpect(jsonPath("$.vigente").doesNotExist()).andExpect(jsonPath("$.historial[0].estado").value("ANULADA"))
				.andExpect(jsonPath("$.historial[0].motivoAnulacion").value("Fecha equivocada"))
				.andExpect(jsonPath("$.historial[0].anuladoPor").value(admin.toString()));
		conflicto(anular(ana, federativaAna, primera, "1", "Otra vez"), "TRANSICION_NO_PERMITIDA");
		// Una marca solo se anula por la ruta de su licencia: la de la Nacional no existe bajo la Federativa.
		UUID deLaNacional = id(mvc.perform(get(transferencia(ana, nacionalAna)).cookie(sesion())), "$.vigente.id");
		for (UUID ajena : new UUID[] {deLaNacional, UUID.randomUUID()}) {
			anular(ana, federativaAna, ajena, "0", "Error").andExpect(status().isNotFound())
					.andExpect(jsonPath("$.codigo").value("TRANSFERENCIA_NO_ENCONTRADA"));
		}
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(jsonPath("$.transferido").value("42000.50"))
				.andExpect(jsonPath("$.pendienteTransferir").value("15000.00"));
		registrar(ana, federativaAna, "2026-03-07", null).andExpect(status().isCreated())
				.andExpect(jsonPath("$.vigente.fechaTransferencia").value("2026-03-07"))
				.andExpect(jsonPath("$.historial.length()").value(2)).andExpect(jsonPath("$.historial[1].estado").value("ANULADA"));
		mvc.perform(get(transferencia(ana, federativaAna)).cookie(sesion())).andExpect(status().isOk())
				.andExpect(jsonPath("$.fechaPago").value("2026-03-01")).andExpect(jsonPath("$.importe").value("15000.00"));
		mvc.perform(get(resumen()).cookie(sesion())).andExpect(jsonPath("$.transferido").value("57000.50"))
				.andExpect(jsonPath("$.licencias.length()").value(3));

		// Auditoría sin la nota ni el motivo.
		assertThat(jdbc.sql("""
				SELECT accion || '' FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion LIKE 'TRANSFERENCIA_FEDERACION%'
				ORDER BY id
				""").param("e", escuela).query(String.class).list()).containsExactly("TRANSFERENCIA_FEDERACION_REGISTRADA",
						"TRANSFERENCIA_FEDERACION_REGISTRADA", "TRANSFERENCIA_FEDERACION_ANULADA", "TRANSFERENCIA_FEDERACION_REGISTRADA");
		assertThat(jdbc.sql("SELECT string_agg(detalle::text, ' ') FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion LIKE 'TRANSFERENCIA_FEDERACION%'")
				.param("e", escuela).query(String.class).single()).doesNotContain("Drive", "equivocada");
	}

	@Test
	void dosRegistrosSimultaneosDejanUnaSolaMarcaVigente() throws Exception {
		UUID licencia = pagar(ana, id(enviar(licencias(ana), "{\"tipo\":\"FEDERATIVA\"}"), "$.id"));
		var listos = new CountDownLatch(1);
		var pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> resultados = new ArrayList<>();
			for (String fecha : List.of("2026-03-02", "2026-03-03")) {
				Callable<Integer> alta = () -> {
					listos.await();
					return registrar(ana, licencia, fecha, null).andReturn().getResponse().getStatus();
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
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.transferencia_federacion WHERE licencia_id = :l")
				.param("l", licencia).query(Long.class).single()).isEqualTo(1);
	}

	@Test
	void soloAdminDeLaEscuelaConsultaYRegistra() throws Exception {
		UUID licencia = pagar(ana, id(enviar(licencias(ana), "{\"tipo\":\"FEDERATIVA\"}"), "$.id"));
		UUID familia = datos.familia(escuela, "Familia sintética", true);
		UUID cuenta = datos.usuarioFamilia(escuela, familia, "familia@u22-7b.invalid");
		Cookie deFamilia = new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0));
		mvc.perform(get(resumen()).cookie(deFamilia)).andExpect(status().isForbidden());
		mvc.perform(get(transferencia(ana, licencia)).cookie(deFamilia)).andExpect(status().isForbidden());
		UUID otra = datos.escuela("u22-7b-otra-" + UUID.randomUUID());
		UUID otroAdmin = datos.admin(otra, "admin-otra@u22-7b.invalid", true);
		Cookie ajena = new Cookie("BP_SESION", tokens.emitir(otroAdmin, Rol.ADMIN, otra, null, 0));
		mvc.perform(get(resumen()).cookie(ajena)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("TEMPORADA_NO_ENCONTRADA"));
		mvc.perform(get(transferencia(ana, licencia)).cookie(ajena)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
		// Otra licencia del mismo deportista y temporada, pero ruta de otro deportista: no existe para él.
		mvc.perform(get(transferencia(bruno, licencia)).cookie(sesion())).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("LICENCIA_NO_ENCONTRADA"));
	}
}
