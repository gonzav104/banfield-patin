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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.banfieldpatin.backend.familias.solicitudes.SolicitudesResponsabilidadesPropiedades;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

@Tag("db")
@SpringBootTest(properties = "banfield.autoservicio.solicitudes.habilitado=true")
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class SolicitudesResponsabilidadesDeshabilitadasHttpDbTest extends BaseDbTest {
	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired ServicioTokens tokens;
	@Autowired SolicitudesResponsabilidadesPropiedades config;

	@Test
	void c4ApagadoNoLeeNiEscribeYDejaOperativosC3YLasLecturasActuales() throws Exception {
		assertThat(config).isEqualTo(new SolicitudesResponsabilidadesPropiedades(false, 5, 100, 30));
		var datos = new DatosDb(jdbc);
		var e = datos.escuela("c4-off-" + UUID.randomUUID());
		try {
			var f = datos.familia(e, "Sintética", true);
			var u = datos.usuarioFamilia(e, f, "familia@c4.invalid");
			var a = datos.admin(e, "admin@c4.invalid", true);
			var d = datos.deportista(e, "20598290", "Persona", "Sintética");
			datos.vinculo(e, f, d, "ACTIVO", true, a);
			var sesion = new Cookie("BP_SESION", tokens.emitir(u, Rol.FAMILIA, e, f, 0));
			var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
			String ruta = "/api/familia/solicitudes/responsabilidades";
			var id = UUID.randomUUID();
			for (var r : List.of(get(ruta), get(ruta + "/{id}", id),
					post(ruta).header("Idempotency-Key", id).contentType("application/json")
							.content("{\"tutorId\":\"" + id + "\",\"deportistaId\":\"" + d + "\",\"tipoDeclarado\":\"MADRE\"}"),
					put(ruta + "/{id}", id).contentType("application/json")
							.content("{\"tipoDeclarado\":\"MADRE\",\"versionEsperada\":\"0\"}"),
					delete(ruta + "/{id}", id).param("versionEsperada", "0"))) {
				mvc.perform(r.cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue()))
						.andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.codigo").value("AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO"));
			}
			mvc.perform(get(SolicitudesFamiliaHttpDbTest.RUTA).cookie(sesion)).andExpect(status().isOk());
			mvc.perform(get("/api/familia/deportistas/{id}/responsables", d).cookie(sesion)).andExpect(status().isOk());
			assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_familiar WHERE escuela_id=:e")
					.param("e", e).query(Long.class).single()).isZero();
		} finally {
			datos.limpiarEscuela(e);
		}
	}
}
