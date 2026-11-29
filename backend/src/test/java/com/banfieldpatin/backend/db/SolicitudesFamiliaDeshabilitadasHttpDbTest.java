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
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaPropiedades;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

@Tag("db")
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=4")
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class SolicitudesFamiliaDeshabilitadasHttpDbTest extends BaseDbTest {
	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired ServicioTokens tokens;
	@Autowired SolicitudesFamiliaPropiedades propiedades;

	@Test
	void apagadaPorDefectoNoPermiteLeerNiEscribir() throws Exception {
		assertThat(propiedades.habilitado()).isFalse();
		assertThat(propiedades.topeAbiertas()).isEqualTo(5);
		assertThat(propiedades.topeClavesProtegidas()).isEqualTo(100);
		assertThat(propiedades.proteccionIdempotenteDias()).isEqualTo(30);
		String ruta = SolicitudesFamiliaHttpDbTest.RUTA;
		var datos = new DatosDb(jdbc);
		var e = datos.escuela("solicitudes-off-" + UUID.randomUUID());
		try {
			var f = datos.familia(e, "Familia", true);
			var u = datos.usuarioFamilia(e, f, UUID.randomUUID() + "@example.invalid");
			var sesion = new Cookie("BP_SESION", tokens.emitir(u, Rol.FAMILIA, e, f, 0));
			var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
			var id = UUID.randomUUID();
			var admin = datos.admin(e, UUID.randomUUID() + "@example.invalid", true);
			var sesionAdmin = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, e, null, 0));
			String rutasAdmin = "/api/admin/solicitudes-familiares";
			for (var r : List.of(get(rutasAdmin), get(rutasAdmin + "/{id}", id))) {
				mvc.perform(r.cookie(sesionAdmin)).andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_SOLICITUDES_DESHABILITADO"));
			}
			for (var r : List.of(get(ruta), get(ruta + "/{id}", id),
					post(ruta).header("Idempotency-Key", id.toString())
							.contentType(MediaType.APPLICATION_JSON).content(SolicitudesFamiliaHttpDbTest.altaJson("20599001")),
					put(ruta + "/{id}", id).contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"datos":{"dni":"20599001","nombre":"Persona","apellido":"Sintética"},
									"relacionDeclarada":"Tutor","versionEsperada":"0"}
									"""),
					delete(ruta + "/{id}", id).param("versionEsperada", "0"))) {
				mvc.perform(r.cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue()))
						.andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_SOLICITUDES_DESHABILITADO"));
			}
			mvc.perform(post(rutasAdmin + "/{id}/resolucion", id).cookie(sesionAdmin, csrf)
					.header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"accion\":\"CREAR_Y_VINCULAR\",\"versionEsperada\":\"0\"}"))
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_SOLICITUDES_DESHABILITADO"));
			assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_familiar WHERE escuela_id=:e")
					.param("e", e).query(Long.class).single()).isZero();
		} finally {
			datos.limpiarEscuela(e);
		}
	}
}
