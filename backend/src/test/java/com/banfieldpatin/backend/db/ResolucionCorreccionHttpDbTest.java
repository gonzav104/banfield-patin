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
 * U21-BIS C5-3 over HTTP with the full security chain and PostgreSQL 17: ADMIN compares, approves, observes and rejects
 * family corrections. Matches with other athletes are visible to ADMIN only.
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
class ResolucionCorreccionHttpDbTest extends BaseDbTest {

	private static final String RUTA = "/api/admin/solicitudes-familiares";
	private static final String RUTA_FAMILIA = "/api/familia/solicitudes/correcciones";
	private static final String IDENTIDAD = "CORRECCION_IDENTIDAD";
	private static final String CONTACTO = "CORRECCION_CONTACTO";
	private static final String DNI_PROPUESTO = "41999001";

	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired JdbcClient jdbc;
	@Autowired DataSource fuente;
	@MockitoBean AlmacenDocumentos almacen;

	private DatosDb datos;
	private UUID escuela;
	private UUID ajena;
	private UUID familia;
	private UUID cuenta;
	private UUID admin;
	private UUID adminAjeno;
	private UUID deportista;

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
			try (var s = c.createStatement()) {
				s.execute(Files.readString(Path.of("ops/postgresql/autorizar-runtime-c5-resolucion.sql")));
			}
		}
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("c5-adm-" + UUID.randomUUID());
		ajena = datos.escuela("c5-adm-" + UUID.randomUUID());
		familia = datos.familia(escuela, "Familia sintética", true);
		cuenta = datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@c5.invalid");
		admin = datos.admin(escuela, UUID.randomUUID() + "@c5.invalid", true);
		adminAjeno = datos.admin(ajena, UUID.randomUUID() + "@c5.invalid", true);
		deportista = vinculado("31111222", "Patinadora", "Ficha");
	}

	@AfterEach
	void limpiar() {
		for (var e : List.of(escuela, ajena)) {
			for (String tabla : List.of("auditoria", "documento", "solicitud_correccion_clave", "solicitud_correccion",
					"solicitud_familiar")) {
				jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id=:e").param("e", e).update();
			}
			datos.limpiarEscuela(e);
		}
	}

	@Test
	void bandejaYComparacionDeIdentidadConCoincidenciasSoloDeLaEscuela() throws Exception {
		var otro = datos.deportista(escuela, DNI_PROPUESTO, "Coincide", "Dni");
		var inactivo = datos.deportistaConCuil(escuela, "42999001", "27419990014", "Coincide", "Cuil");
		datos.desactivarDeportista(inactivo);
		datos.deportista(ajena, DNI_PROPUESTO, "De otra", "Escuela");
		var id = identidad(deportista, "\"dni\":\"" + DNI_PROPUESTO + "\",\"cuil\":\"27-41999001-4\",\"nombre\":\"Propuesta\"");

		mvc.perform(get(RUTA).param("tipo", IDENTIDAD).cookie(sesion())).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.pendientes").value(1)).andExpect(jsonPath("$.contenido[0].id").value(id))
				.andExpect(jsonPath("$.contenido[0].tipo").value(IDENTIDAD));
		mvc.perform(get(RUTA).param("tipo", CONTACTO).cookie(sesion())).andExpect(jsonPath("$.totalElementos").value(0));
		mvc.perform(get(RUTA).cookie(sesion())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));

		var detalle = detalle(id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.solicitud.version").value("0"))
				.andExpect(jsonPath("$.solicitud.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.solicitanteId").value(cuenta.toString()))
				.andExpect(jsonPath("$.deportistaId").value(deportista.toString()))
				.andExpect(jsonPath("$.deportistaActivo").value(true))
				.andExpect(jsonPath("$.versionDeportista").value("0"))
				.andExpect(jsonPath("$.vinculoActivo").value(true))
				.andExpect(jsonPath("$.identidad.propuesta.dni").value(DNI_PROPUESTO))
				.andExpect(jsonPath("$.identidad.propuesta.cuil").value("27419990014"))
				.andExpect(jsonPath("$.identidad.propuesta.nombre").value("Propuesta"))
				.andExpect(jsonPath("$.identidad.propuesta.apellido").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.identidad.actual.dni").value("31111222"))
				.andExpect(jsonPath("$.identidad.actual.apellido").value("Ficha"))
				.andExpect(jsonPath("$.contacto").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.coincidencias.length()").value(2)).andReturn();
		assertThat((List<?>) JsonPath.read(cuerpo(detalle), "$.coincidencias[?(@.campo=='dni')].deportistaId"))
				.map(String::valueOf).containsExactly(otro.toString());
		assertThat((List<?>) JsonPath.read(cuerpo(detalle), "$.coincidencias[?(@.campo=='cuil')].activo"))
				.map(String::valueOf).containsExactly("false");
		// The family reads the same request as before: nothing about other athletes.
		var propia = cuerpo(mvc.perform(get(RUTA_FAMILIA + "/{id}", id).cookie(sesionFamilia())).andExpect(status().isOk())
				.andReturn());
		assertThat(propia).doesNotContain("coincidencias", "Coincide", otro.toString(), DNI_PROPUESTO);
	}

	@Test
	void comparacionDeContactoSinCoincidencias() throws Exception {
		jdbc.sql("UPDATE gestion_patin.deportista SET localidad='Banfield', email_federativo='x@y.invalid' WHERE id=:d")
				.param("d", deportista).update();
		var id = contacto(deportista, "\"partido\":\"Lomas\"");
		detalle(id).andExpect(status().isOk()).andExpect(jsonPath("$.contacto.propuesto.partido").value("Lomas"))
				.andExpect(jsonPath("$.nombreDeportista").isNotEmpty()).andExpect(jsonPath("$.apellidoDeportista").isNotEmpty())
				.andExpect(jsonPath("$.contacto.actual.localidad").value("Banfield"))
				.andExpect(jsonPath("$.identidad").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.coincidencias.length()").value(0));
	}

	@Test
	void aprobarIdentidadAplicaDevuelveElDniARevisionYAuditaSoloNombres(CapturedOutput salida) throws Exception {
		var frente = documento("DNI_DEPORTISTA_FRENTE");
		var dorso = documento("DNI_DEPORTISTA_DORSO");
		var id = identidad(deportista, "\"dni\":\"" + DNI_PROPUESTO + "\",\"apellido\":\"Corregida\"");
		resolver(id, aprobar(0, 0)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.deportistaId").value(deportista.toString()))
				.andExpect(jsonPath("$.versionDeportista").value("1"))
				.andExpect(jsonPath("$.camposAplicados[0]").value("dni"))
				.andExpect(jsonPath("$.camposAplicados[1]").value("apellido"))
				.andExpect(jsonPath("$.documentosEnRevision").value(2));
		assertThat(ficha(deportista)).containsEntry("dni", DNI_PROPUESTO).containsEntry("apellido", "Corregida")
				.containsEntry("nombre", "Patinadora").containsEntry("version", 1L);
		for (var d : List.of(frente, dorso)) {
			assertThat(estadoDocumento(d)).isEqualTo("CARGADO:true:1");
		}
		assertThat(acciones()).containsExactlyInAnyOrder("SOLICITUD_CORRECCION_CREADA", "SOLICITUD_CORRECCION_APROBADA",
				"DOCUMENTO_DNI_DEVUELTO_A_REVISION", "DOCUMENTO_DNI_DEVUELTO_A_REVISION");
		assertThat(auditoria()).doesNotContain(DNI_PROPUESTO, "Corregida", "31111222");
		assertThat(salida.getAll()).doesNotContain(DNI_PROPUESTO, "Corregida");
		mvc.perform(get(RUTA_FAMILIA + "/{id}", id).cookie(sesionFamilia()))
				.andExpect(jsonPath("$.estado").value("APROBADA"));
		resolver(id, aprobar(1, 1)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ESTADO_INCOMPATIBLE"));
	}

	@Test
	void aprobarContactoYAprobacionSinCambioNoTocanElDni() throws Exception {
		var frente = documento("DNI_DEPORTISTA_FRENTE");
		var contacto = contacto(deportista, "\"partido\":\"Lomas\"");
		resolver(contacto, aprobar(0, 0)).andExpect(status().isOk())
				.andExpect(jsonPath("$.camposAplicados[0]").value("partido"))
				.andExpect(jsonPath("$.documentosEnRevision").value(0));
		assertThat(ficha(deportista)).containsEntry("partido", "Lomas").containsEntry("version", 1L);
		var igual = identidad(deportista, "\"nombre\":\"Patinadora\"");
		resolver(igual, aprobar(0, 1)).andExpect(status().isOk()).andExpect(jsonPath("$.camposAplicados.length()").value(0))
				.andExpect(jsonPath("$.versionDeportista").value("1"));
		assertThat(ficha(deportista)).containsEntry("version", 1L);
		assertThat(estadoDocumento(frente)).isEqualTo("APROBADO:false:0");
	}

	@Test
	void conflictosNoEscribenNada(CapturedOutput salida) throws Exception {
		datos.deportista(escuela, DNI_PROPUESTO, "Otro", "Activo");
		var inactivo = datos.deportista(escuela, "41999002", "Otro", "Inactivo");
		datos.desactivarDeportista(inactivo);
		datos.deportistaConCuil(escuela, "41999003", "20419990036", "Otro", "Cuil");
		documento("DNI_DEPORTISTA_FRENTE");
		var activo = identidad(deportista, "\"dni\":\"" + DNI_PROPUESTO + "\"");
		var reservado = identidad(vinculado("31111223", "Dos", "Ficha"), "\"dni\":\"41999002\"");
		var cuil = identidad(vinculado("31111224", "Tres", "Ficha"), "\"cuil\":\"20-41999003-6\"");
		var revocado = vinculado("31111225", "Cuatro", "Ficha");
		var sinVinculo = identidad(revocado, "\"nombre\":\"Otra\"");
		jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO', es_principal=false WHERE deportista_id=:d")
				.param("d", revocado).update();
		var antes = foto();

		conflicto(activo, aprobar(0, 0), "DNI_DUPLICADO");
		conflicto(reservado, aprobar(0, 0), "DNI_RESERVADO_POR_INACTIVO");
		conflicto(cuil, aprobar(0, 0), "CUIL_DUPLICADO");
		conflicto(sinVinculo, aprobar(0, 0), "VINCULO_NO_ACTIVO");
		conflicto(activo, aprobar(5, 0), "EDICION_DESACTUALIZADA");
		conflicto(activo, aprobar(0, 5), "EDICION_DESACTUALIZADA");
		detalle(sinVinculo).andExpect(jsonPath("$.vinculoActivo").value(false));
		assertThat(foto()).isEqualTo(antes);
		assertThat(salida.getAll()).doesNotContain(DNI_PROPUESTO, "41999002", "20419990036");

		try (var traba = fuente.getConnection(); var s = traba.createStatement()) {
			traba.setAutoCommit(false);
			s.executeQuery("SELECT id FROM gestion_patin.familia WHERE id='" + familia + "' FOR UPDATE");
			conflicto(activo, rechazar(0), "CONFLICTO_CONCURRENCIA");
			traba.rollback();
		}
		assertThat(foto()).isEqualTo(antes);
	}

	@Test
	void unaFamiliaInactivaNoPermiteAprobarPeroSiRechazar() throws Exception {
		var id = identidad(deportista, "\"nombre\":\"Otra\"");
		jdbc.sql("UPDATE gestion_patin.familia SET activa=false WHERE id=:f").param("f", familia).update();
		var antes = foto();

		conflicto(id, aprobar(0, 0), "FAMILIA_INACTIVA");
		assertThat(foto()).isEqualTo(antes);

		resolver(id, rechazar(0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"));
	}

	@Test
	void unaFechaDeNacimientoInvalidaGuardadaAntesNoSeAprueba(CapturedOutput salida) throws Exception {
		var id = identidad(deportista, "\"fechaNacimiento\":\"2013-05-01\",\"nombre\":\"Otra\"");
		for (String fecha : List.of("0213-05-01", "1899-12-31", "2999-01-01")) {
			proponerFecha(id, fecha);
			var antes = foto();

			resolver(id, aprobar(0, 0)).andExpect(status().isConflict())
					.andExpect(jsonPath("$.codigo").value("FECHA_NACIMIENTO_INVALIDA"))
					.andExpect(jsonPath("$.mensaje").value("La fecha de nacimiento propuesta no es válida: tiene que ser desde 1900 y anterior a hoy."));

			assertThat(foto()).isEqualTo(antes);
			assertThat(salida.getAll()).doesNotContain(fecha);
		}
		// Una revisión vieja sigue informándose como tal.
		conflicto(id, aprobar(1, 0), "EDICION_DESACTUALIZADA");

		resolver(id, "{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"Revisar la fecha.\"}")
				.andExpect(status().isOk());
		mvc.perform(conCsrf(put(RUTA_FAMILIA + "/{id}", id), sesionFamilia()).contentType("application/json")
				.content("{\"identidad\":{\"fechaNacimiento\":\"1900-01-01\"},\"versionEsperada\":\"1\"}")).andExpect(status().isOk());
		resolver(id, aprobar(2, 0)).andExpect(status().isOk()).andExpect(jsonPath("$.camposAplicados[0]").value("fechaNacimiento"));
		assertThat(ficha(deportista).get("fecha_nacimiento")).hasToString("1900-01-01");

		var rechazada = identidad(deportista, "\"fechaNacimiento\":\"2013-05-01\"");
		proponerFecha(rechazada, "0213-05-01");
		resolver(rechazada, rechazar(0)).andExpect(status().isOk());
	}

	/** Pedir otra fecha no resuelve nada si la familia o el vínculo ya no permiten aprobar: ese motivo se informa primero. */
	@Test
	void unaFechaInvalidaNoTapaLosDemasImpedimentos() throws Exception {
		var id = identidad(deportista, "\"fechaNacimiento\":\"2013-05-01\"");
		proponerFecha(id, "0213-05-01");
		conflicto(id, aprobar(0, 7), "EDICION_DESACTUALIZADA");
		jdbc.sql("UPDATE gestion_patin.familia SET activa=false WHERE id=:f").param("f", familia).update();
		conflicto(id, aprobar(0, 0), "FAMILIA_INACTIVA");
		jdbc.sql("UPDATE gestion_patin.familia SET activa=true WHERE id=:f").param("f", familia).update();
		datos.deportista(escuela, DNI_PROPUESTO, "Otra", "Persona");
		jdbc.sql("UPDATE gestion_patin.solicitud_correccion SET dni=:dni WHERE solicitud_id=CAST(:id AS uuid)").param("dni", DNI_PROPUESTO)
				.param("id", id).update();
		var antes = foto();
		conflicto(id, aprobar(0, 0), "DNI_DUPLICADO");
		assertThat(foto()).isEqualTo(antes);
	}

	@Test
	void unaFichaConFechaInvalidaAdmiteCorregirOtrosDatosOLaPropiaFecha() throws Exception {
		jdbc.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento='0213-05-01' WHERE id=:d").param("d", deportista).update();

		resolver(contacto(deportista, "\"partido\":\"Lomas\""), aprobar(0, 0)).andExpect(status().isOk());
		resolver(identidad(deportista, "\"nombre\":\"Otra\""), aprobar(0, 1)).andExpect(status().isOk());
		resolver(identidad(deportista, "\"fechaNacimiento\":\"2013-05-01\""), aprobar(0, 2)).andExpect(status().isOk());

		assertThat(ficha(deportista).get("fecha_nacimiento")).hasToString("2013-05-01");
	}

	@Test
	void unCaracterNuloEnElMotivoSeRechazaSinEscribir() throws Exception {
		var id = identidad(deportista, "\"nombre\":\"Otra\"");
		var antes = foto();

		resolver(id, "{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\","
				+ "\"motivoDetalle\":\"x\\u0000\"}").andExpect(status().isBadRequest());

		assertThat(foto()).isEqualTo(antes);
	}

	@Test
	void observarYRechazarConMotivoYLaFamiliaPuedeReenviar() throws Exception {
		var observada = identidad(deportista, "\"nombre\":\"Otra\"");
		var rechazada = contacto(deportista, "\"partido\":\"Lomas\"");
		var antes = ficha(deportista);
		resolver(observada, "{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\","
				+ "\"motivoDetalle\":\"  Revisar.  \"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("OBSERVADA")).andExpect(jsonPath("$.version").value("1"))
				.andExpect(jsonPath("$.camposAplicados").doesNotHaveJsonPath());
		resolver(rechazada, rechazar(0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"));
		assertThat(ficha(deportista)).isEqualTo(antes);
		detalle(observada).andExpect(jsonPath("$.motivoCodigo").value("DATOS_INCOMPLETOS"))
				.andExpect(jsonPath("$.motivoDetalle").value("Revisar."));
		mvc.perform(get(RUTA_FAMILIA + "/{id}", observada).cookie(sesionFamilia()))
				.andExpect(jsonPath("$.motivoDetalle").value("Revisar."));
		mvc.perform(conCsrf(put(RUTA_FAMILIA + "/{id}", observada), sesionFamilia()).contentType("application/json")
				.content("{\"identidad\":{\"nombre\":\"Nueva\"},\"versionEsperada\":\"1\"}")).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("PENDIENTE"));
		resolver(observada, aprobar(2, 0)).andExpect(status().isOk());
		assertThat(ficha(deportista)).containsEntry("nombre", "Nueva");
	}

	@Test
	void cuerpoCerradoConfirmacionYAccionesAjenas(CapturedOutput salida) throws Exception {
		var id = identidad(deportista, "\"nombre\":\"Otra\"");
		var antes = foto();
		for (String falta : List.of(
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\"}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":false}",
				"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\"}")) {
			resolver(id, falta).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION"))
					.andExpect(jsonPath("$.detalles[0].campo").value("confirmado"));
		}
		resolver(id, "{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"confirmado\":true}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0].campo").value("versionDeportistaEsperada"));
		for (String invalido : List.of(
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\"}",
				"{\"accion\":\"OBSERVAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"x\",\"confirmado\":true}",
				"{\"accion\":\"RECHAZAR\",\"versionEsperada\":\"0\",\"motivoCodigo\":\"CONTACTE_AL_CLUB\",\"motivoDetalle\":\"x\",\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":\"true\"}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":0,\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":0,\"versionDeportistaEsperada\":\"0\",\"confirmado\":true}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":true,\"dni\":\"41999009\"}",
				"{\"accion\":\"APROBAR\",\"versionEsperada\":\"0\",\"versionDeportistaEsperada\":\"0\",\"confirmado\":true,\"deportistaId\":null}",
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
		var id = identidad(deportista, "\"nombre\":\"Otra\"");
		var antes = foto();
		var otra = new Cookie("BP_SESION", tokens.emitir(adminAjeno, Rol.ADMIN, ajena, null, 0));
		for (var cookie : List.of(otra, sesion())) {
			var buscado = cookie == otra ? id : UUID.randomUUID().toString();
			mvc.perform(get(RUTA + "/{id}", buscado).cookie(cookie)).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
			for (String orden : List.of(aprobar(0, 0), rechazar(0))) {
				mvc.perform(conCsrf(post(RUTA + "/{id}/resolucion", buscado), cookie).contentType("application/json")
						.content(orden)).andExpect(status().isNotFound())
						.andExpect(jsonPath("$.codigo").value("SOLICITUD_NO_ENCONTRADA"));
			}
		}
		mvc.perform(get(RUTA).param("tipo", IDENTIDAD).cookie(otra)).andExpect(jsonPath("$.totalElementos").value(0));

		mvc.perform(get(RUTA).param("tipo", IDENTIDAD)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA + "/{id}", id)).andExpect(status().isUnauthorized());
		mvc.perform(get(RUTA).param("tipo", IDENTIDAD).cookie(sesionFamilia())).andExpect(status().isForbidden());
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesionFamilia())).andExpect(status().isForbidden());
		mvc.perform(conCsrf(post(RUTA + "/{id}/resolucion", id), sesionFamilia()).contentType("application/json")
				.content(aprobar(0, 0))).andExpect(status().isForbidden());
		mvc.perform(post(RUTA + "/{id}/resolucion", id).cookie(sesion()).contentType("application/json")
				.content(aprobar(0, 0))).andExpect(status().isForbidden());
		assertThat(foto()).isEqualTo(antes);
	}

	@Test
	void sinConcesionDeResolucionNoHayEfectos() throws Exception {
		var id = identidad(deportista, "\"nombre\":\"Otra\"");
		var antes = foto();
		jdbc.sql("""
				REVOKE EXECUTE ON FUNCTION gestion_patin.c5_resolver_solicitud_admin(uuid,uuid,uuid,bigint,bigint,text,text,text)
				FROM banfield_resolucion_admin
				""").update();
		resolver(id, aprobar(0, 0)).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
		assertThat(foto()).isEqualTo(antes);
	}

	private UUID vinculado(String dni, String nombre, String apellido) {
		var d = datos.deportista(escuela, dni, nombre, apellido);
		datos.vinculo(escuela, familia, d, "ACTIVO", true, admin);
		return d;
	}

	private String identidad(UUID d, String campos) throws Exception {
		return crear("{\"deportistaId\":\"" + d + "\",\"tipo\":\"" + IDENTIDAD + "\",\"identidad\":{" + campos + "}}");
	}

	private String contacto(UUID d, String campos) throws Exception {
		return crear("{\"deportistaId\":\"" + d + "\",\"tipo\":\"" + CONTACTO + "\",\"contacto\":{" + campos + "}}");
	}

	private String crear(String json) throws Exception {
		var r = mvc.perform(conCsrf(post(RUTA_FAMILIA), sesionFamilia()).header("Idempotency-Key", UUID.randomUUID())
				.contentType("application/json").content(json)).andExpect(status().isCreated()).andReturn();
		return JsonPath.read(cuerpo(r), "$.id");
	}

	private UUID documento(String tipo) {
		var id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO gestion_patin.documento (id,escuela_id,deportista_id,tipo,nombre_original,storage_key,mime_type,
				    tamanio_bytes,estado,cargado_por,revisado_por,revisado_en)
				VALUES (:id,:e,:d,:t,'sintetico.pdf',:k,'application/pdf',1,'APROBADO',:u,:a,now())
				""").param("id", id).param("e", escuela).param("d", deportista).param("t", tipo).param("k", id.toString())
				.param("u", cuenta).param("a", admin).update();
		return id;
	}

	private String estadoDocumento(UUID id) {
		return jdbc.sql("SELECT estado || ':' || (revisado_por IS NULL)::text || ':' || version FROM gestion_patin.documento WHERE id=:id")
				.param("id", id).query(String.class).single();
	}

	private Map<String, Object> ficha(UUID d) {
		return jdbc.sql("SELECT * FROM gestion_patin.deportista WHERE id=:d").param("d", d).query().singleRow();
	}

	private List<String> acciones() {
		return jdbc.sql("SELECT accion FROM gestion_patin.auditoria WHERE escuela_id=:e").param("e", escuela)
				.query(String.class).list();
	}

	/** Como quedó guardada antes de que el envío exigiera una fecha posible. */
	private void proponerFecha(String id, String fecha) {
		assertThat(jdbc.sql("UPDATE gestion_patin.solicitud_correccion SET fecha_nacimiento=CAST(:f AS date) WHERE solicitud_id=CAST(:id AS uuid)")
				.param("f", fecha).param("id", id).update()).isOne();
	}

	private String auditoria() {
		return String.join("\n", jdbc.sql("SELECT detalle::text FROM gestion_patin.auditoria WHERE escuela_id=:e")
				.param("e", escuela).query(String.class).list());
	}

	private String foto() {
		var texto = new StringBuilder();
		for (String tabla : List.of("deportista", "documento", "solicitud_familiar", "solicitud_correccion", "auditoria")) {
			texto.append(jdbc.sql("SELECT coalesce(string_agg(row_to_json(t)::text, E'\\n' ORDER BY row_to_json(t)::text), '') "
					+ "FROM gestion_patin." + tabla + " t WHERE t.escuela_id=:e").param("e", escuela).query(String.class)
					.single()).append('\n');
		}
		return texto.toString();
	}

	private static String aprobar(int version, int versionDeportista) {
		return "{\"accion\":\"APROBAR\",\"versionEsperada\":\"" + version + "\",\"versionDeportistaEsperada\":\""
				+ versionDeportista + "\",\"confirmado\":true}";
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
