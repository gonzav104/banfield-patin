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

import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * U22-4 por HTTP real: la presentación del apto exige empadronamiento confirmado y apto vigente y aprobado, revalida en cada
 * acción, presenta exactamente lo preparado, conserva la presentación aunque el apto cambie después y deja historial y auditoría.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class PresentacionAptoHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	private final int anio = java.time.LocalDate.now(ReglaVigenciaApto.ZONA).getYear();
	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID deportista;
	private UUID temporada;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("u22-4-" + UUID.randomUUID());
		admin = datos.admin(escuela, "admin@u22-4.invalid", true);
		deportista = datos.deportista(escuela, "20594001", "Persona", "Sintética");
		temporada = datos.temporada(escuela, anio, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Mayores", "401", "ACTIVO");
		datos.licenciaVigente(escuela, deportista, temporada, "FEDERATIVA", admin);
	}

	@AfterEach
	void limpiarPadron() {
		jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
	}

	private String ruta() {
		return "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/apto-presentacion";
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private ResultActions abrir() throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(ruta()).cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue()));
	}

	private ResultActions transicion(String accion, int version, String observacion) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		String json = "{\"accion\":\"" + accion + "\",\"versionEsperada\":\"" + version + "\""
				+ (observacion == null ? "" : ",\"observacion\":\"" + observacion + "\"") + "}";
		return mvc.perform(post(ruta() + "/transicion").cookie(xsrf, sesion()).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions conflicto(ResultActions r, String codigo) throws Exception {
		return r.andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	/** Trámite confirmado por la federación, por las transiciones que V31 admite. */
	private void empadronar() {
		UUID id = jdbc.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a) RETURNING id
				""").param("e", escuela).param("d", deportista).param("t", temporada).param("a", admin).query(UUID.class).single();
		int version = 1;
		for (String estado : new String[] {"LISTO_PARA_PRESENTAR", "PRESENTADO", "EMPADRONADO"}) {
			jdbc.sql("UPDATE gestion_patin.empadronamiento SET estado = :s, version = :v, actualizado_por = :a WHERE id = :id")
					.param("s", estado).param("v", version++).param("a", admin).param("id", id).update();
		}
	}

	/** Apto de la temporada cargado y, si corresponde, aprobado. */
	private UUID apto(String medico, boolean aprobar) {
		UUID id = jdbc.sql("""
				INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
				    tamanio_bytes, estado, cargado_por, temporada_id, fecha_emision, medico_nombre, medico_matricula)
				VALUES (:e, :d, 'APTO_FISICO', 'apto.pdf', :key, 'application/pdf', 100, 'CARGADO', :a, :t, CAST(:emision AS date),
				        :medico, '12345')
				RETURNING id
				""").param("e", escuela).param("d", deportista).param("key", UUID.randomUUID().toString()).param("a", admin)
				.param("t", temporada).param("emision", anio + "-01-01").param("medico", medico).query(UUID.class).single();
		if (aprobar) {
			jdbc.sql("""
					UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), version = version + 1
					WHERE id = :id
					""").param("a", admin).param("id", id).update();
		}
		return id;
	}

	private void retirar(UUID documento) {
		jdbc.sql("UPDATE gestion_patin.documento SET vigente = false WHERE id = :id").param("id", documento).update();
	}

	@Test
	void sePreparaYSePresentaLoAprobadoConHistorialYLaPresentacionSobreviveAlCambioDelApto() throws Exception {
		mvc.perform(get(ruta()).cookie(sesion())).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("PRESENTACION_APTO_NO_ENCONTRADA"));
		UUID primero = apto("Médica Uno", false);
		conflicto(abrir(), "EMPADRONAMIENTO_NO_CONFIRMADO");
		empadronar();
		// Cargado pero no aprobado: la aprobación médica es requisito, con el estado derivado en el detalle.
		conflicto(abrir(), "APTO_NO_VIGENTE_APROBADO").andExpect(jsonPath("$.detalles[0].campo").value("APTO_FISICO"))
				.andExpect(jsonPath("$.detalles[0].mensaje").value("EN_REVISION"));
		retirar(primero);
		UUID aprobado = apto("Médica Uno", true);
		abrir().andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.version").value("0")).andExpect(jsonPath("$.documentoId").doesNotExist());
		conflicto(abrir(), "PRESENTACION_APTO_YA_ABIERTA");
		conflicto(transicion("REGISTRAR_PRESENTACION", 0, null), "TRANSICION_NO_PERMITIDA");

		transicion("MARCAR_LISTO", 0, "nota-privada").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("LISTO_PARA_PRESENTAR"))
				.andExpect(jsonPath("$.documentoId").value(aprobado.toString()))
				.andExpect(jsonPath("$.medicoNombre").value("Médica Uno")).andExpect(jsonPath("$.medicoMatricula").value("12345"))
				.andExpect(jsonPath("$.fechaEmision").value(anio + "-01-01"));
		conflicto(transicion("REGISTRAR_PRESENTACION", 0, null), "EDICION_DESACTUALIZADA");

		// Si el apto cambió después de prepararlo, no se presenta: hay que volver a prepararlo.
		retirar(aprobado);
		UUID reemplazo = apto("Médica Dos", true);
		conflicto(transicion("REGISTRAR_PRESENTACION", 1, null), "APTO_DISTINTO_DEL_PREPARADO");
		transicion("VOLVER_A_PENDIENTE", 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.documentoId").doesNotExist()).andExpect(jsonPath("$.medicoNombre").doesNotExist());
		transicion("MARCAR_LISTO", 2, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.documentoId").value(reemplazo.toString()));
		// Corregido en el mismo documento y vuelto a aprobar: tampoco se presenta sin prepararlo de nuevo.
		jdbc.sql("""
				UPDATE gestion_patin.documento SET medico_nombre = 'Médica Tres', estado = 'CARGADO', revisado_por = NULL,
				    revisado_en = NULL, version = version + 1 WHERE id = :id
				""").param("id", reemplazo).update();
		jdbc.sql("UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), version = version + 1 WHERE id = :id")
				.param("a", admin).param("id", reemplazo).update();
		conflicto(transicion("REGISTRAR_PRESENTACION", 3, null), "APTO_DISTINTO_DEL_PREPARADO");
		transicion("VOLVER_A_PENDIENTE", 3, null).andExpect(status().isOk());
		transicion("MARCAR_LISTO", 4, null).andExpect(status().isOk()).andExpect(jsonPath("$.medicoNombre").value("Médica Tres"));
		transicion("REGISTRAR_PRESENTACION", 5, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("PRESENTADO")).andExpect(jsonPath("$.presentadoPor").value(admin.toString()))
				.andExpect(jsonPath("$.fechaPresentacion").exists());

		// Después de presentado, el apto se observa y se retira: la presentación y su foto se conservan y es terminal.
		jdbc.sql("UPDATE gestion_patin.documento SET estado = 'OBSERVADO', motivo_observacion = 'Ilegible', version = version + 1 WHERE id = :id")
				.param("id", reemplazo).update();
		retirar(reemplazo);
		mvc.perform(get(ruta()).cookie(sesion())).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PRESENTADO"))
				.andExpect(jsonPath("$.documentoId").value(reemplazo.toString()))
				.andExpect(jsonPath("$.medicoNombre").value("Médica Tres"))
				.andExpect(jsonPath("$.historial[*].estadoNuevo").value(org.hamcrest.Matchers.contains("PENDIENTE",
						"LISTO_PARA_PRESENTAR", "PENDIENTE", "LISTO_PARA_PRESENTAR", "PENDIENTE", "LISTO_PARA_PRESENTAR", "PRESENTADO")))
				.andExpect(jsonPath("$.historial[1].observacion").value("nota-privada"));
		for (String accion : new String[] {"MARCAR_LISTO", "VOLVER_A_PENDIENTE", "REGISTRAR_PRESENTACION"}) {
			conflicto(transicion(accion, 6, null), "TRANSICION_NO_PERMITIDA");
		}
		assertThat(jdbc.sql("""
				SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id = :e
				  AND accion IN ('APTO_PRESENTACION_ABIERTA', 'APTO_PRESENTACION_TRANSICIONADA')
				""").param("e", escuela).query(Long.class).single()).isEqualTo(7);
		assertThat(jdbc.sql("SELECT string_agg(detalle::text, ' ') FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion LIKE 'APTO_PRESENTACION%'")
				.param("e", escuela).query(String.class).single()).doesNotContain("nota-privada", "Médica");
	}

	@Test
	void unDeportistaInactivoNoSePreparaYOtraEscuelaOFamiliaNoAcceden() throws Exception {
		empadronar();
		apto("Médica Uno", true);
		abrir().andExpect(status().isCreated());
		datos.desactivarDeportista(deportista);
		conflicto(transicion("MARCAR_LISTO", 0, null), "DEPORTISTA_INACTIVO");
		mvc.perform(get(ruta()).cookie(sesion())).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"));

		UUID familia = datos.familia(escuela, "Familia sintética", true);
		UUID cuenta = datos.usuarioFamilia(escuela, familia, "familia@u22-4.invalid");
		mvc.perform(get(ruta()).cookie(new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0))))
				.andExpect(status().isForbidden());
		UUID otra = datos.escuela("u22-4-otra-" + UUID.randomUUID());
		UUID otroAdmin = datos.admin(otra, "admin-otra@u22-4.invalid", true);
		mvc.perform(get(ruta()).cookie(new Cookie("BP_SESION", tokens.emitir(otroAdmin, Rol.ADMIN, otra, null, 0))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("DEPORTISTA_NO_ENCONTRADO"));
	}
}
