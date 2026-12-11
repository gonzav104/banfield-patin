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
 * U22-5 (T5-1) por HTTP real: el panel de empadronamiento de una temporada lista el padrón interno con el estado del trámite y
 * la licencia, con conteos, búsqueda y filtro, sin consultas por fila, solo ADMIN y acotado a su escuela.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=4",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class PanelEmpadronamientoHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID temporada;
	private UUID ana;
	private UUID bruno;
	private UUID carla;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-5-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-5.invalid", true);
		temporada = datos.temporada(escuela, 2027, true);
		datos.arancel(escuela, temporada, "FEDERATIVA", "15000.00", admin);
		datos.arancel(escuela, temporada, "NACIONAL", "42000.50", admin);
		ana = datos.deportista(escuela, "20595001", "Ana", "Alfa");
		bruno = datos.deportista(escuela, "20595002", "Bruno", "Beta");
		carla = datos.deportista(escuela, "20595003", "Carla", "Gamma");
		UUID inactivo = datos.deportista(escuela, "20595004", "Dora", "Delta", false);
		UUID otraTemporada = datos.temporada(escuela, 2028, false);
		UUID eli = datos.deportista(escuela, "20595005", "Eli", "Epsilon");
		// Fixed runner numbers: a random prefix of the id can collide inside one season (uq_numero_corredor_por_temporada).
		int numero = 901;
		for (UUID d : new UUID[] {ana, bruno, carla, inactivo}) {
			datos.datosDeportivos(escuela, d, temporada, "Mayores", String.valueOf(numero++), "ACTIVO");
		}
		datos.datosDeportivos(escuela, eli, otraTemporada, "Mayores", "950", "ACTIVO");
	}

	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private ResultActions enviar(String destino, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(destino).cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions panel(String consulta) throws Exception {
		return mvc.perform(get("/api/admin/temporadas/" + temporada + "/empadronamientos" + consulta).cookie(sesion()));
	}

	/** Ana: trámite pendiente y licencia Federativa vigente con un cambio a Nacional en curso. Carla: trámite listo para presentar. Bruno: nada. */
	private void escenario() throws Exception {
		for (UUID d : new UUID[] {ana, carla}) {
			enviar("/api/admin/deportistas/" + d + "/temporadas/" + temporada + "/licencias", "{\"tipo\":\"FEDERATIVA\"}")
					.andExpect(status().isCreated());
			enviar("/api/admin/deportistas/" + d + "/temporadas/" + temporada + "/empadronamiento", "{}")
					.andExpect(status().isCreated());
		}
		enviar("/api/admin/deportistas/" + ana + "/temporadas/" + temporada + "/licencias/cambio", "{\"tipo\":\"NACIONAL\"}")
				.andExpect(status().isCreated());
		jdbc.sql("""
				UPDATE gestion_patin.empadronamiento SET estado = 'LISTO_PARA_PRESENTAR', version = version + 1, actualizado_por = :a
				WHERE deportista_id = :d AND temporada_id = :t
				""").param("a", admin).param("d", carla).param("t", temporada).update();
	}

	@Test
	void listaElPadronConEstadoDelTramiteLicenciaConteosBusquedaYFiltro() throws Exception {
		escenario();
		panel("").andExpect(status().isOk()).andExpect(jsonPath("$.temporadaId").value(temporada.toString()))
				.andExpect(jsonPath("$.conteos.SIN_TRAMITE").value(1)).andExpect(jsonPath("$.conteos.PENDIENTE").value(1))
				.andExpect(jsonPath("$.conteos.LISTO_PARA_PRESENTAR").value(1)).andExpect(jsonPath("$.conteos.PRESENTADO").value(0))
				.andExpect(jsonPath("$.conteos.OBSERVADO").value(0)).andExpect(jsonPath("$.conteos.EMPADRONADO").value(0))
				.andExpect(jsonPath("$.deportistas.totalElementos").value(3))
				.andExpect(jsonPath("$.deportistas.contenido.length()").value(3))
				.andExpect(jsonPath("$.deportistas.contenido[0].apellido").value("Alfa"))
				.andExpect(jsonPath("$.deportistas.contenido[0].estadoTramite").value("PENDIENTE"))
				.andExpect(jsonPath("$.deportistas.contenido[0].licenciaTipo").value("FEDERATIVA"))
				.andExpect(jsonPath("$.deportistas.contenido[0].licenciaSituacion").value("VIGENTE"))
				.andExpect(jsonPath("$.deportistas.contenido[0].cambioDeLicenciaEnCurso").value(true))
				.andExpect(jsonPath("$.deportistas.contenido[0].dniEnmascarado").value(org.hamcrest.Matchers.not("20595001")))
				.andExpect(jsonPath("$.deportistas.contenido[1].estadoTramite").value("SIN_TRAMITE"))
				.andExpect(jsonPath("$.deportistas.contenido[1].licenciaTipo").doesNotExist())
				.andExpect(jsonPath("$.deportistas.contenido[1].cambioDeLicenciaEnCurso").value(false))
				.andExpect(jsonPath("$.deportistas.contenido[2].estadoTramite").value("LISTO_PARA_PRESENTAR"))
				.andExpect(jsonPath("$.deportistas.contenido[2].cambioDeLicenciaEnCurso").value(false));
		// El filtro de estado recorta la página pero no los conteos; el deportista inactivo y el de otra temporada no figuran.
		panel("?estadoTramite=SIN_TRAMITE").andExpect(jsonPath("$.deportistas.totalElementos").value(1))
				.andExpect(jsonPath("$.deportistas.contenido[0].apellido").value("Beta"))
				.andExpect(jsonPath("$.conteos.PENDIENTE").value(1));
		panel("?estadoTramite=LISTO_PARA_PRESENTAR").andExpect(jsonPath("$.deportistas.contenido[0].apellido").value("Gamma"));
		// Búsqueda por apellido, por nombre y por prefijo del DNI; los conteos respetan la búsqueda.
		panel("?busqueda=alf").andExpect(jsonPath("$.deportistas.totalElementos").value(1))
				.andExpect(jsonPath("$.conteos.PENDIENTE").value(1)).andExpect(jsonPath("$.conteos.SIN_TRAMITE").value(0));
		panel("?busqueda=bruno").andExpect(jsonPath("$.deportistas.contenido[0].apellido").value("Beta"));
		panel("?busqueda=2059500").andExpect(jsonPath("$.deportistas.totalElementos").value(3));
		panel("?busqueda=nadie").andExpect(jsonPath("$.deportistas.totalElementos").value(0))
				.andExpect(jsonPath("$.deportistas.contenido.length()").value(0));
		// Paginación.
		panel("?size=2&page=1").andExpect(jsonPath("$.deportistas.contenido.length()").value(1))
				.andExpect(jsonPath("$.deportistas.contenido[0].apellido").value("Gamma"))
				.andExpect(jsonPath("$.deportistas.totalElementos").value(3));
		panel("?estadoTramite=INVENTADO").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
	}

	@Test
	void lecturaDisponibleSoloParaAdminDeLaEscuelaYSinDependerDeLaBandera() throws Exception {
		UUID familia = datos.familia(escuela, "Familia sintética", true);
		UUID cuenta = datos.usuarioFamilia(escuela, familia, "familia@u22-5.invalid");
		Cookie deFamilia = new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0));
		mvc.perform(get("/api/admin/temporadas/" + temporada + "/empadronamientos").cookie(deFamilia))
				.andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/temporadas/" + temporada + "/empadronamientos")).andExpect(status().isUnauthorized());
		UUID otra = datos.escuela("u22-5-otra-" + UUID.randomUUID());
		UUID otroAdmin = datos.admin(otra, "admin-otra@u22-5.invalid", true);
		Cookie ajena = new Cookie("BP_SESION", tokens.emitir(otroAdmin, Rol.ADMIN, otra, null, 0));
		mvc.perform(get("/api/admin/temporadas/" + temporada + "/empadronamientos").cookie(ajena))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("TEMPORADA_NO_ENCONTRADA"));
	}
}
