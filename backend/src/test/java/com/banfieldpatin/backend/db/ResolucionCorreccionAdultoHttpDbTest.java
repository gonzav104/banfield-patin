package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * U21-BIS C5-4 over HTTP with the full security chain and PostgreSQL 17: ADMIN compares, approves, observes and rejects the
 * identity correction of a verified adult. Matches with other adults exist only here.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.autoservicio.correcciones.habilitado=true",
		"banfield.autoservicio.correcciones.tope-abiertas=20",
		"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=4", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
@ExtendWith(OutputCaptureExtension.class)
class ResolucionCorreccionAdultoHttpDbTest extends BaseDbTest {

	private static final String RUTA = "/api/admin/solicitudes-familiares";
	private static final String RUTA_FAMILIA = "/api/familia/solicitudes/correcciones";
	private static final String TIPO = "CORRECCION_IDENTIDAD_ADULTO";
	private static final String DNI_ACTUAL = "21111222";
	private static final String DNI_PROPUESTO = "22999001";

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@MockitoBean AlmacenDocumentos almacen;

	private DatosDb datos;
	private UUID escuela;
	private UUID ajena;
	private UUID familia;
	private UUID otraFamilia;
	private UUID cuenta;
	private UUID admin;
	private UUID adminAjeno;
	private UUID adulto;

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
			try (var s = c.createStatement()) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c5-adultos-resolucion.sql")));
			}
		}
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("c54-adm-" + UUID.randomUUID());
		ajena = datos.escuela("c54-adm-" + UUID.randomUUID());
		familia = datos.familia(escuela, "Familia sintética", true);
		otraFamilia = datos.familia(escuela, "Otra sintética", true);
		cuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
		admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
		adminAjeno = datos.admin(ajena, UUID.randomUUID() + "@c5.invalid", true);
		adulto = adulto(familia, "Adulta", "Ficha", DNI_ACTUAL);
	}

	@AfterEach
	void limpiar() {
		for (var e : List.of(escuela, ajena)) {
			for (String tabla : List.of("auditoria", "documento", "solicitud_correccion_adulto_clave",
					"solicitud_correccion_adulto", "solicitud_familiar")) {
				jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", e).update();
			}
			datos.limpiarEscuela(e);
		}
	}

	@Test
	void bandejaYComparacionConCoincidenciasPropiasYDeOtrasFamilias() throws Exception {
		var porNombre = adulto(familia, " adulta ", "NUEVA", null);
		adulto(familia, "Adulta", "Nueva", "23999001"); // two different DNI are two people
		var ajenoDni = adulto(otraFamilia, "Otra", "Persona", DNI_PROPUESTO);
		adulto(otraFamilia, "Adulta", "Nueva", null); // other families match by DNI only
		datos.desactivarTutor(adulto(otraFamilia, "Inactiva", "Persona", DNI_PROPUESTO));
		adulto(datos.familia(ajena, "Ajena", true), ajena, "De otra", "Escuela", DNI_PROPUESTO);
		var id = pedir(adulto, "\"apellido\":\"Nueva\",\"dni\":\"" + DNI_PROPUESTO + "\"");

		mvc.perform(get(RUTA).param("tipo", TIPO).cookie(sesion())).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.pendientes").value(1)).andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].tipo").value(TIPO));
		for (String tipo : List.of("CORRECCION_IDENTIDAD", "CORRECCION_CONTACTO", "ALTA_DEPORTISTA")) {
			mvc.perform(get(RUTA).param("tipo", tipo).cookie(sesion())).andExpect(jsonPath("$.totalElementos").value(0));
		}

		var r = detalle(id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.solicitud.version").value("0"))
				.andExpect(jsonPath("$.solicitud.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.solicitanteId").value(cuenta.toString()))
				.andExpect(jsonPath("$.tutorId").value(adulto.toString()))
				.andExpect(jsonPath("$.nombreAdulto").value("Adulta")).andExpect(jsonPath("$.apellidoAdulto").value("Ficha"))
				.andExpect(jsonPath("$.versionTutor").value("0")).andExpect(jsonPath("$.adultoActivo").value(true))
				.andExpect(jsonPath("$.verificacion").value("VERIFICADO")).andExpect(jsonPath("$.familiaActiva").value(true))
				.andExpect(jsonPath("$.solicitanteHabilitado").value(true))
				.andExpect(jsonPath("$.identidad.propuesta.apellido").value("Nueva"))
				.andExpect(jsonPath("$.identidad.propuesta.dni").value(DNI_PROPUESTO))
				.andExpect(jsonPath("$.identidad.propuesta.nombre").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.actual.nombre").value("Adulta"))
				.andExpect(jsonPath("$.identidad.actual.dni").value(DNI_ACTUAL))
				// A proposed DNI differs from nothing by name inside the family unless one side lacks a DNI.
				.andExpect(jsonPath("$.coincidencias.length()").value(2)).andReturn();
		assertThat((List<?>) JsonPath.read(cuerpo(r), "$.coincidencias[?(@.alcance=='FAMILIA')].tutorId"))
				.map(String::valueOf).containsExactly(porNombre.toString());
		assertThat((List<?>) JsonPath.read(cuerpo(r), "$.coincidencias[?(@.alcance=='OTRA_FAMILIA')].tutorId"))
				.map(String::valueOf).containsExactly(ajenoDni.toString());
		assertThat((List<?>) JsonPath.read(cuerpo(r), "$.coincidencias[?(@.alcance=='OTRA_FAMILIA')].familiaNombre"))
				.map(String::valueOf).containsExactly("Otra sintética");
		// The family reads the same request as before: nothing about other adults.
		var propia = cuerpo(mvc.perform(get(RUTA_FAMILIA + "/{id}", id).cookie(sesionFamilia())).andExpect(status().isOk())
				.andReturn());
		assertThat(propia).doesNotContain("coincidencias", "Otra sintética", ajenoDni.toString(), DNI_PROPUESTO);
	}

	@Test
	void aprobarAplicaSigueVerificadoDevuelveElDniARevisionSinNuevosAccesos(CapturedOutput salida) throws Exception {
		asignarCuenta(adulto, cuenta);
		var deportista = datos.deportista(escuela, "31000111", "Patinadora", "Ficha");
		datos.vinculo(escuela, familia, deportista, "ACTIVO", true, admin);
		var frente = documento("DNI_TUTOR_FRENTE", "APROBADO", true);
		var dorso = documento("DNI_TUTOR_DORSO", "APROBADO", true);
		var historico = documento("DNI_TUTOR_FRENTE", "APROBADO", false);
		var antesHistorico = fila("documento", historico);
		var antes = ficha(adulto);
		var accesos = foto("familia_deportista", "usuario", "familia", "deportista");
		var id = pedir(adulto, "\"apellido\":\"Corregida\",\"dni\":\"" + DNI_PROPUESTO + "\"");

		resolver(id, aprobar(0, 0)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.tutorId").value(adulto.toString())).andExpect(jsonPath("$.versionTutor").value("1"))
				.andExpect(jsonPath("$.camposAplicados[0]").value("dni"))
				.andExpect(jsonPath("$.camposAplicados[1]").value("apellido"))
				.andExpect(jsonPath("$.documentosEnRevision").value(2));

		var despues = ficha(adulto);
		assertThat(despues).containsEntry("apellido", "Corregida").containsEntry("dni", DNI_PROPUESTO)
				.containsEntry("nombre", "Adulta").containsEntry("version", 1L).containsEntry("verificacion", "VERIFICADO")
				.containsEntry("verificado_por", admin);
		assertThat(despues.get("verificado_en")).isNotNull();
		for (String intacto : List.of("usuario_id", "vinculo_cuenta", "declarado_por", "parentesco", "telefono", "email",
				"activo", "origen", "familia_id")) {
			assertThat(despues.get(intacto)).as(intacto).isEqualTo(antes.get(intacto));
		}
		assertThat(foto("familia_deportista", "usuario", "familia", "deportista")).isEqualTo(accesos);
		for (var d : List.of(frente, dorso)) {
			assertThat(estadoDocumento(d)).isEqualTo("CARGADO:true:1");
		}
		assertThat(fila("documento", historico)).isEqualTo(antesHistorico);
		assertThat(acciones()).containsExactlyInAnyOrder("SOLICITUD_CORRECCION_CREADA", "SOLICITUD_CORRECCION_APROBADA",
				"DOCUMENTO_DNI_DEVUELTO_A_REVISION", "DOCUMENTO_DNI_DEVUELTO_A_REVISION");
		assertThat(auditoria()).doesNotContain(DNI_PROPUESTO, DNI_ACTUAL, "Corregida", "Ficha", "Adulta")
				.contains("\"campos\": [\"dni\", \"apellido\"]", adulto.toString());
		assertThat(salida.getAll()).doesNotContain(DNI_PROPUESTO, "Corregida");
		mvc.perform(get(RUTA_FAMILIA + "/{id}", id).cookie(sesionFamilia())).andExpect(jsonPath("$.estado").value("APROBADA"));
		conflicto(id, aprobar(1, 1), "ESTADO_INCOMPATIBLE");
		conflicto(id, rechazar(1), "ESTADO_INCOMPATIBLE");
	}

	@Test
	void sinCambioEfectivoApruebaSinTocarAlAdultoNiSusDocumentos() throws Exception {
		adulto(familia, "Adulta", "Ficha", null); // an existing look-alike only matters when the identity changes
		var frente = documento("DNI_TUTOR_FRENTE", "APROBADO", true);
		var antes = ficha(adulto);
		var id = pedir(adulto, "\"nombre\":\"Adulta\",\"dni\":\"" + DNI_ACTUAL + "\"");

		resolver(id, aprobar(0, 0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.camposAplicados.length()").value(0)).andExpect(jsonPath("$.versionTutor").value("0"))
				.andExpect(jsonPath("$.documentosEnRevision").value(0));
		assertThat(ficha(adulto)).isEqualTo(antes);
		assertThat(estadoDocumento(frente)).isEqualTo("APROBADO:false:0");
	}

	@Test
	void soloLosDniAprobadosVuelvenARevision() throws Exception {
		var observado = documento("DNI_TUTOR_FRENTE", "OBSERVADO", true);
		var cargado = documento("DNI_TUTOR_DORSO", "CARGADO", true);
		var otro = adulto(familia, "Segunda", "Persona", null);
		var ajeno = documento(otro, "DNI_TUTOR_FRENTE", "APROBADO", true);
		var antes = fila("documento", ajeno);
		var id = pedir(adulto, "\"nombre\":\"Corregida\"");

		resolver(id, aprobar(0, 0)).andExpect(status().isOk()).andExpect(jsonPath("$.documentosEnRevision").value(0));
		// C5-5: the other copies keep their state and review data, with a new version so an older screen cannot review them.
		assertThat(estadoDocumento(observado)).isEqualTo("OBSERVADO:false:1");
		assertThat(estadoDocumento(cargado)).isEqualTo("CARGADO:true:1");
		assertThat(fila("documento", ajeno)).isEqualTo(antes);
	}

	@Test
	void unDuplicadoEnLaFamiliaImpideAprobarYElDeOtraFamiliaSoloInforma(CapturedOutput salida) throws Exception {
		var segundo = adulto(familia, "Segundo", "Adulto", "24999001");
		var sinDni = adulto(familia, "Sin", "Documento", null);
		var tercero = adulto(familia, "Tercera", "Persona", "26999001");
		adulto(otraFamilia, "Otra", "Persona", DNI_PROPUESTO);
		documento("DNI_TUTOR_FRENTE", "APROBADO", true);
		var porDni = pedir(adulto, "\"dni\":\"24999001\"");
		// Same name and surname as an adult without DNI, whatever the case.
		var porNombre = pedir(tercero, "\"nombre\":\"SIN\",\"apellido\":\"documento\"");
		var antes = foto();

		conflicto(porDni, aprobar(0, 0), "TUTOR_DUPLICADO");
		conflicto(porNombre, aprobar(0, 0), "TUTOR_DUPLICADO");
		assertThat(foto()).isEqualTo(antes);
		detalle(porDni).andExpect(jsonPath("$.coincidencias[0].alcance").value("FAMILIA"))
				.andExpect(jsonPath("$.coincidencias[0].tutorId").value(segundo.toString()));
		detalle(porNombre).andExpect(jsonPath("$.coincidencias[0].tutorId").value(sinDni.toString()));
		assertThat(salida.getAll()).doesNotContain("24999001");
		resolver(porDni, rechazar(0)).andExpect(status().isOk());

		var cruzado = pedir(adulto, "\"dni\":\"" + DNI_PROPUESTO + "\"");
		detalle(cruzado).andExpect(jsonPath("$.coincidencias.length()").value(1))
				.andExpect(jsonPath("$.coincidencias[0].alcance").value("OTRA_FAMILIA"));
		resolver(cruzado, aprobar(0, 0)).andExpect(status().isOk());
		assertThat(ficha(adulto)).containsEntry("dni", DNI_PROPUESTO);
	}

	@Test
	void elAdultoLaFamiliaYQuienPidioSeCompruebanAlAprobarSinEscribir() throws Exception {
		documento("DNI_TUTOR_FRENTE", "APROBADO", true);
		var id = pedir(adulto, "\"nombre\":\"Corregida\"");
		var otraCuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
		var original = identidad(adulto);

		for (String cambio : List.of("activo=false", "verificacion='DECLARADO', verificado_por=NULL, verificado_en=NULL",
				"usuario_id='" + otraCuenta + "', vinculo_cuenta='VERIFICADO'")) {
			jdbc.sql("UPDATE gestion_patin.tutor SET " + cambio + " WHERE id=:t").param("t", adulto).update();
			var antes = foto();
			conflicto(id, aprobar(0, 0), "ADULTO_NO_ELEGIBLE");
			assertThat(foto()).as(cambio).isEqualTo(antes);
			jdbc.sql("UPDATE gestion_patin.tutor SET activo=true, verificacion='VERIFICADO', usuario_id=NULL, vinculo_cuenta=NULL WHERE id=:t")
					.param("t", adulto).update();
		}
		jdbc.sql("UPDATE gestion_patin.tutor SET usuario_id=:u, vinculo_cuenta='VERIFICADO' WHERE id=:t")
				.param("u", otraCuenta).param("t", adulto).update();
		detalle(id).andExpect(jsonPath("$.solicitanteHabilitado").value(false));
		jdbc.sql("UPDATE gestion_patin.tutor SET usuario_id=NULL, vinculo_cuenta=NULL WHERE id=:t").param("t", adulto).update();

		jdbc.sql("UPDATE gestion_patin.familia SET activa=false WHERE id=:f").param("f", familia).update();
		var antes = foto();
		conflicto(id, aprobar(0, 0), "FAMILIA_INACTIVA");
		detalle(id).andExpect(jsonPath("$.familiaActiva").value(false));
		assertThat(foto()).isEqualTo(antes);
		assertThat(identidad(adulto)).isEqualTo(original);
		resolver(id, rechazar(0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"));
	}

	@Test
	void versionesViejasYBloqueosNoEscribenNada() throws Exception {
		documento("DNI_TUTOR_FRENTE", "APROBADO", true);
		var id = pedir(adulto, "\"nombre\":\"Corregida\"");
		var antes = foto();

		conflicto(id, aprobar(5, 0), "EDICION_DESACTUALIZADA");
		conflicto(id, aprobar(0, 5), "EDICION_DESACTUALIZADA");
		conflicto(id, rechazar(5), "EDICION_DESACTUALIZADA");
		for (String traba : List.of("SELECT id FROM gestion_patin.familia WHERE id='" + familia + "' FOR SHARE",
				"SELECT pg_advisory_xact_lock(2102, hashtext('" + escuela + "/" + familia + "'))",
				"SELECT id FROM gestion_patin.tutor WHERE id='" + adulto + "' FOR SHARE",
				"SELECT id FROM gestion_patin.documento WHERE tutor_id='" + adulto + "' FOR SHARE")) {
			try (var c = fuente.getConnection(); var s = c.createStatement()) {
				c.setAutoCommit(false);
				s.executeQuery(traba);
				conflicto(id, aprobar(0, 0), "CONFLICTO_CONCURRENCIA");
				c.rollback();
			}
			assertThat(foto()).as(traba).isEqualTo(antes);
		}
		resolver(id, aprobar(0, 0)).andExpect(status().isOk());
	}

	@Test
	void observarYRechazarConMotivoYLaFamiliaPuedeReenviar() throws Exception {
		var id = pedir(adulto, "\"nombre\":\"Otra\"");
		var antes = ficha(adulto);
		resolver(id, "{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\","
				+ "\"motivoDetalle\":\"  Revisar.  \"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.tutorId").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.camposAplicados").doesNotHaveJsonPath());
		assertThat(ficha(adulto)).isEqualTo(antes);
		detalle(id).andExpect(jsonPath("$.motivoCodigo").value("DATOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.motivoDetalle").value("Revisar."));
		mvc.perform(conCsrf(put(RUTA_FAMILIA + "/{id}", id), sesionFamilia()).contentType("application/json")
				.content("{\"identidad\":{\"nombre\":\"Nueva\"},\"versionEsperada\":\"1\"}")).andExpect(status().isOk());
		resolver(id, rechazar(2)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"));
		assertThat(ficha(adulto)).isEqualTo(antes);
		assertThat(acciones()).contains("SOLICITUD_CORRECCION_OBSERVADA", "SOLICITUD_CORRECCION_RECHAZADA")
				.doesNotContain("SOLICITUD_DEPORTISTA_OBSERVADA", "SOLICITUD_DEPORTISTA_RECHAZADA");
	}

	@Test
	void cuerpoCerradoConfirmacionYVersionDeOtroTipo(CapturedOutput salida) throws Exception {
		var id = pedir(adulto, "\"nombre\":\"Otra\"");
		var antes = foto();
		for (String falta : List.of(
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\"}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\",\"confirmado\":false}",
				"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\"}")) {
			resolver(id, falta).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"))
					.andExpect(jsonPath("$.detalles[0].campo").value("confirmado"));
		}
		for (String falta : List.of("{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"confirmado\":true}",
				"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"confirmado\":true,\"versionTutorEsperada\":\"0\"}")) {
			resolver(id, falta).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.detalles[0].campo").value("versionTutorEsperada"));
		}
		for (String invalido : List.of(
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\",\"versionDeportistaEsperada\":null,\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":0,\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionTutorEsperada\":\"0\",\"confirmado\":true,\"dni\":\"41999009\"}",
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\"}",
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"x\\u0000\"}",
				"{\"accion\":\"CONFIRMAR\",\"versionEsperada\":\"0\"}",
				"{\"accion\":\"CREAR_Y_VINCULAR\",\"versionEsperada\":\"0\"}")) {
			var r = resolver(id, invalido).andReturn();
			assertThat(r.getResponse().getStatus()).as(invalido).isEqualTo(400);
			assertThat(cuerpo(r)).doesNotContain("41999009");
		}
		assertThat(foto()).isEqualTo(antes);
		assertThat(salida.getAll()).doesNotContain("41999009");
	}

	@Test
	void autorizacionCsrfYEscuela() throws Exception {
		var id = pedir(adulto, "\"nombre\":\"Otra\"");
		var antes = foto();
		var otra = new Cookie("BP_SESION", tokens.emitir(adminAjeno, Rol.ADMIN, ajena, null, 0));
		mvc.perform(get(RUTA + "/{id}", id).cookie(otra)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
		for (String orden : List.of(aprobar(0, 0), rechazar(0))) {
			mvc.perform(conCsrf(post(RUTA + "/{id}/resolucion", id), otra).contentType("application/json").content(orden))
					.andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
		}
		mvc.perform(get(RUTA).param("tipo", TIPO).cookie(otra)).andExpect(jsonPath("$.totalElementos").value(0));
		mvc.perform(get(RUTA).param("tipo", TIPO)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA + "/{id}", id)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA).param("tipo", TIPO).cookie(sesionFamilia())).andExpect(status().isForbidden());
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesionFamilia())).andExpect(status().isForbidden());
		mvc.perform(conCsrf(post(RUTA + "/{id}/resolucion", id), sesionFamilia()).contentType("application/json")
				.content(aprobar(0, 0))).andExpect(status().isForbidden());
		mvc.perform(post(RUTA + "/{id}/resolucion", id).cookie(sesion()).contentType("application/json")
				.content(aprobar(0, 0))).andExpect(status().isForbidden());
		assertThat(foto()).isEqualTo(antes);
	}

	@Test
	void sinConcesionDeResolucionNoHayEfectos() throws Exception {
		var id = pedir(adulto, "\"nombre\":\"Otra\"");
		var antes = foto();
		jdbc.sql("""
				REVOKE EXECUTE ON FUNCTION gestion_patin.c5_resolver_solicitud_adulto_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)
				FROM banfield_resolucion_admin
				""").update();
		resolver(id, aprobar(0, 0)).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
		assertThat(foto()).isEqualTo(antes);
	}

	private UUID adulto(UUID f, String nombre, String apellido, String dni) {
		return adulto(f, escuela, nombre, apellido, dni);
	}

	/** An adult loaded by the club: active, verified and without account. */
	private UUID adulto(UUID f, UUID e, String nombre, String apellido, String dni) {
		var id = datos.tutor(e, f, nombre, apellido);
		jdbc.sql("UPDATE gestion_patin.tutor SET dni=:d WHERE id=:t").param("d", dni, java.sql.Types.VARCHAR)
				.param("t", id).update();
		return id;
	}

	private void asignarCuenta(UUID tutor, UUID usuario) {
		jdbc.sql("UPDATE gestion_patin.tutor SET usuario_id=:u, vinculo_cuenta='VERIFICADO' WHERE id=:t")
				.param("u", usuario).param("t", tutor).update();
	}

	private String pedir(UUID tutor, String campos) throws Exception {
		var r = mvc.perform(conCsrf(post(RUTA_FAMILIA), sesionFamilia()).header("Idempotency-Key", UUID.randomUUID())
				.contentType("application/json")
				.content("{\"tutorId\":\"" + tutor + "\",\"tipo\":\"" + TIPO + "\",\"identidad\":{" + campos + "}}"))
				.andExpect(status().isCreated()).andReturn();
		return JsonPath.read(cuerpo(r), "$.id");
	}

	private UUID documento(String tipo, String estado, boolean vigente) {
		return documento(adulto, tipo, estado, vigente);
	}

	private UUID documento(UUID tutor, String tipo, String estado, boolean vigente) {
		var id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,tutor_id,tipo,nombre_original,storage_key,mime_type,
				    tamanio_bytes,estado,motivo_observacion,vigente,cargado_por,revisado_por,revisado_en)
				VALUES (:id,:e,:t,:tipo,'sintetico.pdf',:k,'application/pdf',1,:s,CASE WHEN :s='OBSERVADO' THEN 'Revisar' END,
				    :v,:u,CASE WHEN :s <> 'CARGADO' THEN CAST(:a AS uuid) END,CASE WHEN :s <> 'CARGADO' THEN now() END)
				""").param("id", id).param("e", escuela).param("t", tutor).param("tipo", tipo).param("k", id.toString())
				.param("s", estado).param("v", vigente).param("u", cuenta).param("a", admin).update();
		return id;
	}

	private String estadoDocumento(UUID id) {
		return jdbc.sql("SELECT estado || ':' || (revisado_por IS NULL)::text || ':' || version FROM gestion_patin.documento WHERE id=:id")
				.param("id", id).query(String.class).single();
	}

	private Map<String, Object> ficha(UUID tutor) {
		return fila("tutor", tutor);
	}

	/** Without the timestamp that the fixture changes of this test move. */
	private Map<String, Object> identidad(UUID tutor) {
		var fila = ficha(tutor);
		fila.remove("actualizado_en");
		return fila;
	}

	private Map<String, Object> fila(String tabla, UUID id) {
		return jdbc.sql("SELECT * FROM gestion_patin." + tabla + " WHERE id=:id").param("id", id).query().singleRow();
	}

	private List<String> acciones() {
		return jdbc.sql("SELECT accion FROM gestion_patin.auditoria WHERE escuela_id=:e").param("e", escuela)
				.query(String.class).list();
	}

	private String auditoria() {
		return String.join("\n", jdbc.sql("SELECT detalle::text FROM gestion_patin.auditoria WHERE escuela_id=:e")
				.param("e", escuela).query(String.class).list());
	}

	private String foto() {
		return foto("tutor", "documento", "solicitud_familiar", "solicitud_correccion_adulto", "auditoria");
	}

	private String foto(String... tablas) {
		var texto = new StringBuilder();
		for (String tabla : tablas) {
			texto.append(jdbc.sql("SELECT coalesce(string_agg(row_to_json(t)::text, E'\\n' ORDER BY row_to_json(t)::text), '') "
					+ "FROM gestion_patin." + tabla + " t WHERE t.escuela_id=:e").param("e", escuela).query(String.class)
					.single()).append('\n');
		}
		return texto.toString();
	}

	private static String aprobar(int version, int versionTutor) {
		return "{\"accion\":\"APROBAR\",\"versionEsperada\":\"" + version + "\",\"versionTutorEsperada\":\"" + versionTutor
				+ "\",\"confirmado\":true}";
	}

	private static String rechazar(int version) {
		return "{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"" + version
				+ "\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"confirmado\":true}";
	}

	private ResultActions detalle(String id) throws Exception {
		return mvc.perform(get(RUTA + "/{id}", id).cookie(sesion()));
	}

	private ResultActions resolver(String id, String json) throws Exception {
		return mvc.perform(conCsrf(post(RUTA + "/{id}/resolucion", id), sesion()).contentType("application/json").content(json));
	}

	private void conflicto(String id, String json, String codigo) throws Exception {
		resolver(id, json).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
	}

	private Cookie sesion() {
		return new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
	}

	private Cookie sesionFamilia() {
		return new Cookie("BP_SESION", tokens.emitir(cuenta, Rol.FAMILIA, escuela, familia, 0));
	}

	private <T extends org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<T>> T conCsrf(
			T peticion, Cookie sesion) throws Exception {
		var cookie = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return peticion.cookie(cookie, sesion).header("X-XSRF-TOKEN", cookie.getValue());
	}

	private static String cuerpo(MvcResult r) throws Exception {
		return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
	}
}
