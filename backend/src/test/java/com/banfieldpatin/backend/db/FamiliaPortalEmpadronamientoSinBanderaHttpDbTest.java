package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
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

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * Con la bandera del módulo APAGADA (el valor por defecto) la FAMILIA recibe {@code habilitado=false} y ningún otro dato, y un
 * deportista ajeno sigue siendo el mismo 404: la bandera no permite distinguirlo.
 */
@Tag("db")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = { "banfield.empadronamiento.habilitado=false",
		"spring.datasource.hikari.maximum-pool-size=3", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class FamiliaPortalEmpadronamientoSinBanderaHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	SesionVigenteHttpDbTest.Contador contador;

	private DatosDb datos;
	private UUID escuela;
	private UUID familia;
	private UUID usuario;
	private UUID temporada;
	private UUID propio;
	private UUID ajeno;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		contador.baseCaida.set(false);
		escuela = datos.escuela("emp-fam-off-" + UUID.randomUUID());
		UUID admin = datos.admin(escuela, "admin@emp-fam-off.example", true);
		familia = datos.familia(escuela, "Familia Uno", true);
		UUID otra = datos.familia(escuela, "Familia Dos", true);
		usuario = datos.usuarioFamilia(escuela, familia, "uno@emp-fam-off.example");
		temporada = datos.temporada(escuela, 2026, true);
		propio = datos.deportista(escuela, "38000001", "Lola", "Propia", true);
		ajeno = datos.deportista(escuela, "38000002", "Nico", "Ajeno", true);
		datos.vinculo(escuela, familia, propio, "ACTIVO", true, admin);
		datos.vinculo(escuela, otra, ajeno, "ACTIVO", true, admin);
		datos.datosDeportivos(escuela, propio, temporada, "cat26", null, "ACTIVO");
		datos.datosDeportivos(escuela, ajeno, temporada, "cat26", null, "ACTIVO");
		datos.licenciaVigente(escuela, propio, temporada, "FEDERATIVA", admin);
	}

	/** Las licencias son append-only: no se borra la escuela (cada prueba usa una de nombre único). */
	@AfterEach
	void restaurar() {
		contador.baseCaida.set(false);
	}

	private MockHttpServletResponse pedir(UUID deportista) throws Exception {
		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", usuario)
				.query(Long.class).single();
		Cookie sesion = new Cookie("BP_SESION", tokens.emitir(usuario, Rol.FAMILIA, escuela, familia, version));
		return mvc.perform(get("/api/familia/deportistas/" + deportista + "/temporadas/" + temporada + "/empadronamiento")
				.cookie(sesion)).andReturn().getResponse();
	}

	@Test
	void conLaBanderaApagadaLaRespuestaEsSoloHabilitadoFalse() throws Exception {
		MockHttpServletResponse r = pedir(propio);

		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(
				"{\"habilitado\":false,\"anio\":null,\"estado\":null,\"fechaPresentacion\":null,\"fechaConfirmacion\":null,"
						+ "\"requisitos\":[],\"licencias\":[]}");
	}

	@Test
	void conLaBanderaApagadaUnDeportistaAjenoSigueSiendoElMismo404() throws Exception {
		MockHttpServletResponse r = pedir(ajeno);

		assertThat(r.getStatus()).isEqualTo(404);
		assertThat(r.getContentAsString(StandardCharsets.UTF_8)).contains("DEPORTISTA_TEMPORADA_NO_ENCONTRADA");
	}
}
