package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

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

import com.banfieldpatin.backend.empadronamiento.RequisitosEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.checklist.ChecklistFederativoService;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/** Con la configuración por defecto la bandera está apagada: las escrituras dan 503 sin escribir y la lectura responde. */
@Tag("db")
@SpringBootTest(properties = { "spring.datasource.hikari.maximum-pool-size=3", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class EmpadronamientoDeshabilitadoHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	RequisitosEmpadronamiento requisitos;

	@Test
	void sinBanderaLasEscriturasDan503YNingunTramiteSePuedeMarcarListo() throws Exception {
		var datos = new DatosDb(jdbc);
		UUID escuela = datos.escuela("u22-off-" + UUID.randomUUID());
		UUID admin = datos.admin(escuela, "admin@u22off.invalid", true);
		UUID deportista = datos.deportista(escuela, "20591101", "Persona", "Sintética");
		UUID temporada = datos.temporada(escuela, 2027, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Sub 12", "201", "ACTIVO");
		String ruta = "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/empadronamiento";
		Cookie sesion = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");

		mvc.perform(post(ruta).cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue()))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(post(ruta + "/transicion").cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		String licencias = "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/licencias";
		for (String destino : List.of(licencias, licencias + "/cambio")) {
			mvc.perform(post(destino).cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
					.contentType(MediaType.APPLICATION_JSON).content("{\"tipo\":\"FEDERATIVA\"}"))
					.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		}
		mvc.perform(post(licencias + "/" + UUID.randomUUID() + "/cancelar").cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"versionEsperada\":\"0\",\"motivo\":\"x\",\"confirmacion\":true}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(post(licencias + "/" + UUID.randomUUID() + "/pago").cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"fechaPago\":\"2026-03-01\",\"comprobanteId\":\"" + UUID.randomUUID() + "\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/admin/temporadas/" + temporada + "/aranceles/FEDERATIVA")
				.cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"importe\":\"100\",\"versionEsperada\":null}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(get("/api/admin/temporadas/" + temporada + "/aranceles").cookie(sesion)).andExpect(status().isOk())
				.andExpect(jsonPath("$.aranceles.length()").value(0));
		mvc.perform(get(licencias).cookie(sesion)).andExpect(status().isOk()).andExpect(jsonPath("$.licencias.length()").value(0));
		String transferencia = licencias + "/" + UUID.randomUUID() + "/transferencia-federacion";
		mvc.perform(post(transferencia).cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"fechaTransferencia\":\"2026-03-01\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(post(transferencia + "/" + UUID.randomUUID() + "/anulacion").cookie(xsrf, sesion)
				.header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"versionEsperada\":\"0\",\"motivo\":\"x\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(get("/api/admin/temporadas/" + temporada + "/transferencias-federacion").cookie(sesion))
				.andExpect(status().isOk()).andExpect(jsonPath("$.licencias.length()").value(0))
				.andExpect(jsonPath("$.recaudado").value("0.00"));
		String apto = "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/apto-presentacion";
		mvc.perform(post(apto).cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue()))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(post(apto + "/transicion").cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accion\":\"MARCAR_LISTO\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_DESHABILITADO"));
		mvc.perform(get(apto).cookie(sesion)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("PRESENTACION_APTO_NO_ENCONTRADA"));
		mvc.perform(get(ruta).cookie(sesion)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("EMPADRONAMIENTO_NO_ENCONTRADO"));
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.apto_fisico WHERE escuela_id=:e").param("e", escuela)
				.query(Long.class).single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.empadronamiento WHERE escuela_id=:e").param("e", escuela)
				.query(Long.class).single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.licencia WHERE escuela_id=:e").param("e", escuela)
				.query(Long.class).single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND (accion LIKE 'EMPADRONAMIENTO%' OR accion LIKE 'LICENCIA%' OR accion LIKE '%ARANCEL%' OR accion LIKE 'PAGO_%')")
				.param("e", escuela).query(Long.class).single()).isZero();
		assertThat(requisitos).isInstanceOf(ChecklistFederativoService.class);
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}
}
