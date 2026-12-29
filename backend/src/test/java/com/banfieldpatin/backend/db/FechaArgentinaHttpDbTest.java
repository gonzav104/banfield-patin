package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.TimeZone;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;

import jakarta.servlet.http.Cookie;

/**
 * M15 con la JVM en UTC (así PgJDBC abre la sesión en UTC si nada la corrige): "hoy" de la base es el día de Argentina y
 * los instantes no cambian. Las comprobaciones de pagos, licencias y transferencias solo pueden fallar entre las 21 y las
 * 24 de Argentina; para forzar esa franja se ejecuta la clase con el reloj adelantado.
 */
@Tag("db")
@SpringBootTest(properties = { "banfield.empadronamiento.habilitado=true", "spring.datasource.hikari.maximum-pool-size=4",
		"spring.datasource.hikari.minimum-idle=1" })
@AutoConfigureMockMvc
@ActiveProfiles({ "test", "e2e" })
@Import(SesionVigenteHttpDbTest.Soporte.class)
class FechaArgentinaHttpDbTest extends BaseDbTest {

	private static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");
	private static TimeZone original;

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;

	@BeforeAll
	static void servidorEnUtc() {
		original = TimeZone.getDefault();
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	@AfterAll
	static void restaurar() {
		TimeZone.setDefault(original);
	}

	@Test
	void laSesionDeLaBaseCortaElDiaEnArgentinaYNoMueveLosInstantes() throws Exception {
		assertThat(jdbc.sql("SHOW TimeZone").query(String.class).single()).isEqualTo(ARGENTINA.getId());
		// Límites de día, mes, año y temporada, y bisiesto: el mismo instante, leído como fecha.
		String[][] limites = { { "2027-03-15T00:00:00Z", "2027-03-14" }, { "2027-05-01T02:59:59Z", "2027-04-30" },
				{ "2028-01-01T00:30:00Z", "2027-12-31" }, { "2028-02-29T01:00:00Z", "2028-02-28" },
				{ "2028-01-01T03:00:00Z", "2028-01-01" } };
		for (String[] limite : limites) {
			assertThat(jdbc.sql("SELECT CAST(CAST(:i AS timestamptz) AS date)").param("i", limite[0])
					.query(LocalDate.class).single()).as(limite[0]).isEqualTo(LocalDate.parse(limite[1]));
		}
		// Un instante guardado por una sesión en UTC (como las anteriores al cambio) es el mismo leído desde la aplicación.
		// Se escribe sin desplazamiento, para que sea la zona de esa sesión la que decida qué instante queda guardado.
		try (var c = DriverManager.getConnection(PostgresDescartable.url(), PostgresDescartable.usuario(),
				PostgresDescartable.clave()); var s = c.createStatement()) {
			s.execute("SET TIME ZONE 'UTC'");
			s.execute("CREATE TABLE m15_instante (momento timestamptz NOT NULL)");
			try {
				s.execute("GRANT SELECT ON m15_instante TO PUBLIC");
				s.execute("INSERT INTO m15_instante VALUES ('2028-01-01 00:30:00')");
				var leido = jdbc.sql("SELECT momento, CAST(momento AS date) AS dia FROM m15_instante")
						.query((rs, fila) -> new Object[] { rs.getObject("momento", OffsetDateTime.class).toInstant(),
								rs.getObject("dia", LocalDate.class) })
						.single();
				assertThat(leido).containsExactly(Instant.parse("2028-01-01T00:30:00Z"), LocalDate.parse("2027-12-31"));
			} finally {
				s.execute("DROP TABLE m15_instante");
			}
		}
	}

	@Test
	void pagosLicenciasYTransferenciasUsanElDiaDeArgentina() throws Exception {
		var datos = new DatosDb(jdbc);
		UUID escuela = datos.escuela("m15-" + UUID.randomUUID());
		UUID admin = datos.admin(escuela, "admin@m15.invalid", true);
		UUID deportista = datos.deportista(escuela, "20593015", "Persona", "Sintética");
		UUID temporada = datos.temporada(escuela, 2027, true);
		datos.datosDeportivos(escuela, deportista, temporada, "Sub 12", "315", "ACTIVO");
		datos.arancel(escuela, temporada, "FEDERATIVA", "15000.00", admin);
		String base = "/api/admin/deportistas/" + deportista + "/temporadas/" + temporada + "/licencias";
		var sesion = new Cookie("BP_SESION", tokens.emitir(admin, Rol.ADMIN, escuela, null, 0));
		try {
			Instant antes = Instant.now().minusSeconds(2);
			LocalDate hoy = LocalDate.now(ARGENTINA);
			String licencia = com.jayway.jsonpath.JsonPath.read(enviar(sesion, base, "{\"tipo\":\"FEDERATIVA\"}")
					.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
			String ruta = base + "/" + licencia;
			enviar(sesion, ruta + "/transicion", "{\"accion\":\"SOLICITAR\",\"versionEsperada\":\"0\"}").andExpect(status().isOk());
			enviar(sesion, ruta + "/transicion", "{\"accion\":\"APROBAR\",\"versionEsperada\":\"1\"}").andExpect(status().isOk());
			assertThat(fecha("fecha_solicitud", licencia)).isEqualTo(hoy);
			assertThat(fecha("fecha_aprobacion", licencia)).isEqualTo(hoy);

			String pago = "{\"fechaPago\":\"%s\",\"comprobanteId\":\"" + datos.comprobante(escuela, deportista, admin) + "\"}";
			enviar(sesion, ruta + "/pago", pago.formatted(hoy.plusDays(1))).andExpect(status().isBadRequest());
			enviar(sesion, ruta + "/pago", pago.formatted(hoy)).andExpect(status().isCreated());
			enviar(sesion, ruta + "/transferencia-federacion", "{\"fechaTransferencia\":\"" + hoy.plusDays(1) + "\"}")
					.andExpect(status().isBadRequest());
			enviar(sesion, ruta + "/transferencia-federacion", "{\"fechaTransferencia\":\"" + hoy + "\"}").andExpect(status().isCreated());

			// Auditoría: instantes reales (no desplazados tres horas) y, leídos como fecha, del día argentino.
			Instant despues = Instant.now().plusSeconds(2);
			var instantes = jdbc.sql("SELECT creado_en FROM gestion_patin.auditoria WHERE escuela_id = :e ORDER BY creado_en")
					.param("e", escuela).query(OffsetDateTime.class).list();
			assertThat(instantes).isNotEmpty().allSatisfy(i -> {
				assertThat(i.toInstant()).isBetween(antes, despues);
				assertThat(i.atZoneSameInstant(ARGENTINA).toLocalDate()).isEqualTo(hoy);
			});
		} finally {
			jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
		}
	}

	private LocalDate fecha(String columna, String licencia) {
		return jdbc.sql("SELECT " + columna + " FROM gestion_patin.licencia WHERE id = CAST(:id AS uuid)")
				.param("id", licencia).query(LocalDate.class).single();
	}

	private ResultActions enviar(Cookie sesion, String destino, String json) throws Exception {
		Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return mvc.perform(post(destino).cookie(xsrf, sesion).header("X-XSRF-TOKEN", xsrf.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}
}
