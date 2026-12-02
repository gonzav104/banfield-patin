package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.responsabilidades.habilitado=true", "banfield.responsables.alta-habilitada=false",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class ResolucionResponsabilidadBanderasDbTest extends BaseDbTest {
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@MockitoBean AlmacenDocumentos almacen;

	@Test
	void altaAdministrativaApagadaNoImpideLeerRechazarNiUsarC3() throws Exception {
		try (var c = fuente.getConnection(); var s = c.createStatement()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
			s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c4-t2.sql")));
		}
		var datos = new DatosDb(jdbc);
		var e = datos.escuela("c4t2-flags-" + UUID.randomUUID());
		var f = datos.familia(e, "Sintética", true);
		var u = datos.usuarioFamilia(e, f, "familia@flags.invalid");
		var a = datos.admin(e, "admin@flags.invalid", true);
		var t = datos.tutor(e, f, "Tutora", "Sintética");
		var d = datos.deportista(e, "20590893", "Persona", "Sintética");
		datos.vinculo(e, f, d, "ACTIVO", true, a);
		var id = jdbc.sql("""
				SELECT id FROM gestion_patin.c4_crear_solicitud(:e,:f,:u,:t,:d,'MADRE',:k,repeat('a',64),5,100,30)
				""").param("e", e).param("f", f).param("u", u).param("t", t).param("d", d)
				.param("k", UUID.randomUUID()).query(UUID.class).single();
		var c3 = jdbc.sql("INSERT INTO gestion_patin.solicitud_familiar(escuela_id,familia_id,solicitante_id) VALUES(:e,:f,:u) RETURNING id")
				.param("e", e).param("f", f).param("u", u).query(UUID.class).single();
		var ruta = ResolucionResponsabilidadHttpDbTest.RUTA;
		var sesion = new Cookie("BP_SESION", tokens.emitir(a, Rol.ADMIN, e, null, 0));
		var csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		mvc.perform(get(ruta).cookie(sesion)).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido[0].id").value(c3.toString()));
		mvc.perform(get(ruta + "/{id}", id).cookie(sesion)).andExpect(status().isOk());
		mvc.perform(post(ruta + "/{id}/resolucion", id).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content("{\"accion\":\"CONFIRMAR\",\"versionEsperada\":\"0\"}"))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("ALTA_RESPONSABLES_DESHABILITADA"));
		mvc.perform(post(ruta + "/{id}/resolucion", id).cookie(sesion, csrf).header("X-XSRF-TOKEN", csrf.getValue())
				.contentType("application/json").content("""
						{"accion":"RECHAZAR","versionEsperada":"0","motivoCodigo":"CONTACTE_AL_CLUB"}
						""")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"))
				.andExpect(jsonPath("$.version").value("1"));
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.tutor_deportista WHERE escuela_id=:e")
				.param("e", e).query(Long.class).single()).isZero();
	}
}
