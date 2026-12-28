package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;
import javax.sql.DataSource;

@Tag("db")
@SpringBootTest(properties = {"banfield.autoservicio.solicitudes.habilitado=true",
		"banfield.autoservicio.solicitudes.tope-abiertas=2", "banfield.documentos.carga.habilitada=true",
		"banfield.autoservicio.solicitudes.tope-claves-protegidas=4",
		"banfield.autoservicio.solicitudes.clave-resolucion=" + RolResolucionPrueba.CLAVE,
		"spring.datasource.hikari.maximum-pool-size=6", "banfield.vinculos.lock-timeout=PT8S"})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "e2e"})
@Import(SesionVigenteHttpDbTest.Soporte.class)
class SolicitudesFamiliaHttpDbTest extends BaseDbTest {

	static final String RUTA = "/api/familia/solicitudes/deportistas";
	static final String DNI = "20599001";
	@Autowired MockMvc mvc;
	@Autowired ServicioTokens tokens;
	@Autowired DataSource fuente;
	@jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;
	@MockitoSpyBean com.banfieldpatin.backend.deportistas.DeportistaAdminService deportistas;
	@MockitoSpyBean JdbcClient jdbc;
	@MockitoSpyBean AuditoriaService auditoria;
	@MockitoBean AlmacenDocumentos almacen;
	private DatosDb datos;
	private Actor propia;
	private Actor ajena;
	private Actor otraEscuela;

	private record Actor(UUID escuela, UUID familia, UUID usuario) { }

	@BeforeEach
	void preparar() throws Exception {
		try (var c = fuente.getConnection()) {
			RolResolucionPrueba.crear(c);
			RolResolucionPrueba.conceder(c);
		}
		datos = new DatosDb(jdbc);
		var escuela = datos.escuela("solicitudes-" + UUID.randomUUID());
		propia = actor(escuela);
		ajena = actor(escuela);
		otraEscuela = actor(datos.escuela("solicitudes-" + UUID.randomUUID()));
	}

	@AfterEach
	void limpiar() {
		for (UUID e : List.of(propia.escuela(), otraEscuela.escuela())) {
			for (String t : List.of("solicitud_correccion_clave", "solicitud_correccion", "solicitud_idempotencia", "solicitud_deportista", "solicitud_familiar")) {
				if (jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", "gestion_patin." + t).query(Boolean.class).single()) {
					jdbc.sql("DELETE FROM gestion_patin." + t + " WHERE escuela_id=:e").param("e", e).update();
				}
			}
			datos.limpiarEscuela(e);
		}
	}

	private static final String RUTA_ADMIN = "/api/admin/solicitudes-familiares";

	@Test
	void bandejaAdminPaginaYFiltraSinExponerDatosDeclarados() throws Exception {
		String propiaId = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		alta(ajena, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		alta(otraEscuela, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		var admin = sesionAdmin(propia.escuela());
		mvc.perform(get(RUTA_ADMIN).param("size", "1").cookie(admin))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.contenido.length()").value(1)).andExpect(jsonPath("$.totalElementos").value(2))
				.andExpect(jsonPath("$.pendientes").value(2)).andExpect(jsonPath("$.contenido[0].dni").doesNotHaveJsonPath());
		mvc.perform(get(RUTA_ADMIN).param("familiaId", propia.familia().toString()).param("estado", "PENDIENTE")
				.param("tipo", "ALTA_DEPORTISTA").cookie(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.contenido[0].id").value(propiaId))
				.andExpect(jsonPath("$.contenido[0].version").value("0")).andExpect(jsonPath("$.totalElementos").value(1));
		mvc.perform(get(RUTA_ADMIN).param("familiaId", otraEscuela.familia().toString()).cookie(admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(0));
		mvc.perform(get(RUTA_ADMIN).param("estado", "DESCONOCIDO").cookie(admin)).andExpect(status().isBadRequest());
	}

	/** Only incorporation is on here: a stored correction stays out of the unified inbox and of the counter. */
	@Test
	void bandejaTodasMuestraSoloModulosHabilitadosYCoincideConElContador() throws Exception {
		String propiaId = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		alta(otraEscuela, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		var admin = sesionAdmin(propia.escuela());
		var adminId = datos.admin(propia.escuela(), UUID.randomUUID() + "@c3.invalid", true);
		var deportista = datos.deportista(propia.escuela(), "32111222", "Persona", "Sintética");
		datos.vinculo(propia.escuela(), propia.familia(), deportista, "ACTIVO", true, adminId);
		jdbc.sql("""
				SELECT id FROM gestion_patin.c5_crear_solicitud(:e,:f,:u,:d,'CORRECCION_CONTACTO','{}'::jsonb,
				    :k,repeat('a',64),5,100,30)
				""").param("e", propia.escuela()).param("f", propia.familia()).param("u", propia.usuario())
				.param("d", deportista).param("k", UUID.randomUUID()).query(UUID.class).single();

		mvc.perform(get(RUTA_ADMIN).param("tipo", "TODAS").param("estado", "PENDIENTE").cookie(admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.totalElementos").value(1))
				.andExpect(jsonPath("$.pendientes").value(1)).andExpect(jsonPath("$.contenido[0].id").value(propiaId))
				.andExpect(jsonPath("$.contenido[0].tipo").value("ALTA_DEPORTISTA"));
		mvc.perform(get("/api/admin/inicio").cookie(admin))
				.andExpect(jsonPath("$.solicitudesFamiliaresPendientes").value(1));
	}

	@Test
	void inicioCuentaSoloLasSolicitudesPendientesDeSuEscuela() throws Exception {
		var id = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		alta(ajena, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		alta(otraEscuela, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		var admin = sesionAdmin(propia.escuela());
		var adminAjeno = sesionAdmin(otraEscuela.escuela());

		mvc.perform(get("/api/admin/inicio").cookie(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.solicitudesFamiliaresPendientes").value(2));
		mvc.perform(get("/api/admin/inicio").cookie(adminAjeno)).andExpect(status().isOk())
				.andExpect(jsonPath("$.solicitudesFamiliaresPendientes").value(1));

		// Observed: it waits for the family, not for the club.
		vincular(admin, id, "OBSERVAR", ",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"Revisar el nombre declarado.\"").andExpect(status().isOk());

		mvc.perform(get("/api/admin/inicio").cookie(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.solicitudesFamiliaresPendientes").value(1));
	}

	@Test
	void detalleAdminCalculaCoincidenciaPorDniSinCruzarEscuelas() throws Exception {
		var id = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		var idAjena = idDe(alta(ajena, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		alta(otraEscuela, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		datos.deportista(otraEscuela.escuela(), DNI, "Fuera", "Sintético");
		var admin = sesionAdmin(propia.escuela());
		mvc.perform(get(RUTA_ADMIN + "/{id}", id).cookie(admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.coincidencia").doesNotExist());
		var coincidencia = datos.deportista(propia.escuela(), DNI, "Coincide", "Sintético", false);
		mvc.perform(get(RUTA_ADMIN + "/{id}", id).cookie(admin))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.datosDeclarados.dni").value(DNI))
				.andExpect(jsonPath("$.coincidencia.deportistaId").value(coincidencia.toString()))
				.andExpect(jsonPath("$.coincidencia.activo").value(false))
				.andExpect(jsonPath("$.otrasSolicitudesAbiertas.length()").value(1))
				.andExpect(jsonPath("$.otrasSolicitudesAbiertas[0].id").value(idAjena));
		datos.reactivarDeportista(coincidencia);
		var autorizador = datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true);
		datos.vinculo(propia.escuela(), propia.familia(), coincidencia, "REVOCADO", false, autorizador);
		datos.vinculo(propia.escuela(), ajena.familia(), coincidencia, "ACTIVO", true, autorizador);
		mvc.perform(get(RUTA_ADMIN + "/{id}", id).cookie(admin))
				.andExpect(status().isOk()).andExpect(jsonPath("$.coincidencia.activo").value(true))
				.andExpect(jsonPath("$.coincidencia.estadoVinculoPropio").value("REVOCADO"))
				.andExpect(jsonPath("$.coincidencia.otrasFamiliasVinculadas.length()").value(1))
				.andExpect(jsonPath("$.coincidencia.otrasFamiliasVinculadas[0]").value(ajena.familia().toString()));
		var adminAjeno = sesionAdmin(otraEscuela.escuela());
		var ajeno = mvc.perform(get(RUTA_ADMIN + "/{id}", id).cookie(adminAjeno)).andExpect(status().isNotFound()).andReturn();
		var falta = mvc.perform(get(RUTA_ADMIN + "/{id}", UUID.randomUUID()).cookie(adminAjeno))
				.andExpect(status().isNotFound()).andReturn();
		assertThat(ajeno.getResponse().getContentAsString()).isEqualTo(falta.getResponse().getContentAsString());
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.coincidencia").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.otrasSolicitudesAbiertas").doesNotHaveJsonPath());
	}

	@Test
	void lecturasAdministrativasRequierenSesionAdminCompleta() throws Exception {
		var adminId = datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true);
		var pendiente = new Cookie("BP_SESION", tokens.emitirMfaPendiente(adminId, propia.escuela()));
		for (String ruta : List.of(RUTA_ADMIN, RUTA_ADMIN + "/" + UUID.randomUUID())) {
			mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
			mvc.perform(get(ruta).cookie(sesion(propia))).andExpect(status().isForbidden());
			mvc.perform(get(ruta).cookie(pendiente)).andExpect(status().isForbidden());
		}
	}

	@Test
	void crearYVincularRetiraElDetalleYConservaReplayProtegido() throws Exception {
		var clave = UUID.randomUUID();
		String id = solicitud(propia, DNI, clave);
		var admin = sesionAdmin(propia.escuela());
		var probada = new java.util.concurrent.atomic.AtomicBoolean();
		org.mockito.Mockito.doAnswer(invocacion -> {
			String consulta = "SELECT session_user || ':' || pg_backend_pid() || ':' || txid_current()";
			var jpa = (String) em.createNativeQuery(consulta).getSingleResult();
			var jdbcId = jdbc.sql(consulta).query(String.class).single();
			assertThat(jdbcId).startsWith(RolResolucionPrueba.ROL + ":").isEqualTo(jpa);
			probada.set(true);
			return invocacion.callRealMethod();
		}).when(deportistas).crear(any(), any(), any());
		vincular(admin, id, "CREAR_Y_VINCULAR", "").andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.version").value("1")).andExpect(jsonPath("$.vinculoId").isString());
		assertThat(probada).isTrue();
		assertThat(eventosResolucion(id)).isOne();
		var atleta = atletaDni(propia, DNI);
		mvc.perform(get("/api/familia/deportistas/{id}/ficha", atleta).cookie(sesion(propia))).andExpect(status().isOk());
		mvc.perform(get("/api/familia/deportistas/{id}/ficha", atleta).cookie(sesion(ajena))).andExpect(status().isNotFound());
		assertThat(campoVinculo(propia, atletaDni(propia, DNI), "es_principal")).isEqualTo("true");
		assertThat(estado(id)).isEqualTo("APROBADA");
		assertThat(tieneDetalle(id)).isFalse();
		alta(propia, DNI, clave).andExpect(status().isCreated()).andExpect(header().string("Location", RUTA + "/" + id))
				.andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.estado").value("PENDIENTE"));
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.dniEnmascarado").doesNotExist());
		vincular(admin, id, "CREAR_Y_VINCULAR", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("EDICION_DESACTUALIZADA"));
	}

	@Test
	void unAltaGuardadaConFechaInvalidaNoSeCreaYExplicaElMotivo() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		assertThat(jdbc.sql("UPDATE gestion_patin.solicitud_deportista SET fecha_nacimiento='0213-05-01' WHERE solicitud_id=CAST(:id AS uuid)")
				.param("id", id).update()).isOne();

		vincular(sesionAdmin(propia.escuela()), id, "CREAR_Y_VINCULAR", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("FECHA_NACIMIENTO_INVALIDA"));

		assertThat(estado(id)).isEqualTo("PENDIENTE");
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.deportista WHERE escuela_id=:e").param("e", propia.escuela())
				.query(Integer.class).single()).isZero();
	}

	@Test
	void vincularExigeDniExactoActivoNoSobrescribeYConservaPrincipalPrevio() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		var admin = sesionAdmin(propia.escuela());
		var distinto = datos.deportista(propia.escuela(), "20599009", "Distinto", "Sintético");
		var exactoAjeno = datos.deportista(otraEscuela.escuela(), DNI, "Ajeno", "Sintético");
		var exacto = datos.deportista(propia.escuela(), DNI, "Persistido", "Sintético", false);
		for (UUID d : List.of(distinto, exactoAjeno, exacto)) {
			vincular(admin, id, "VINCULAR_EXISTENTE", conDeportista(d)).andExpect(status().isConflict());
			assertThat(estado(id)).isEqualTo("PENDIENTE");
			assertThat(tieneDetalle(id)).isTrue();
		}
		datos.reactivarDeportista(exacto);
		datos.vinculo(propia.escuela(), ajena.familia(), exacto, "ACTIVO", true,
				datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true));
		vincular(admin, id, "VINCULAR_EXISTENTE", conDeportista(exacto)).andExpect(status().isOk());
		assertThat(campoVinculo(propia, exacto, "es_principal")).isEqualTo("false");
		assertThat(campoVinculo(ajena, exacto, "es_principal")).isEqualTo("true");
		assertThat(jdbc.sql("SELECT nombre FROM gestion_patin.deportista WHERE id=:id").param("id", exacto)
				.query(String.class).single()).isEqualTo("Persistido");
	}

	@Test
	void noRectificaVinculoActivoNiReactivaInactivoPorImplicacion() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		var admin = sesionAdmin(propia.escuela());
		var exacto = datos.deportista(propia.escuela(), DNI, "Existente", "Sintético");
		var previo = datos.vinculo(propia.escuela(), propia.familia(), exacto, "REVOCADO", false, null);
		vincular(admin, id, "VINCULAR_EXISTENTE", conDeportista(exacto)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("VINCULO_PROPIO_INACTIVO"));
		assertThat(estado(id)).isEqualTo("PENDIENTE");
		assertThat(campoVinculo(propia, exacto, "estado")).isEqualTo("REVOCADO");
		// El mecanismo deliberado vigente reactiva la misma fila.
		mvc.perform(csrfAdmin(post("/api/admin/familias/{id}/deportistas", propia.familia()), admin)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"deportistas":[{"deportistaId":"%s","versionEsperada":"0"}]}
						""".formatted(exacto))).andExpect(status().isOk());
		String reactivado = campoVinculo(propia, exacto, "autorizado_en");
		vincular(admin, id, "VINCULAR_EXISTENTE", conDeportista(exacto)).andExpect(status().isOk())
				.andExpect(jsonPath("$.vinculoId").value(previo.toString()));
		assertThat(campoVinculo(propia, exacto, "es_principal")).isEqualTo("true");
		assertThat(campoVinculo(propia, exacto, "autorizado_en")).isEqualTo(reactivado);
	}

	@Test
	void nuevoVinculoSinPrincipalLoAsumePeroUnoActivoSinPrincipalNoSePromueve() throws Exception {
		var admin = sesionAdmin(propia.escuela());
		String dniOtro = "20599004";
		var sinPrincipal = datos.deportista(propia.escuela(), DNI, "Existente", "Sintético");
		var propio = datos.deportista(propia.escuela(), dniOtro, "Propio", "Sintético");
		var autorizador = datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true);
		datos.vinculo(propia.escuela(), ajena.familia(), sinPrincipal, "ACTIVO", false, autorizador);
		datos.vinculo(propia.escuela(), propia.familia(), propio, "ACTIVO", false, autorizador);
		vincular(admin, solicitud(propia, DNI, UUID.randomUUID()), "VINCULAR_EXISTENTE", conDeportista(sinPrincipal))
				.andExpect(status().isOk());
		vincular(admin, solicitud(propia, dniOtro, UUID.randomUUID()), "VINCULAR_EXISTENTE", conDeportista(propio))
				.andExpect(status().isOk());
		assertThat(campoVinculo(propia, sinPrincipal, "es_principal")).isEqualTo("true");
		assertThat(campoVinculo(ajena, sinPrincipal, "es_principal")).isEqualTo("false");
		assertThat(campoVinculo(propia, propio, "es_principal")).isEqualTo("false");
	}

	@Test
	void observarYRechazarValidanCatalogoYNoCompletanDatosReservados() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		String otro = solicitud(ajena, DNI, UUID.randomUUID());
		var admin = sesionAdmin(propia.escuela());
		var atleta = datos.deportista(propia.escuela(), DNI, "Reservado", "Sintético");
		for (String campos : List.of(",\"motivoCodigo\":\"DESCONOCIDO\",\"motivoDetalle\":\"Datos\"",
				",\"motivoCodigo\":\"DATOS_INCOMPLETOS\"", ",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"   \"",
				",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"" + "a".repeat(501) + "\"")) {
			vincular(admin, id, "OBSERVAR", campos).andExpect(status().isBadRequest());
		}
		assertThat(estado(id)).isEqualTo("PENDIENTE");
		String valido = ",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"Revisar el nombre declarado.\"";
		vincular(admin, id, "OBSERVAR", valido).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("OBSERVADA"));
		var observado = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.motivoDetalle").value("Revisar el nombre declarado.")).andReturn();
		assertThat(observado.getResponse().getContentAsString()).doesNotContain("Reservado", atleta.toString(), otro);
		vincular(admin, otro, "RECHAZAR", valido).andExpect(status().isBadRequest());
		vincular(admin, otro, "RECHAZAR", ",\"motivoCodigo\":\"NO_PUDIMOS_VERIFICAR\"").andExpect(status().isOk());
		mvc.perform(get(RUTA + "/{id}", otro).cookie(sesion(ajena))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("RECHAZADA"))
				.andExpect(jsonPath("$.motivoCodigo").value("NO_PUDIMOS_VERIFICAR"))
				.andExpect(jsonPath("$.motivoDetalle").doesNotExist());
		assertThat(tieneDetalle(otro)).isTrue();
		assertThat(eventosResolucion(id)).isOne();
		assertThat(eventosResolucion(otro)).isOne();
		assertThat(jdbc.sql("""
				SELECT detalle::text FROM gestion_patin.auditoria
				WHERE accion='SOLICITUD_DEPORTISTA_OBSERVADA' AND recurso_id=:id
				""").param("id", UUID.fromString(id)).query(String.class).single()).doesNotContain("Revisar", DNI, "Reservado");
	}

	@Test
	void resolverRequiereAdminConMfaCsrfYMismaEscuela() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		var adminId = datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true);
		var pendiente = new Cookie("BP_SESION", tokens.emitirMfaPendiente(adminId, propia.escuela()));
		mvc.perform(post(RUTA_ADMIN + "/{id}/resolucion", id).cookie(sesionAdmin(propia.escuela()))
				.contentType(MediaType.APPLICATION_JSON).content(resolucion("CREAR_Y_VINCULAR", "")))
				.andExpect(status().isForbidden());
		vincular(pendiente, id, "CREAR_Y_VINCULAR", "").andExpect(status().isForbidden());
		vincular(sesion(propia), id, "CREAR_Y_VINCULAR", "").andExpect(status().isForbidden());
		vincular(sesionAdmin(otraEscuela.escuela()), id, "CREAR_Y_VINCULAR", "").andExpect(status().isNotFound());
		// Leer el objetivo exacto del intento con el ADMIN autorizado en la escuela propietaria.
		mvc.perform(get(RUTA_ADMIN + "/{id}", id).cookie(sesionAdmin(propia.escuela())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.solicitud.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.solicitud.version").value("0"));
		assertThat(eventosResolucion(id)).isZero();
		assertThat(estado(id)).isEqualTo("PENDIENTE");
		assertThat(tieneDetalle(id)).isTrue();
	}

	@Test
	void revierteCreacionVinculoYResolucionCuandoFallaAuditoriaFinal() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		jdbc.sql("ALTER TABLE gestion_patin.auditoria ADD CONSTRAINT ck_r1_fallo_auditoria"
				+ " CHECK (recurso_id <> '" + UUID.fromString(id) + "'::uuid) NOT VALID").update();
		try {
			vincular(sesionAdmin(propia.escuela()), id, "CREAR_Y_VINCULAR", "").andExpect(status().isInternalServerError());
		} finally {
			jdbc.sql("ALTER TABLE gestion_patin.auditoria DROP CONSTRAINT ck_r1_fallo_auditoria").update();
		}
		assertThat(estado(id)).isEqualTo("PENDIENTE");
		assertThat(tieneDetalle(id)).isTrue();
		assertThat(version(id)).isZero();
		assertThat(atletaDni(propia, DNI)).isNull();
		assertThat(eventosResolucion(id)).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e"
				+ " AND accion IN ('DEPORTISTA_CREADO','VINCULO_ACTIVADO')").param("e", propia.escuela())
				.query(Long.class).single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.familia_deportista WHERE familia_id=:f")
				.param("f", propia.familia()).query(Long.class).single()).isZero();
	}

	@Test
	void revierteDeportistaCuandoFallaPersistenciaDelVinculo() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		jdbc.sql("ALTER TABLE gestion_patin.familia_deportista ADD CONSTRAINT ck_c3b_sonda_vinculo"
				+ " CHECK (familia_id <> '" + propia.familia() + "'::uuid) NOT VALID").update();
		try {
			vincular(sesionAdmin(propia.escuela()), id, "CREAR_Y_VINCULAR", "").andExpect(status().isInternalServerError());
			assertThat(estado(id)).isEqualTo("PENDIENTE");
			assertThat(version(id)).isZero();
			assertThat(tieneDetalle(id)).isTrue();
			assertThat(atletaDni(propia, DNI)).isNull();
		} finally {
			jdbc.sql("ALTER TABLE gestion_patin.familia_deportista DROP CONSTRAINT ck_c3b_sonda_vinculo").update();
		}
	}

	@Test
	void dosResolucionesYEdicionOCancelacionNoPuedenGanarLaMismaRevision() throws Exception {
		var admin = sesionAdmin(propia.escuela());
		String primero = solicitud(propia, DNI, UUID.randomUUID());
		var r = competir(
				() -> vincular(admin, primero, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus(),
				() -> vincular(admin, primero, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus());
		assertThat(r).containsExactlyInAnyOrder(200, 409);
		String siguiente = solicitud(propia, "20599003", UUID.randomUUID());
		assertThat(competir(
				() -> actualizar(siguiente, "20599004", 0).andReturn().getResponse().getStatus(),
				() -> vincular(admin, siguiente, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus()))
				.containsExactlyInAnyOrder(200, 409);
		assertThat(version(siguiente)).isEqualTo(1);
		String ultimo = solicitud(propia, "20599005", UUID.randomUUID());
		var resultados = competir(
				() -> mvc.perform(csrf(delete(RUTA + "/{id}", ultimo).param("versionEsperada", "0"), propia))
						.andReturn().getResponse().getStatus(),
				() -> vincular(admin, ultimo, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus());
		assertThat(resultados).contains(409).hasSize(2);
		assertThat(resultados.stream().filter(n -> n != 409)).allMatch(n -> n == 200 || n == 204);
		assertThat(version(ultimo)).isEqualTo(1);
	}

	@Test
	void dosAdministradoresCreanElMismoDniSoloUnoCierraSuSolicitud() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		String otro = solicitud(ajena, DNI, UUID.randomUUID());
		var admin1 = sesionAdmin(propia.escuela());
		var admin2 = sesionAdmin(ajena.escuela());
		try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var bd = fuente.getConnection()) {
			bd.setAutoCommit(false);
			try (var stmt = bd.createStatement()) {
				stmt.execute("LOCK TABLE gestion_patin.deportista IN SHARE MODE");
			}
			var a = pool.submit(() -> vincular(admin1, id, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus());
			var b = pool.submit(() -> vincular(admin2, otro, "CREAR_Y_VINCULAR", "").andReturn().getResponse().getStatus());
			try {
				assertThat(esperarBloqueadas("%insert into%deportista%", 2)).isEqualTo(2);
			} finally {
				bd.commit();
			}
			assertThat(List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
		}
		assertThat(List.of(estado(id), estado(otro))).containsExactlyInAnyOrder("APROBADA", "PENDIENTE");
		assertThat(atletaDni(propia, DNI)).isNotNull();
		assertThat(List.of(tieneDetalle(id), tieneDetalle(otro))).containsExactlyInAnyOrder(false, true);
	}

	@Test
	void resolucionEnEsperaDelDeportistaPermiteElKeyShareDeUnVinculoOrdinario() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		UUID atleta = datos.deportista(propia.escuela(), DNI, "Existente", "Sintético");
		UUID autorizador = datos.admin(propia.escuela(), UUID.randomUUID() + "@example.invalid", true);
		UUID vinculo = UUID.randomUUID();
		var admin = sesionAdmin(propia.escuela());

		try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var ordinaria = fuente.getConnection()) {
			ordinaria.setAutoCommit(false);
			try (var stmt = ordinaria.prepareStatement(
					"SELECT id FROM gestion_patin.deportista WHERE id=? AND escuela_id=? FOR NO KEY UPDATE")) {
				stmt.setObject(1, atleta);
				stmt.setObject(2, propia.escuela());
				try (var fila = stmt.executeQuery()) {
					assertThat(fila.next()).isTrue();
				}
			}
			var resolucion = pool.submit(() -> vincular(admin, id, "VINCULAR_EXISTENTE", conDeportista(atleta))
					.andReturn());
			try {
				assertThat(esperarBloqueadas("%gestion_patin.deportista%for no key update%", 1)).isOne();
				try (var stmt = ordinaria.createStatement()) {
					stmt.execute("SET LOCAL lock_timeout='2s'");
				}
				// El FK toma KEY SHARE sobre la familia mientras la resolución espera el bloqueo del deportista.
				try (var stmt = ordinaria.prepareStatement("""
						INSERT INTO gestion_patin.familia_deportista
						    (id, escuela_id, familia_id, deportista_id, estado, es_principal, autorizado_por, autorizado_en)
						VALUES (?, ?, ?, ?, 'ACTIVO', true, ?, clock_timestamp())
						""")) {
					stmt.setObject(1, vinculo);
					stmt.setObject(2, propia.escuela());
					stmt.setObject(3, propia.familia());
					stmt.setObject(4, atleta);
					stmt.setObject(5, autorizador);
					assertThat(stmt.executeUpdate()).isOne();
				}
				ordinaria.commit();
			} finally {
				ordinaria.rollback();
			}

			var respuesta = resolucion.get(15, TimeUnit.SECONDS).getResponse();
			assertThat(respuesta.getStatus()).isEqualTo(200);
			assertThat((String) JsonPath.read(respuesta.getContentAsString(), "$.vinculoId"))
					.isEqualTo(vinculo.toString());
			assertThat(estado(id)).isEqualTo("APROBADA");
			assertThat(version(id)).isOne();
			assertThat(campoVinculo(propia, atleta, "autorizado_por")).isEqualTo(autorizador.toString());
			assertThat(campoVinculo(propia, atleta, "es_principal")).isEqualTo("true");
		}
	}

	@Test
	void elListadoDeLaFamiliaNombraAlDeportistaSoloDeSusSolicitudesYSinMasDatos() throws Exception {
		String propiaId = solicitud(propia, DNI, UUID.randomUUID());
		solicitud(ajena, "20599003", UUID.randomUUID());
		var lista = mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(propiaId))
				.andReturn().getResponse().getContentAsString();
		var fila = (java.util.Map<String, Object>) JsonPath.<java.util.Map<String, Object>>read(lista, "$[0]");
		assertThat(fila).containsOnlyKeys("id", "estado", "version", "creadaEn", "actualizadaEn", "nombre", "apellido");
		var detalle = mvc.perform(get(RUTA + "/{id}", propiaId).cookie(sesion(propia))).andReturn().getResponse().getContentAsString();
		assertThat(fila.get("nombre")).isNotNull().isEqualTo(JsonPath.read(detalle, "$.nombre"));
		assertThat(fila.get("apellido")).isNotNull().isEqualTo(JsonPath.read(detalle, "$.apellido"));

		// Resolving it removes the declared data: the row stays, without a name.
		vincular(sesionAdmin(propia.escuela()), propiaId, "CREAR_Y_VINCULAR", "").andExpect(status().isOk());
		mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(propiaId)).andExpect(jsonPath("$[0].nombre").isEmpty())
				.andExpect(jsonPath("$[0].apellido").isEmpty());
	}

	private String solicitud(Actor actor, String dni, UUID clave) throws Exception {
		return idDe(alta(actor, dni, clave).andExpect(status().isCreated()).andReturn());
	}

	private static String conDeportista(UUID id) {
		return ",\"deportistaId\":\"" + id + "\"";
	}

	private static String resolucion(String accion, String campos) {
		return "{\"accion\":\"" + accion + "\",\"versionEsperada\":\"0\"" + campos + "}";
	}

	private org.springframework.test.web.servlet.ResultActions vincular(Cookie admin, String id, String accion,
			String campos) throws Exception {
		return mvc.perform(csrfAdmin(post(RUTA_ADMIN + "/{id}/resolucion", id), admin).contentType(MediaType.APPLICATION_JSON)
				.content(resolucion(accion, campos)));
	}

	private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder csrfAdmin(
			org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder peticion, Cookie admin) throws Exception {
		Cookie csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return peticion.cookie(admin, csrf).header("X-XSRF-TOKEN", csrf.getValue());
	}

	private long eventosResolucion(String id) {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE recurso_tipo='SOLICITUD_FAMILIAR' AND recurso_id=:id")
				.param("id", UUID.fromString(id)).query(Long.class).single();
	}

	@Test
	void loginDedicadoSinPermisoFallaSinFallback() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		jdbc.sql("""
				REVOKE EXECUTE ON FUNCTION
				    gestion_patin.resolver_solicitud_deportista_admin(uuid,uuid,uuid,bigint,text,text,text,uuid)
				    FROM banfield_resolucion_admin
				""").update();
		try {
			vincular(sesionAdmin(propia.escuela()), id, "CREAR_Y_VINCULAR", "")
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
			assertThat(estado(id)).isEqualTo("PENDIENTE");
			assertThat(tieneDetalle(id)).isTrue();
			assertThat(atletaDni(propia, DNI)).isNull();
			assertThat(eventosResolucion(id)).isZero();
		} finally {
			try (var c = fuente.getConnection()) {
				RolResolucionPrueba.conceder(c);
			}
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"familia_deportista", "solicitud_deportista"})
	void loginDedicadoSinLecturaDevuelve503SinEfectos(String tabla) throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		long vinculosAntes = jdbc.sql("SELECT count(*) FROM gestion_patin.familia_deportista")
				.query(Long.class).single();
		jdbc.sql("REVOKE SELECT ON gestion_patin." + tabla + " FROM banfield_resolucion_admin").update();
		try {
			vincular(sesionAdmin(propia.escuela()), id, "OBSERVAR",
					",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"Revise los datos de la solicitud.\"")
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
			assertThat(estado(id)).isEqualTo("PENDIENTE");
			assertThat(jdbc.sql("SELECT version FROM gestion_patin.solicitud_familiar WHERE id=:id")
					.param("id", UUID.fromString(id)).query(Long.class).single()).isZero();
			assertThat(tieneDetalle(id)).isTrue();
			assertThat(atletaDni(propia, DNI)).isNull();
			assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.familia_deportista")
					.query(Long.class).single()).isEqualTo(vinculosAntes);
			assertThat(eventosResolucion(id)).isZero();
		} finally {
			try (var c = fuente.getConnection()) {
				RolResolucionPrueba.conceder(c);
			}
		}
	}

	@Test
	void loginDedicadoConPropiedadAccidentalFallaAntesDeEscribir() throws Exception {
		String id = solicitud(propia, DNI, UUID.randomUUID());
		jdbc.sql("CREATE TABLE gestion_patin.sonda_r1_propietario (n integer)").update();
		try {
			jdbc.sql("ALTER TABLE gestion_patin.sonda_r1_propietario OWNER TO banfield_resolucion_admin").update();
			vincular(sesionAdmin(propia.escuela()), id, "CREAR_Y_VINCULAR", "")
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.codigo").value("CONEXION_RESOLUCION_NO_DISPONIBLE"));
			assertThat(estado(id)).isEqualTo("PENDIENTE");
			assertThat(atletaDni(propia, DNI)).isNull();
			assertThat(eventosResolucion(id)).isZero();
		} finally {
			jdbc.sql("DROP TABLE gestion_patin.sonda_r1_propietario").update();
		}
	}

	private String estado(String id) {
		return jdbc.sql("SELECT estado FROM gestion_patin.solicitud_familiar WHERE id=:id")
				.param("id", UUID.fromString(id)).query(String.class).single();
	}

	private boolean tieneDetalle(String id) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id)")
				.param("id", UUID.fromString(id)).query(Boolean.class).single();
	}

	private UUID atletaDni(Actor actor, String dni) {
		return jdbc.sql("SELECT id FROM gestion_patin.deportista WHERE escuela_id=:e AND dni=:dni")
				.param("e", actor.escuela()).param("dni", dni).query(UUID.class).optional().orElse(null);
	}

	private String campoVinculo(Actor actor, UUID d, String campo) {
		return jdbc.sql("SELECT CAST(" + campo + " AS text) FROM gestion_patin.familia_deportista WHERE familia_id=:f AND deportista_id=:d")
				.param("f", actor.familia()).param("d", d).query(String.class).single();
	}

	private int esperarBloqueadas(String patron, int n) throws InterruptedException {
		int bloqueadas = 0;
		for (int intento = 0; intento < 100 && bloqueadas != n; intento++) {
			bloqueadas = jdbc.sql("""
					SELECT count(*) FROM pg_stat_activity
					WHERE datname=current_database() AND wait_event_type='Lock'
					  AND cardinality(pg_blocking_pids(pid)) > 0 AND query ILIKE :patron
					""").param("patron", patron).query(Integer.class).single();
			if (bloqueadas != n) Thread.sleep(40);
		}
		return bloqueadas;
	}

	private Cookie sesionAdmin(UUID escuela) {
		return new Cookie("BP_SESION", tokens.emitir(datos.admin(escuela, UUID.randomUUID() + "@example.invalid", true),
				Rol.ADMIN, escuela, null, 0));
	}

	@Test
	void altaEsUniformeConDniExistenteOInexistenteYNoConcedeAcceso() throws Exception {
		var atleta = datos.deportista(propia.escuela(), DNI, "Atleta", "Sintético");
		var con = altaMedida(propia, DNI);
		var sin = altaMedida(propia, "20599002");
		assertThat(con).isEqualTo(sin);
		assertThat(con).isNotEmpty().noneMatch(sql -> sql.matches("(?s).*gestion_patin\\.deportista\\b.*"));

		mvc.perform(get("/api/familia/deportistas/{id}/ficha", atleta).cookie(sesion(propia))).andExpect(status().isNotFound());
		var archivo = new org.springframework.mock.web.MockMultipartFile("archivo", "sintetico.pdf", "application/pdf", new byte[]{1});
		mvc.perform(csrf(multipart("/api/familia/deportistas/{id}/documentos", atleta).file(archivo)
				.param("tipo", "DNI_DEPORTISTA_FRENTE").header("Idempotency-Key", UUID.randomUUID().toString()), propia))
				.andExpect(status().isNotFound());
		org.mockito.Mockito.verifyNoInteractions(almacen);
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.familia_deportista WHERE familia_id=:f")
				.param("f", propia.familia()).query(Long.class).single()).isZero();
	}

	@Test
	void lasSolicitudesAjenasYLasInexistentesSonIndistinguibles() throws Exception {
		var id = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		for (Actor actor : List.of(ajena, otraEscuela)) {
			var existe = mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(actor))).andExpect(status().isNotFound()).andReturn();
			var noExiste = mvc.perform(get(RUTA + "/{id}", UUID.randomUUID()).cookie(sesion(actor)))
					.andExpect(status().isNotFound()).andReturn();
			assertThat(existe.getResponse().getContentAsString()).isEqualTo(noExiste.getResponse().getContentAsString());
			mvc.perform(csrf(put(RUTA + "/{id}", id), actor).contentType(MediaType.APPLICATION_JSON)
					.content(correccion(DNI, 0))).andExpect(status().isNotFound());
			mvc.perform(csrf(delete(RUTA + "/{id}", id).param("versionEsperada", "0"), actor)).andExpect(status().isNotFound());
			alta(actor, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(
					org.hamcrest.Matchers.not(id)));
		}
		mvc.perform(get(RUTA).cookie(sesion(propia))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void resuelveReenviosAntesDeLaCuotaYReproduceElEstadoOriginal() throws Exception {
		var k1 = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, k1).andExpect(status().isCreated()).andReturn());
		alta(propia, "20599002", UUID.randomUUID()).andExpect(status().isCreated());
		vincular(sesionAdmin(propia.escuela()), id, "OBSERVAR",
				",\"motivoCodigo\":\"DATOS_INCOMPLETOS\",\"motivoDetalle\":\"Revisar el nombre.\"").andExpect(status().isOk());

		alta(propia, "20599003", UUID.randomUUID()).andExpect(status().isConflict());
		alta(propia, "20599002", k1).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		alta(propia, DNI, k1).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"));
		var k2 = UUID.randomUUID();
		alta(propia, DNI, k2).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.estado").value("OBSERVADA"));
		mvc.perform(get(RUTA + "/{id}", id).cookie(sesion(propia))).andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value("1")).andExpect(jsonPath("$.dniEnmascarado").exists())
				.andExpect(jsonPath("$.dni").doesNotExist());
		mvc.perform(csrf(delete(RUTA + "/{id}", id).param("versionEsperada", "1"), propia)).andExpect(status().isNoContent());
		jdbc.sql("DELETE FROM gestion_patin.solicitud_deportista WHERE solicitud_id=:id").param("id", UUID.fromString(id)).update();
		alta(propia, DNI, k2).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.estado").value("OBSERVADA"));
		alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated());
	}

	@Test
	void unaCorreccionCompetitivaNoReescribeLaVersionYaActualizada() throws Exception {
		var id = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		var otros = idDe(alta(propia, "20599002", UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		actualizar(id, "20599002", 0).andExpect(status().isConflict());
		assertThat(version(id)).isZero();
		var resultados = competir(() -> actualizar(id, "20599003", 0).andReturn().getResponse().getStatus(),
				() -> actualizar(id, "20599004", 0).andReturn().getResponse().getStatus());
		assertThat(resultados).containsExactlyInAnyOrder(200, 409);
		assertThat(version(id)).isEqualTo(1);
		assertThat(version(otros)).isZero();
	}

	@Test
	void dosEnviosIdempotentesConcurrentesProducenUnaSolaSolicitud() throws Exception {
		var clave = UUID.randomUUID();
		var resultados = competir(() -> idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn()),
				() -> idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn()));
		assertThat(resultados.get(0)).isEqualTo(resultados.get(1));
		assertThat(cantidad()).isEqualTo(1);
	}

	@Test
	void dosAltasConcurrentesNoSuperanLaUltimaPlaza() throws Exception {
		alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated());
		var resultados = competir(() -> alta(propia, "20599002", UUID.randomUUID()).andReturn().getResponse().getStatus(),
				() -> alta(propia, "20599003", UUID.randomUUID()).andReturn().getResponse().getStatus());
		assertThat(resultados).containsExactlyInAnyOrder(201, 409);
		assertThat(cantidad()).isEqualTo(2);
	}

	@Test
	void distintosAlcancesNoCompartenLockNiClaveIdempotente() throws Exception {
		var clave = UUID.randomUUID();
		String idOtraEscuela;
		try (var bloqueo = fuente.getConnection()) {
			bloqueo.setAutoCommit(false);
			try (var lock = bloqueo.prepareStatement("SELECT id FROM gestion_patin.familia WHERE id=? FOR UPDATE")) {
				lock.setObject(1, propia.familia());
				try (var fila = lock.executeQuery()) {
					assertThat(fila.next()).isTrue();
				}
			}
			idOtraEscuela = idDe(alta(otraEscuela, DNI, clave).andExpect(status().isCreated()).andReturn());
			bloqueo.rollback();
		}
		var idPropio = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		assertThat(idPropio).isNotEqualTo(idOtraEscuela);
		actualizar(idPropio, "20599002", 0).andExpect(status().isOk());
		alta(propia, DNI, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(idPropio));
		alta(propia, "20599002", clave).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		alta(otraEscuela, DNI, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(idOtraEscuela));
		assertThat(cantidad()).isEqualTo(1);
		assertThat(version(idPropio)).isEqualTo(1);
	}

	@Test
	void cancelarYCorregirLaMismaVersionTienenUnSoloGanador() throws Exception {
		var id = idDe(alta(propia, DNI, UUID.randomUUID()).andExpect(status().isCreated()).andReturn());
		var resultados = competir(
				() -> actualizar(id, "20599006", 0).andReturn().getResponse().getStatus(),
				() -> mvc.perform(csrf(delete(RUTA + "/{id}", id).param("versionEsperada", "0"), propia))
						.andReturn().getResponse().getStatus());
		assertThat(resultados).contains(409).hasSize(2);
		assertThat(resultados.stream().filter(n -> n != 409).toList()).hasSize(1).allMatch(n -> n == 200 || n == 204);
		assertThat(version(id)).isEqualTo(1);
		assertThat(cantidad()).isEqualTo(1);
	}

	@Test
	void cupoDeClavesPorFamiliaNoBloqueaReplaysVigentesNiOtrasFamilias() throws Exception {
		var clave = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		var otraCuenta = new Actor(propia.escuela(), propia.familia(),
				datos.usuarioFamilia(propia.escuela(), propia.familia(), "otra-cuenta@example.invalid"));
		var alias = UUID.randomUUID();
		alta(otraCuenta, DNI, alias).andExpect(status().isOk());
		alta(propia, DNI, UUID.randomUUID()).andExpect(status().isOk());
		alta(propia, DNI, UUID.randomUUID()).andExpect(status().isOk());

		alta(otraCuenta, DNI, UUID.randomUUID()).andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.codigo").value("TOPE_CLAVES_IDEMPOTENTES_ALCANZADO"));
		assertThat(claves(propia)).isEqualTo(4);
		assertThat(cantidad()).isEqualTo(1);
		var anterior = jdbc.sql("SELECT vence_en FROM gestion_patin.solicitud_idempotencia WHERE clave=:k")
				.param("k", clave).query(java.time.OffsetDateTime.class).single();
		alta(propia, DNI, clave).andExpect(status().isCreated()).andExpect(header().string("Location", RUTA + "/" + id))
				.andExpect(jsonPath("$.id").value(id));
		assertThat(jdbc.sql("SELECT vence_en FROM gestion_patin.solicitud_idempotencia WHERE clave=:k")
				.param("k", clave).query(java.time.OffsetDateTime.class).single()).isEqualTo(anterior);
		alta(otraCuenta, DNI, alias).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		alta(propia, "20599002", clave).andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("OPERACION_NO_REPETIBLE"));
		alta(ajena, DNI, clave).andExpect(status().isCreated());
		alta(otraEscuela, DNI, clave).andExpect(status().isCreated());
		assertThat(claves(propia)).isEqualTo(4);
	}

	@Test
	void vencidaUsaElDniYElEstadoActualYNoReservaLaClaveAnterior() throws Exception {
		var clave = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		vencer(clave);
		alta(propia, DNI, clave).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
		assertThat(version(id)).isZero();
		assertThat(claves(propia)).isEqualTo(1);
		actualizar(id, "20599002", 0).andExpect(status().isOk());
		vencer(clave);
		var segundo = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		assertThat(segundo).isNotEqualTo(id);
		mvc.perform(csrf(delete(RUTA + "/{id}", segundo).param("versionEsperada", "0"), propia)).andExpect(status().isNoContent());
		vencer(clave);
		var tercero = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		assertThat(tercero).isNotIn(id, segundo);
		assertThat(claves(propia)).isEqualTo(1);
		assertThat(cantidad()).isEqualTo(3);
	}

	@Test
	void lasClavesPreexistentesSobreElCupoConservanProteccionSinSeguirCreciendo() throws Exception {
		var clave = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		// Cinco filas protegidas representan un límite previo más alto que el cuatro configurado para el test.
		jdbc.sql("""
				INSERT INTO gestion_patin.solicitud_idempotencia
				    (escuela_id,familia_id,solicitante_id,clave,huella,solicitud_id,respuesta_estado,respuesta_http,creada_en,vence_en)
				SELECT escuela_id,familia_id,solicitante_id,gen_random_uuid(),huella,solicitud_id,respuesta_estado,
				       respuesta_http,creada_en,vence_en FROM gestion_patin.solicitud_idempotencia
				CROSS JOIN generate_series(1,4) WHERE clave=:k
				""").param("k", clave).update();
		alta(propia, DNI, UUID.randomUUID()).andExpect(status().isTooManyRequests());
		alta(propia, DNI, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
		assertThat(claves(propia)).isEqualTo(5);
	}

	@Test
	void limpiarInsertarYReenviarConcurrentesNuncaExcedenElCupoFisico() throws Exception {
		var original = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, original).andExpect(status().isCreated()).andReturn());
		var vencida = UUID.randomUUID();
		for (UUID k : List.of(vencida, UUID.randomUUID(), UUID.randomUUID())) {
			alta(propia, DNI, k).andExpect(status().isOk());
		}
		vencer(vencida);
		var r = competir(
				() -> alta(propia, DNI, original).andExpect(jsonPath("$.id").value(id)).andReturn().getResponse().getStatus(),
				() -> alta(propia, DNI, UUID.randomUUID()).andReturn().getResponse().getStatus(),
				() -> alta(propia, DNI, UUID.randomUUID()).andReturn().getResponse().getStatus());
		assertThat(r).containsExactlyInAnyOrder(201, 200, 429);
		assertThat(claves(propia)).isEqualTo(4);
		assertThat(claveExiste(vencida)).isFalse();
		assertThat(version(id)).isZero();
	}

	@Test
	void siFallaElAltaSeRevierteLaLimpiezaDeClavesYLaSolicitud() throws Exception {
		var clave = UUID.randomUUID();
		alta(propia, DNI, clave).andExpect(status().isCreated());
		vencer(clave);
		doThrow(new org.springframework.dao.DataAccessResourceFailureException("Fallo sintético de auditoría"))
				.when(auditoria).registrar(any());
		var nueva = UUID.randomUUID();
		alta(propia, "20599002", nueva).andExpect(status().isInternalServerError());
		assertThat(cantidad()).isEqualTo(1);
		assertThat(claveExiste(clave)).isTrue();
		assertThat(claveExiste(nueva)).isFalse();
	}

	@Test
	void claveQueVenceMientrasEsperaElBloqueoSeTrataComoNueva() throws Exception {
		var clave = UUID.randomUUID();
		var claveAjena = UUID.randomUUID();
		var id = idDe(alta(propia, DNI, clave).andExpect(status().isCreated()).andReturn());
		var idAjeno = idDe(alta(ajena, DNI, claveAjena).andExpect(status().isCreated()).andReturn());
		vencer(claveAjena);
		var ajenaAntes = jdbc.sql("""
				SELECT row_to_json(i)::text FROM gestion_patin.solicitud_idempotencia i WHERE clave=:k
				""").param("k", claveAjena).query(String.class).single();
		clearInvocations(auditoria);

		try (var bloqueo = fuente.getConnection(); var pool = Executors.newVirtualThreadPerTaskExecutor()) {
			bloqueo.setAutoCommit(false);
			try (var stmt = bloqueo.prepareStatement("SELECT id FROM gestion_patin.familia WHERE id=? FOR UPDATE")) {
				stmt.setObject(1, propia.familia());
				try (var fila = stmt.executeQuery()) {
					assertThat(fila.next()).isTrue();
				}
			}
			var envio = pool.submit(() -> alta(propia, DNI, clave).andReturn());
			boolean esperando = false;
			try {
				for (int i = 0; !esperando && i < 100; i++) {
					esperando = jdbc.sql("""
							SELECT EXISTS (
							    SELECT 1 FROM pg_stat_activity
							    WHERE datname=current_database() AND wait_event_type='Lock'
							      AND cardinality(pg_blocking_pids(pid)) > 0
							      AND (query LIKE '%SELECT id FROM gestion_patin.familia%FOR UPDATE%' OR query LIKE '%bloquear_solicitud_deportista_admin%')
							)
							""").query(Boolean.class).single();
					if (!esperando) Thread.sleep(40);
				}
				assertThat(esperando).isTrue();
				try (var stmt = bloqueo.prepareStatement("""
						UPDATE gestion_patin.solicitud_idempotencia
						SET creada_en=clock_timestamp() - interval '30 days', vence_en=clock_timestamp()
						WHERE clave=?
						""")) {
					stmt.setObject(1, clave);
					assertThat(stmt.executeUpdate()).isOne();
				}
				bloqueo.commit();
			} finally {
				bloqueo.rollback();
			}
			var respuesta = envio.get(15, TimeUnit.SECONDS);
			assertThat(respuesta.getResponse().getStatus()).isEqualTo(200);
			assertThat(respuesta.getResponse().getHeader("Location")).isNull();
			assertThat(idDe(respuesta)).isEqualTo(id);
			assertThat(version(id)).isZero();
			assertThat(cantidad()).isOne();
			assertThat(claves(propia)).isOne();
			assertThat(jdbc.sql("""
					SELECT respuesta_http FROM gestion_patin.solicitud_idempotencia WHERE clave=:k
					""").param("k", clave).query(Integer.class).single()).isEqualTo(200);
		}

		assertThat(jdbc.sql("""
				SELECT row_to_json(i)::text FROM gestion_patin.solicitud_idempotencia i WHERE clave=:k
				""").param("k", claveAjena).query(String.class).single()).isEqualTo(ajenaAntes);
		assertThat(version(idAjeno)).isZero();
		verifyNoInteractions(auditoria);
	}

	private long claves(Actor a) {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_idempotencia WHERE escuela_id=:e AND familia_id=:f")
				.param("e", a.escuela()).param("f", a.familia()).query(Long.class).single();
	}

	private boolean claveExiste(UUID clave) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.solicitud_idempotencia WHERE clave=:k)")
				.param("k", clave).query(Boolean.class).single();
	}

	private void vencer(UUID clave) {
		jdbc.sql("""
				UPDATE gestion_patin.solicitud_idempotencia SET creada_en = now() - interval '31 days',
				    vence_en = now() - interval '1 day' WHERE clave=:k
				""").param("k", clave).update();
	}

	private List<String> altaMedida(Actor actor, String dni) throws Exception {
		var req = csrf(post(RUTA), actor).header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON).content(altaJson(dni));
		clearInvocations(jdbc);
		mvc.perform(req).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.id").isString()).andExpect(jsonPath("$.dni").doesNotExist());
		return mockingDetails(jdbc).getInvocations().stream().filter(i -> i.getMethod().getName().equals("sql"))
				.map(i -> (String) i.getArgument(0)).toList();
	}

	/** Una tercera transacción retiene la familia hasta observar los dos envíos esperando un lock real. */
	private <T> List<T> competir(Callable<T> uno, Callable<T> dos) throws Exception {
		return competir(List.of(uno, dos));
	}

	private <T> List<T> competir(Callable<T> uno, Callable<T> dos, Callable<T> tres) throws Exception {
		return competir(List.of(uno, dos, tres));
	}

	private <T> List<T> competir(List<Callable<T>> tareas) throws Exception {
		int n = tareas.size();
		var barrera = new CyclicBarrier(n);
		try (var pool = Executors.newVirtualThreadPerTaskExecutor(); var bloqueo = fuente.getConnection()) {
			bloqueo.setAutoCommit(false);
			try (var lock = bloqueo.prepareStatement("SELECT id FROM gestion_patin.familia WHERE id=? FOR UPDATE")) {
				lock.setObject(1, propia.familia());
				try (var fila = lock.executeQuery()) {
					assertThat(fila.next()).isTrue();
				}
			}
			var futuros = tareas.stream()
					.map(t -> pool.submit(() -> { barrera.await(5, TimeUnit.SECONDS); return t.call(); })).toList();
			int bloqueadas = 0;
			for (int intento = 0; intento < 100 && bloqueadas != n; intento++) {
				bloqueadas = jdbc.sql("""
						SELECT count(*) FROM pg_stat_activity
						WHERE datname=current_database() AND wait_event_type='Lock'
						  AND cardinality(pg_blocking_pids(pid)) > 0
						  AND (query LIKE '%SELECT id FROM gestion_patin.familia%FOR UPDATE%' OR query LIKE '%bloquear_solicitud_deportista_admin%')
						""").query(Integer.class).single();
				if (bloqueadas != n) Thread.sleep(40);
			}
			assertThat(bloqueadas).isEqualTo(n);
			bloqueo.commit();
			var resultados = new java.util.ArrayList<T>();
			for (var f : futuros) resultados.add(f.get(15, TimeUnit.SECONDS));
			return resultados;
		}
	}

	private long cantidad() {
		return jdbc.sql("SELECT count(*) FROM gestion_patin.solicitud_familiar WHERE familia_id=:f")
				.param("f", propia.familia()).query(Long.class).single();
	}

	private long version(String id) {
		return jdbc.sql("SELECT version FROM gestion_patin.solicitud_familiar WHERE id=:id")
				.param("id", UUID.fromString(id)).query(Long.class).single();
	}

	private static String idDe(org.springframework.test.web.servlet.MvcResult r) throws Exception {
		return JsonPath.read(r.getResponse().getContentAsString(), "$.id");
	}

	private org.springframework.test.web.servlet.ResultActions alta(Actor a, String dni, UUID clave) throws Exception {
		return mvc.perform(csrf(post(RUTA), a).header("Idempotency-Key", clave.toString())
				.contentType(MediaType.APPLICATION_JSON).content(altaJson(dni)));
	}

	private org.springframework.test.web.servlet.ResultActions actualizar(String id, String dni, long v) throws Exception {
		return mvc.perform(csrf(put(RUTA + "/{id}", id), propia).contentType(MediaType.APPLICATION_JSON)
				.content(correccion(dni, v)));
	}

	static String altaJson(String dni) {
		return """
				{"datos":{"dni":"%s","nombre":"Persona","apellido":"Sintética"},"relacionDeclarada":"Tutor"}
				""".formatted(dni);
	}

	private static String correccion(String dni, long v) {
		return altaJson(dni).strip().replaceFirst("}$", ",\"versionEsperada\":\"" + v + "\"}");
	}

	private Actor actor(UUID escuela) {
		var familia = datos.familia(escuela, "Familia", true);
		return new Actor(escuela, familia, datos.usuarioFamilia(escuela, familia, UUID.randomUUID() + "@example.invalid"));
	}

	private <T extends AbstractMockHttpServletRequestBuilder<T>> T csrf(T req, Actor a) throws Exception {
		Cookie csrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return req.cookie(csrf, sesion(a)).header("X-XSRF-TOKEN", csrf.getValue());
	}

	private Cookie sesion(Actor a) {
		return new Cookie("BP_SESION", tokens.emitir(a.usuario(), Rol.FAMILIA, a.escuela(), a.familia(), 0));
	}
}
