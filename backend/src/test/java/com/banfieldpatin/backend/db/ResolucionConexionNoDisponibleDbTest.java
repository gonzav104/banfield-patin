package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

import javax.sql.DataSource;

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

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

abstract class ResolucionFalloConexionDb extends BaseDbTest {
	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;

	@Test
	void sinConexionAutorizadaNoHayFallbackNiEfectos() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
		}
		var datos = new DatosDb(jdbc);
		var e = datos.escuela("resolucion-offline-" + UUID.randomUUID());
		try {
			var f = datos.familia(e, "Familia", true);
			var u = datos.usuarioFamilia(e, f, UUID.randomUUID() + "@example.invalid");
			var a = datos.admin(e, UUID.randomUUID() + "@example.invalid", true);
			var id = jdbc.sql("""
					INSERT INTO gestion_patin.solicitud_familiar (escuela_id,familia_id,solicitante_id)
					VALUES (:e,:f,:u) RETURNING id
					""").param("e", e).param("f", f).param("u", u).query(UUID.class).single();
			jdbc.sql("""
					INSERT INTO gestion_patin.solicitud_deportista
					    (solicitud_id,escuela_id,familia_id,dni,nombre,apellido,relacion_declarada)
					VALUES (:id,:e,:f,'20599005','Caso','Sintético','Tutor')
					""").param("id", id).param("e", e).param("f", f).update();
			var sesion = new Cookie("BP_SESION", tokens.emitir(a, Rol.ADMIN, e, null, 0));
			// El otro camino ADMIN debe seguir disponible con la conexión común.
			mvc.perform(get("/api/admin/solicitudes-familiares/{id}", id).cookie(sesion))
					.andExpect(status().isOk());
			var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
			mvc.perform(post("/api/admin/solicitudes-familiares/{id}/resolucion", id).cookie(sesion, csrf)
					.header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
					.content("""
							{"accion":"CREAR_Y_VINCULAR","versionEsperada":"0"}
							""")).andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
			assertThat(jdbc.sql("SELECT estado FROM gestion_patin.solicitud_familiar WHERE id=:id")
					.param("id", id).query(String.class).single()).isEqualTo("PENDIENTE");
			assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id")
					.param("id", id).query(Long.class).single()).isOne();
			for (String tabla : new String[]{"deportista", "familia_deportista", "auditoria"}) {
				assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin." + tabla + " WHERE escuela_id=:e")
						.param("e", e).query(Long.class).single()).isZero();
			}
		} finally {
			jdbc.sql("DELETE FROM gestion_patin.solicitud_deportista WHERE escuela_id=:e").param("e", e).update();
			jdbc.sql("DELETE FROM gestion_patin.solicitud_familiar WHERE escuela_id=:e").param("e", e).update();
			datos.limpiarEscuela(e);
		}
	}
}

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=", "spring.datasource.hikari.maximum-pool-size=3"})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ResolucionConexionAusenteDbTest extends ResolucionFalloConexionDb { }

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=incorrecta", "spring.datasource.hikari.maximum-pool-size=3"})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ResolucionConexionIncorrectaDbTest extends ResolucionFalloConexionDb { }
