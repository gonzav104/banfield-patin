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
					csrf(post(RUTA), sesion).header("Idempotency-Key", id).contentType("application/json").content(
							"{\"tutorId\":\"" + id + "\",\"tipo\":\"CORRECCION_IDENTIDAD_ADULTO\",\"identidad\":{\"nombre\":\"X\"}}"),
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

	/** C5-3: the same flag closes the ADMIN inbox, detail and resolution of corrections. */
	@Test
	void apagadaLasRutasAdministrativasDeCorreccionesResponden503SinEfectos() throws Exception {
		var datos = new DatosDb(jdbc);
		var escuela = datos.escuela("c5-off-" + UUID.randomUUID());
		try {
			var familia = datos.familia(escuela, "Familia sintética", true);
			var cuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
			var admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
			var deportista = datos.deportista(escuela, "32111222", "Persona", "Sintética");
			datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
			var id = jdbc.sql("""
					SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,'CORRECCION_CONTACTO','{}'::jsonb,
					    :k,repeat('a',64),5,100,30)
					""").param("e", escuela).param("f", familia).param("u", cuenta).param("d", deportista)
					.param("k", UUID.randomUUID()).query(UUID.class).single();
			var adulto = datos.tutor(escuela, familia, "Adulta", "Sintética");
			var deAdulto = jdbc.sql("""
					SELECT id FROM gestion_patin.c5_crear_solicitud_adulto(:e,:f,:u,:t,'{"nombre":"Otra"}'::jsonb,
					    :k,repeat('a',64),5,100,30)
					""").param("e", escuela).param("f", familia).param("u", cuenta).param("t", adulto)
					.param("k", UUID.randomUUID()).query(UUID.class).single();
			var sesion = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
			var ruta = "/api/admin/solicitudes-familiares";
			// With every module off the unified inbox is closed too.
			mvc.perform(get(ruta).param("tipo", "TODAS").cookie(sesion)).andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_SOLICITUDES_DESHABILITADO"));
			for (var pedido : List.of(get(ruta).param("tipo", "CORRECCION_IDENTIDAD"),
					get(ruta).param("tipo", "CORRECCION_CONTACTO"), get(ruta + "/" + id),
					get(ruta).param("tipo", "CORRECCION_IDENTIDAD_ADULTO"), get(ruta + "/" + deAdulto),
					csrf(post(ruta + "/" + deAdulto + "/resolucion"), sesion).contentType("application/json").content(
							"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\",\"confirmado\":true}"),
					csrf(post(ruta + "/" + id + "/resolucion"), sesion).contentType("application/json").content(
							"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":true}"))) {
				mvc.perform(pedido.cookie(sesion)).andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_CORRECCIONES_DESHABILITADO"));
			}
			assertThat(jdbc.sql("SELECT estado || ':' || version FROM gestion_patin.solicitud_familiar WHERE id=:id")
					.param("id", id).query(String.class).single()).isEqualTo("PENDIENTE:0");
			assertThat(jdbc.sql("SELECT estado || ':' || version FROM gestion_patin.solicitud_familiar WHERE id=:id")
					.param("id", deAdulto).query(String.class).single()).isEqualTo("PENDIENTE:0");
		} finally {
			for (String tabla : List.of("solicitud_correccion_adulto_clave", "solicitud_correccion_adulto", "solicitud_correccion_clave", "solicitud_correccion", "solicitud_familiar")) {
				jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", escuela).update();
			}
			datos.limpiarEscuela(escuela);
		}
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T req, Cookie sesion) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(cookie, sesion).header("X-XSRF-TOKEN", cookie.getValue());
	}
}
