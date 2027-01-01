package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.perfil.AutoservicioPropiedades;
import com.banfieldpatin.backend.familias.portal.contacto.ContactoPropiedades;
import com.banfieldpatin.backend.familias.responsables.ResponsablesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesCorreccionesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesResponsabilidadesPropiedades;
import com.banfieldpatin.backend.lbf.PlantillasPropiedades;
import com.banfieldpatin.backend.modulos.EstadoModulo;
import com.banfieldpatin.backend.modulos.ModulosService;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.usuarios.cuentas.CuentasPropiedades;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * M14, GET /api/modulos: with every flag off (the default) a module is CONSULTA only where the backend still lets the role read
 * it AND the school or family has data; otherwise it is absent. The flags-on states are asked to the service directly.
 */
@Tag("db")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
		properties = { "spring.datasource.hikari.maximum-pool-size=3", "spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
class ModulosHttpDbTest extends BaseDbTest {

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@Autowired
	DataSource dataSource;

	private DatosDb datos;
	private UUID escuela;
	private UUID admin;
	private UUID familia;
	private UUID usuario;
	private UUID otraFamilia;
	private UUID otroUsuario;
	private UUID otraEscuela;
	private UUID otroAdmin;

	@BeforeEach
	void preparar() {
		datos = new DatosDb(jdbc);
		escuela = datos.escuela("modulos-" + UUID.randomUUID());
		admin = datos.admin(escuela, "a-" + UUID.randomUUID() + "@modulos.example", true);
		familia = datos.familia(escuela, "Familia Uno", true);
		usuario = datos.usuarioFamilia(escuela, familia, "u-" + UUID.randomUUID() + "@modulos.example");
		otraFamilia = datos.familia(escuela, "Familia Dos", true);
		otroUsuario = datos.usuarioFamilia(escuela, otraFamilia, "o-" + UUID.randomUUID() + "@modulos.example");
		otraEscuela = datos.escuela("modulos-b-" + UUID.randomUUID());
		otroAdmin = datos.admin(otraEscuela, "b-" + UUID.randomUUID() + "@modulos.example", true);
	}

	private MockHttpServletResponse pedir(UUID cuenta, Rol rol, UUID deEscuela, UUID deFamilia) throws Exception {
		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", cuenta)
				.query(Long.class).single();
		var sesion = new Cookie("BP_SESION", tokens.emitir(cuenta, rol, deEscuela, deFamilia, version));
		return mvc.perform(get("/api/modulos").cookie(sesion)).andReturn().getResponse();
	}

	private Map<String, String> modulos(MockHttpServletResponse respuesta) throws Exception {
		assertThat(respuesta.getStatus()).isEqualTo(200);
		assertThat(respuesta.getHeader("Cache-Control")).isEqualTo("no-store");
		JsonNode raiz = JsonMapper.builder().build().readTree(respuesta.getContentAsString(StandardCharsets.UTF_8));
		assertThat(raiz.propertyNames()).containsExactly("modulos");
		var mapa = new java.util.LinkedHashMap<String, String>();
		raiz.get("modulos").propertyNames().forEach(k -> mapa.put(k, raiz.get("modulos").get(k).asText()));
		return mapa;
	}

	private Map<String, String> delAdmin() throws Exception {
		return modulos(pedir(admin, Rol.ADMIN, escuela, null));
	}

	private Map<String, String> deLaFamilia() throws Exception {
		return modulos(pedir(usuario, Rol.FAMILIA, escuela, familia));
	}

	/** Competition, enrolment, adults, athlete, documents and accounts of one family: everything that can be read back. */
	private void sembrar(UUID e, UUID a, UUID f, UUID cuenta) {
		UUID temporada = datos.temporada(e, 2026, true);
		UUID atleta = datos.deportista(e, "39" + (100000 + new java.util.Random().nextInt(899999)), "Ana", "Sintetica");
		datos.vinculo(e, f, atleta, "ACTIVO", true, a);
		UUID tutor = datos.tutor(e, f, "Adulto", "Sintetico");
		jdbc.sql("UPDATE gestion_patin.tutor SET usuario_id = :u, vinculo_cuenta = 'DECLARADO' WHERE id = :t")
				.param("u", cuenta).param("t", tutor).update();
		jdbc.sql("""
				INSERT INTO gestion_patin.tutor_deportista
				    (escuela_id, familia_id, tutor_id, deportista_id, tipo, solicitud_id, huella_solicitud, creado_por)
				VALUES (:e, :f, :t, :d, 'MADRE', gen_random_uuid(), repeat('a', 64), :a)
				""").param("e", e).param("f", f).param("t", tutor).param("d", atleta).param("a", a).update();
		jdbc.sql("""
				INSERT INTO gestion_patin.competencia
				    (escuela_id, temporada_id, nombre, tipo, lugar, fecha, fecha_limite_confirmacion, creado_por, actualizado_por)
				VALUES (:e, :t, 'Copa Sintetica', 'APM', 'Lugar', :fecha, now() - interval '1 day', :a, :a)
				""").param("e", e).param("t", temporada).param("fecha", LocalDate.now().plusDays(30)).param("a", a).update();
		datos.licenciaVigente(e, atleta, temporada, "FEDERATIVA", a);
		datos.comprobante(e, atleta, a);
		jdbc.sql("""
				INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
				    tamanio_bytes, estado, cargado_por)
				VALUES (:e, :d, 'DNI_DEPORTISTA_FRENTE', 'sintetico.pdf', :key, 'application/pdf', 100, 'CARGADO', :a)
				""").param("e", e).param("d", atleta).param("key", UUID.randomUUID().toString()).param("a", cuenta).update();
	}

	@Test
	void anonymousIsRefusedAndAPendingSecondFactorToo() throws Exception {
		assertThat(mvc.perform(get("/api/modulos")).andReturn().getResponse().getStatus()).isEqualTo(401);
		long version = jdbc.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", admin)
				.query(Long.class).single();
		var pendiente = new Cookie("BP_SESION", tokens.emitirMfaPendiente(admin, escuela, version));

		assertThat(mvc.perform(get("/api/modulos").cookie(pendiente)).andReturn().getResponse().getStatus()).isEqualTo(403);
	}

	@Test
	void withoutDataNothingIsOfferedToEitherRole() throws Exception {
		// The only account of the school is the family's own: it is the one thing that already exists.
		assertThat(delAdmin()).containsExactly(entry("gestionCuentas", "CONSULTA"));
		assertThat(deLaFamilia()).isEmpty();
	}

	@Test
	void withHistoryOnlyTheReadableModulesAreOfferedAsReadOnly() throws Exception {
		sembrar(escuela, admin, familia, usuario);

		assertThat(delAdmin()).containsOnly(entry("competencias", "CONSULTA"), entry("empadronamiento", "CONSULTA"),
				entry("altaResponsables", "CONSULTA"), entry("gestionCuentas", "CONSULTA"),
				entry("cargaDocumentos", "CONSULTA"));
		// Competitions, requests and enrolment refuse the family's reads with the flag off, so their keys are not there.
		assertThat(deLaFamilia()).containsOnly(entry("perfil", "CONSULTA"), entry("adultos", "CONSULTA"),
				entry("contacto", "CONSULTA"), entry("cargaDocumentos", "CONSULTA"));
	}

	@Test
	void theHistoryOfAnotherFamilyOrSchoolNeverCounts() throws Exception {
		sembrar(escuela, admin, otraFamilia, otroUsuario);

		assertThat(deLaFamilia()).isEmpty();
		assertThat(modulos(pedir(otroAdmin, Rol.ADMIN, otraEscuela, null))).isEmpty();
		assertThat(delAdmin()).containsKey("competencias");
	}

	@Test
	void aRevokedLinkAndAPaymentReceiptAreNotFamilyHistory() throws Exception {
		UUID atleta = datos.deportista(escuela, "39000009", "Eva", "Sintetica");
		UUID vinculo = datos.vinculo(escuela, familia, atleta, "ACTIVO", true, admin);
		datos.comprobante(escuela, atleta, admin);

		assertThat(deLaFamilia()).containsOnly(entry("contacto", "CONSULTA"));
		datos.estadoVinculo(vinculo, "REVOCADO", admin);
		assertThat(deLaFamilia()).isEmpty();
	}

	private ModulosService servicio(JdbcClient consultas, boolean on, boolean carga, boolean almacenamiento) {
		var plazo = Duration.ofSeconds(3);
		return new ModulosService(consultas, new CompetenciasPropiedades(on, plazo),
				new SolicitudesFamiliaPropiedades(on, 5, 100, 30), new SolicitudesResponsabilidadesPropiedades(on, 5, 100, 30),
				new SolicitudesCorreccionesPropiedades(on, 5, 100, 30), new EmpadronamientoPropiedades(on, plazo),
				new AutoservicioPropiedades(on, on, 10), new ContactoPropiedades(on), new ResponsablesPropiedades(on),
				new CuentasPropiedades(on), new PlantillasPropiedades(on), carga, almacenamiento);
	}

	@Test
	void everySwitchedOnModuleIsActiveForItsRoleOnlyAndNeedsNoHistory() {
		var servicio = servicio(jdbc, true, true, true);

		assertThat(servicio.consultar(new UsuarioAutenticado(admin, escuela, null, Rol.ADMIN)).modulos().entrySet())
				.allMatch(e -> e.getValue() == EstadoModulo.ACTIVO).extracting(Map.Entry::getKey)
				.containsExactly("competencias", "confirmacionLista", "solicitudes", "responsabilidades", "correcciones", "empadronamiento",
						"altaResponsables", "gestionCuentas", "plantillas", "cargaPlantillas", "accesoPlantillas", "cargaDocumentos");
		assertThat(servicio.consultar(new UsuarioAutenticado(usuario, escuela, familia, Rol.FAMILIA)).modulos().entrySet())
				.allMatch(e -> e.getValue() == EstadoModulo.ACTIVO).extracting(Map.Entry::getKey)
				.containsExactly("competencias", "solicitudes", "responsabilidades", "correcciones", "empadronamiento",
						"perfil", "adultos", "contacto", "cargaDocumentos");
	}

	@Test
	void uploadingNeedsStorageAndTheAdminOnlyUploadsEnrolmentReceipts() {
		var familiar = new UsuarioAutenticado(usuario, escuela, familia, Rol.FAMILIA);
		var deAdmin = new UsuarioAutenticado(admin, escuela, null, Rol.ADMIN);

		assertThat(servicio(jdbc, true, true, false).consultar(familiar).modulos()).doesNotContainKey("cargaDocumentos");
		assertThat(servicio(jdbc, true, false, true).consultar(familiar).modulos()).doesNotContainKey("cargaDocumentos");
		assertThat(servicio(jdbc, false, true, true).consultar(familiar).modulos()).containsEntry("cargaDocumentos",
				EstadoModulo.ACTIVO);
		// Enrolment off: the receipt upload answers EMPADRONAMIENTO_DESHABILITADO even with document uploads on.
		assertThat(servicio(jdbc, false, true, true).consultar(deAdmin).modulos()).doesNotContainKey("cargaDocumentos");

		// Templates on with uploads off: they can be read and activated, but a file is refused, so it is said apart.
		assertThat(servicio(jdbc, true, false, true).consultar(deAdmin).modulos())
				.containsEntry("plantillas", EstadoModulo.ACTIVO).doesNotContainKey("cargaPlantillas");
		assertThat(servicio(jdbc, true, true, false).consultar(deAdmin).modulos()).doesNotContainKey("cargaPlantillas");
		assertThat(servicio(jdbc, false, true, true).consultar(deAdmin).modulos()).doesNotContainKey("cargaPlantillas");
		// Confirming a good-faith list stores its file.
		assertThat(servicio(jdbc, true, true, false).consultar(deAdmin).modulos()).containsKey("competencias")
				.doesNotContainKey("confirmacionLista");
		assertThat(servicio(jdbc, true, false, true).consultar(deAdmin).modulos()).containsKey("confirmacionLista");
	}

	@Test
	void theTemplatesAccessSaysWhatTheAdminCanDoThere() {
		var deAdmin = new UsuarioAutenticado(admin, escuela, null, Rol.ADMIN);
		var puedeCargar = servicio(jdbc, true, true, true);
		var soloLee = servicio(jdbc, true, false, true);

		// Loading is possible: the first template is reachable with nothing stored.
		assertThat(puedeCargar.consultar(deAdmin).modulos()).containsEntry("accesoPlantillas", EstadoModulo.ACTIVO);
		assertThat(soloLee.consultar(deAdmin).modulos()).doesNotContainKey("accesoPlantillas");
		// Another school's template is no reason to open the section here.
		plantilla(otraEscuela, otroAdmin);
		assertThat(soloLee.consultar(deAdmin).modulos()).doesNotContainKey("accesoPlantillas");

		plantilla(escuela, admin);

		assertThat(soloLee.consultar(deAdmin).modulos()).containsEntry("accesoPlantillas", EstadoModulo.CONSULTA);
		assertThat(servicio(jdbc, true, true, false).consultar(deAdmin).modulos())
				.containsEntry("accesoPlantillas", EstadoModulo.CONSULTA);
		// Templates switched off: their reads are refused, so nothing is offered even with templates stored.
		assertThat(servicio(jdbc, false, true, true).consultar(deAdmin).modulos()).doesNotContainKey("accesoPlantillas");
		var familiar = new UsuarioAutenticado(usuario, escuela, familia, Rol.FAMILIA);
		for (var servicio : List.of(puedeCargar, soloLee)) {
			assertThat(servicio.consultar(familiar).modulos()).doesNotContainKey("accesoPlantillas");
		}
	}

	private void plantilla(UUID deEscuela, UUID actor) {
		UUID temporada = jdbc.sql("SELECT id FROM gestion_patin.temporada WHERE escuela_id = :e LIMIT 1").param("e", deEscuela)
				.query(UUID.class).optional().orElseGet(() -> datos.temporada(deEscuela, 2027, true));
		jdbc.sql("""
				INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id,
				    tamanio_bytes, sha256, mapa, avisos, creado_por)
				VALUES (:id, :e, :t, 'NACIONAL', 1, 'privado', :objeto, 10, :sha, '{}'::jsonb, '[]'::jsonb, :a)
				""").param("id", UUID.randomUUID()).param("e", deEscuela).param("t", temporada).param("objeto", UUID.randomUUID())
				.param("sha", "a".repeat(64)).param("a", actor).update();
	}

	@Test
	void aTableTheApplicationRoleCannotReadIsNotOffered() throws Exception {
		sembrar(escuela, admin, familia, usuario);
		String rol = "modulos_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
			s.execute("CREATE ROLE " + rol + " LOGIN PASSWORD 'solo-en-testcontainers'");
			s.execute("GRANT USAGE ON SCHEMA gestion_patin TO " + rol);
			s.execute("GRANT SELECT ON gestion_patin.usuario TO " + rol);
		}
		var sinPermisos = JdbcClient.create(new DriverManagerDataSource(PostgresDescartable.url(), rol, "solo-en-testcontainers"));

		assertThat(servicio(sinPermisos, false, false, false)
				.consultar(new UsuarioAutenticado(admin, escuela, null, Rol.ADMIN)).modulos())
				.containsExactly(entry("gestionCuentas", EstadoModulo.CONSULTA));
		// Templates on without uploads and no read permission over them: the section is not offered.
		plantilla(escuela, admin);
		assertThat(servicio(sinPermisos, true, false, false)
				.consultar(new UsuarioAutenticado(admin, escuela, null, Rol.ADMIN)).modulos())
				.doesNotContainKey("accesoPlantillas");
	}
}
