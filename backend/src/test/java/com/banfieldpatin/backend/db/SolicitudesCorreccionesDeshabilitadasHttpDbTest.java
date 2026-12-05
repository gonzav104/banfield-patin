package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/** U21-BIS C5-2: the corrections flag is off by default and closes every route. */
@Tag("db")
@SpringBootTest(properties = { "spring.datasource.hikari.maximum-pool-size=3", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
class SolicitudesCorreccionesDeshabilitadasHttpDbTest extends BaseDbTest {

	private static final String RUTA = "/api/familia/solicitudes/correcciones";

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;

	@Test
	void apagadaTodasLasRutasResponden503SinEfectos() throws Exception {
		var datos = new DatosDb(jdbc);
		var escuela = datos.escuela("c5-off-" + UUID.randomUUID());
		try {
			var familia = datos.familia(escuela, "Familia sintética", true);
			var cuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
			var sesion = new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0));
			var id = UUID.randomUUID();
			var alta = "{\"deportistaId\":\"" + id + "\",\"tipo\":\"CORRECCION_CONTACTO\",\"contacto\":{}}";
			for (var pedido : List.of(get(RUTA), get(RUTA + "/" + id),
					csrf(post(RUTA), sesion).header("Idempotency-Key", id).contentType("application/json").content(alta),
					csrf(put(RUTA + "/" + id), sesion).contentType("application/json")
							.content("{\"contacto\":{},\"versionEsperada\":\"0\"}"),
					csrf(delete(RUTA + "/" + id).param("versionEsperada", "0"), sesion))) {
				mvc.perform(pedido.cookie(sesion)).andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_CORRECCIONES_DESHABILITADO"));
			}
			assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_familiar WHERE escuela_id=:e")
					.param("e", escuela).query(Long.class).single()).isZero();
		} finally {
			datos.limpiarEscuela(escuela);
		}
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T req, Cookie sesion) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(cookie, sesion).header("X-XSRF-TOKEN", cookie.getValue());
	}
}
