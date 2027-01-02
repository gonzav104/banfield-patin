package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.banfieldpatin.backend.lbf.PlantillasDePrueba;
import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

/** Plantillas (U10-BIS B2) por HTTP real: multipart, antivirus y almacenamiento privado sintéticos, PostgreSQL 17 exclusiva. */
@Tag("db")
@ActiveProfiles({ "test", "e2e" })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
class PlantillasListaHttpDbTest {

	private static final String RUTA = "/api/admin/lista-buena-fe/plantillas";
	/** Un nombre de archivo puede llevar el de una persona: no debe aparecer en ningún lado. */
	private static final String NOMBRE = "Lista de Inventada Persona.xlsx";
	private static final String BASE = PostgresDescartable.crearBase("plantillas_http");
	private static final Path TEMPORAL;
	private static final HttpServer STORAGE;
	private static final ServerSocket SCANNER;
	private static final Map<String, byte[]> OBJETOS = new ConcurrentHashMap<>();
	private static final AtomicInteger ESTADO_STORAGE = new AtomicInteger(200);
	private static final AtomicReference<String> ANTIVIRUS = new AtomicReference<>();
	private static final String LIMPIO = "stream: OK\0";

	static {
		try {
			TEMPORAL = Files.createTempDirectory("plantillas-http-");
			STORAGE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			STORAGE.createContext("/storage/v1/", x -> {
				try (x) {
					String ruta = x.getRequestURI().getPath();
					String clave = ruta.substring(ruta.lastIndexOf('/') + 1);
					byte[] cuerpo;
					int estado = 200;
					if (ruta.equals("/storage/v1/bucket/privado")) {
						cuerpo = "{\"id\":\"privado\",\"public\":false}".getBytes(StandardCharsets.UTF_8);
					} else if (x.getRequestMethod().equals("POST")) {
						byte[] recibido = x.getRequestBody().readAllBytes();
						estado = ESTADO_STORAGE.get();
						if (estado == 200) {
							OBJETOS.put(clave, recibido);
						}
						cuerpo = ("{\"Key\":\"privado/" + clave + "\"}").getBytes(StandardCharsets.UTF_8);
					} else {
						cuerpo = OBJETOS.get(clave);
						x.getResponseHeaders().set("Content-Type", "application/octet-stream");
						if (cuerpo == null) {
							x.sendResponseHeaders(400, -1);
							return;
						}
						x.sendResponseHeaders(200, cuerpo.length);
						x.getResponseBody().write(cuerpo);
						return;
					}
					x.getResponseHeaders().set("Content-Type", "application/json");
					x.sendResponseHeaders(estado, cuerpo.length);
					x.getResponseBody().write(cuerpo);
				}
			});
			STORAGE.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
			STORAGE.start();
			SCANNER = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
			Thread.ofVirtual().start(() -> {
				while (!SCANNER.isClosed()) {
					try (var socket = SCANNER.accept(); var entrada = new DataInputStream(socket.getInputStream())) {
						entrada.readNBytes(10);
						for (int n = entrada.readInt(); n != 0; n = entrada.readInt()) {
							entrada.readNBytes(n);
						}
						socket.getOutputStream().write(ANTIVIRUS.get().getBytes(StandardCharsets.US_ASCII));
					} catch (IOException ex) {
						// El cliente puede cortar: es parte de lo que se prueba.
					}
				}
			});
		} catch (IOException ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	@DynamicPropertySource
	static void propiedades(DynamicPropertyRegistry r) {
		r.add("spring.datasource.url", () -> PostgresDescartable.urlDeBase(BASE));
		r.add("spring.datasource.username", PostgresDescartable::usuario);
		r.add("spring.datasource.password", PostgresDescartable::clave);
		r.add("spring.flyway.enabled", () -> true);
		r.add("banfield.lista-buena-fe.plantillas.habilitado", () -> true);
		r.add("banfield.documentos.carga.habilitada", () -> true);
		r.add("banfield.documentos.carga.temporales", TEMPORAL::toString);
		r.add("banfield.documentos.carga.scanner-puerto", SCANNER::getLocalPort);
		r.add("banfield.documentos.carga.scanner-plazo", () -> "PT8S");
		r.add("banfield.documentos.storage.habilitado", () -> true);
		r.add("banfield.documentos.storage.url", () -> "http://127.0.0.1:" + STORAGE.getAddress().getPort());
		r.add("banfield.documentos.storage.bucket", () -> "privado");
		r.add("banfield.documentos.storage.credencial", () -> "credencial-solo-sintetica");
		r.add("banfield.documentos.storage.respuesta", () -> "PT2S");
	}

	@Autowired
	javax.sql.DataSource fuente;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	ServicioTokens tokens;
	@LocalServerPort
	int puerto;
	private final HttpClient http = HttpClient.newHttpClient();
	private UUID escuela;
	private UUID temporada;
	private String sesion;
	private UsuarioAutenticado admin;

	@BeforeEach
	void datos() {
		OBJETOS.clear();
		ESTADO_STORAGE.set(200);
		ANTIVIRUS.set(LIMPIO);
		var d = new DatosDb(jdbc);
		escuela = d.escuela("plantillas-" + UUID.randomUUID());
		temporada = d.temporada(escuela, 2027, true);
		UUID cuenta = d.admin(escuela, "admin-" + UUID.randomUUID() + "@example.invalid", true);
		admin = new UsuarioAutenticado(cuenta, escuela, null, Rol.ADMIN);
		sesion = tokens.emitir(cuenta, Rol.ADMIN, escuela, null);
	}

	@AfterAll
	void cerrar() throws IOException {
		STORAGE.stop(0);
		SCANNER.close();
		if (fuente instanceof com.zaxxer.hikari.HikariDataSource pool) {
			pool.close();
		}
		PostgresDescartable.eliminarBase(BASE);
		try (var archivos = Files.walk(TEMPORAL)) {
			for (Path p : archivos.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(p);
			}
		}
	}

	/** Lo que falta para que la lista valga no se carga; lo que tiene que mirar una persona se guarda con su lugar aparte. */
	@Test
	void sinLaFirmaNoSeCargaYUnAvisoDiceQueMirarYDonde() throws Exception {
		var sinFirma = cargar("", partes(PlantillasDePrueba.conAnotacion(false)));
		assertThat(codigo(sinFirma)).isEqualTo("422 PLANTILLA_RECHAZADA");
		assertThat(JsonPath.<List<String>>read(texto(sinFirma), "$.detalles[*].mensaje")).satisfiesExactly(
				motivo -> assertThat(motivo).contains("deja afuera las firmas"), lugar -> assertThat(lugar).containsPattern("está en [A-Z]+25"));
		assertThat(OBJETOS).isEmpty();
		assertThat(cargar("", partes(PlantillasDePrueba.conAnotacion(true))).statusCode()).isEqualTo(201);
		var avisos = JsonPath.<List<Map<String, String>>>read(texto(enviar("GET", "?temporadaId=" + temporada, null)), "$[?(@.tipo=='NACIONAL')].revisiones[0].avisos[*]");
		assertThat(avisos).extracting(a -> a.get("motivo")).containsExactlyInAnyOrder("DATOS_PERSONALES", "ESTRUCTURA");
		assertThat(avisos).allSatisfy(a -> {
			assertThat(a).containsOnlyKeys("motivo", "mensaje", "detalle");
			assertThat(a.get("mensaje")).doesNotContain("K9");
			assertThat(a.get("detalle")).contains("LBF_Modelo_Intermedia", "K9").doesNotContain("instructivo");
		});
	}

	/** Antes un aviso era un solo texto, con las celdas adentro: esas revisiones se siguen leyendo. */
	@Test
	void leeUnaRevisionConAvisosDelFormatoAnterior() throws Exception {
		assertThat(cargar("", partes(PlantillasDePrueba.oficial())).statusCode()).isEqualTo(201);
		jdbc.sql("""
				INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id, tamanio_bytes, sha256, mapa,
				    avisos, creado_por)
				SELECT gen_random_uuid(), escuela_id, temporada_id, tipo, 2, storage_bucket, gen_random_uuid(), tamanio_bytes, repeat('a', 64), mapa,
				    '["Hoja 2: comprobá K9."]'::jsonb, creado_por
				FROM gestion_patin.lista_plantilla WHERE escuela_id = :e
				""").param("e", escuela).update();
		var respuesta = enviar("GET", "?temporadaId=" + temporada, null);
		assertThat(respuesta.statusCode()).isEqualTo(200);
		assertThat(JsonPath.<List<Map<String, String>>>read(texto(respuesta), "$[?(@.tipo=='NACIONAL')].revisiones[0].avisos[*]")).singleElement().satisfies(a -> {
			assertThat(a.get("motivo")).isEqualTo("ESTRUCTURA");
			assertThat(a.get("mensaje")).isNotBlank().doesNotContain("K9");
			assertThat(a.get("detalle")).isEqualTo("Hoja 2: comprobá K9.");
		});
	}

	@Test
	void cargaPruebaActivaYDescargaElOriginalExacto(CapturedOutput salida) throws Exception {
		byte[] oficial = PlantillasDePrueba.oficial();
		var alta = cargar("", partes(oficial));
		assertThat(alta.statusCode()).as(texto(alta)).isEqualTo(201);
		String id = JsonPath.read(texto(alta), "$.id");
		assertThat(JsonPath.<Map<String, Object>>read(texto(alta), "$")).containsOnlyKeys("id", "temporadaId", "tipo", "revision", "tamanioBytes",
				"sha256", "cargadaEn", "probada", "vigente", "mapa", "avisos");
		assertThat(JsonPath.<String>read(texto(alta), "$.mapa.columnas.nombre")).isEqualTo("E");
		var repetida = cargar("", partes(oficial));
		assertThat(repetida.statusCode()).isEqualTo(200);
		assertThat(JsonPath.<String>read(texto(repetida), "$.id")).isEqualTo(id);
		assertThat(OBJETOS).hasSize(1);

		assertThat(codigo(enviar("POST", "/" + id + "/activacion", "{\"versionEsperada\":\"0\"}"))).isEqualTo("409 PLANTILLA_SIN_PRUEBA");
		var prueba = enviar("POST", "/" + id + "/prueba", null);
		assertThat(prueba.statusCode()).isEqualTo(200);
		assertThat(prueba.body()).startsWith('P', 'K').isNotEqualTo(oficial);
		var activa = enviar("POST", "/" + id + "/activacion", "{\"versionEsperada\":\"0\"}");
		assertThat(activa.statusCode()).isEqualTo(200);
		assertThat(JsonPath.<String>read(texto(activa), "$.version")).isEqualTo("1");
		assertThat(enviar("GET", "/" + id + "/original", null).body()).isEqualTo(oficial);
		var lista = enviar("GET", "?temporadaId=" + temporada, null);
		assertThat(JsonPath.<List<Object>>read(texto(lista), "$[?(@.tipo=='NACIONAL')].revisiones[?(@.vigente==true)].id")).containsExactly(id);
		assertThat(enviar("POST", "/" + id + "/retiro", "{\"versionEsperada\":\"1\"}").statusCode()).isEqualTo(200);

		assertThat(texto(alta) + texto(lista)).doesNotContain("Inventada").doesNotContain("privado").doesNotContain(OBJETOS.keySet().iterator().next());
		assertThat(auditoria()).hasSize(5).noneMatch(x -> x.contains("Inventada"));
		assertThat(salida.getAll()).doesNotContain("Inventada").doesNotContain("credencial-solo-sintetica");
	}

	/** APM no tiene institución ni categoría en el encabezado: la respuesta los trae vacíos y suma la columna del club. */
	@Test
	void cargaPruebaYUsaUnaPlantillaApm() throws Exception {
		UUID competencia = ListaExportable.crear(fuente, jdbc, admin, temporada, com.banfieldpatin.backend.competencias.TipoCompetencia.APM, 2);
		String lista = "/../../competencias/" + competencia + "/lista-buena-fe";
		assertThat(codigo(enviar("POST", lista + "/borrador", null))).isEqualTo("409 LISTA_INCOMPLETA");
		var equivocada = cargar("", partes("APM", PlantillasDePrueba.oficial()));
		assertThat(codigo(equivocada)).isEqualTo("422 PLANTILLA_RECHAZADA");
		assertThat(JsonPath.<List<String>>read(texto(equivocada), "$.detalles[*].mensaje")).singleElement().asString().contains("es la plantilla Nacional");
		assertThat(JsonPath.<List<String>>read(texto(equivocada), "$.detalles[*].campo")).containsExactly("OTRO_TIPO");
		assertThat(OBJETOS).isEmpty();

		var alta = cargar("", partes("APM", PlantillasDePrueba.apmOficial()));
		assertThat(alta.statusCode()).as(texto(alta)).isEqualTo(201);
		assertThat(JsonPath.<Map<String, Object>>read(texto(alta), "$.mapa")).containsEntry("institucion", null).containsEntry("categoria", null);
		assertThat(JsonPath.<String>read(texto(alta), "$.mapa.columnas.club")).isEqualTo("F");
		assertThat(JsonPath.<List<String>>read(texto(alta), "$.avisos[*].detalle")).containsExactly("Hoja «Hoja1»");
		String id = JsonPath.read(texto(alta), "$.id");
		assertThat(enviar("POST", "/" + id + "/prueba", null).body()).startsWith('P', 'K');
		assertThat(enviar("POST", "/" + id + "/activacion", "{\"versionEsperada\":\"0\"}").statusCode()).isEqualTo(200);
		assertThat(enviar("POST", lista + "/borrador", null).statusCode()).isEqualTo(200);
		assertThat(enviar("GET", "/" + id + "/original", null).body()).isEqualTo(PlantillasDePrueba.apmOficial());
		assertThat(enviar("POST", "/" + id + "/retiro", "{\"versionEsperada\":\"1\"}").statusCode()).isEqualTo(200);
		assertThat(codigo(enviar("POST", lista + "/borrador", null))).isEqualTo("409 LISTA_INCOMPLETA");
	}

	/** Una sola lectura dice en qué temporadas hay plantillas, de qué tipo y solo de la propia escuela. */
	@Test
	void informaEnQueTemporadasHayPlantillas() throws Exception {
		assertThat(texto(enviar("GET", "/disponibles", null))).isEqualTo("[]");
		var d = new DatosDb(jdbc);
		UUID actual = temporada;
		String propia = sesion;
		assertThat(cargar("", partes("NACIONAL", PlantillasDePrueba.oficial())).statusCode()).isEqualTo(201);
		UUID anterior = d.temporada(escuela, 2026, false);
		temporada = anterior;
		assertThat(cargar("", partes("APM", PlantillasDePrueba.apmOficial())).statusCode()).isEqualTo(201);
		UUID otra = d.escuela("plantillas-ajena-" + UUID.randomUUID());
		UUID cuenta = d.admin(otra, "ajeno-" + UUID.randomUUID() + "@example.invalid", true);
		temporada = d.temporada(otra, 2027, true);
		sesion = tokens.emitir(cuenta, Rol.ADMIN, otra, null);
		assertThat(cargar("", partes("NACIONAL", PlantillasDePrueba.oficial())).statusCode()).isEqualTo(201);
		sesion = propia;

		var respuesta = enviar("GET", "/disponibles", null);

		assertThat(respuesta.statusCode()).isEqualTo(200);
		assertThat(respuesta.headers().firstValue("cache-control")).hasValueSatisfying(v -> assertThat(v).contains("no-store"));
		assertThat(JsonPath.<List<Map<String, String>>>read(texto(respuesta), "$")).containsExactlyInAnyOrder(
				Map.of("temporadaId", actual.toString(), "tipo", "NACIONAL"), Map.of("temporadaId", anterior.toString(), "tipo", "APM"));
	}

	@Test
	void loQueNoPasaLosControlesNoSeGuarda(CapturedOutput salida) throws Exception {
		byte[] oficial = PlantillasDePrueba.oficial();
		ANTIVIRUS.set("stream: Prueba-Sintetica FOUND\0");
		assertThat(codigo(cargar("", partes(oficial)))).isEqualTo("422 ARCHIVO_PELIGROSO");
		ANTIVIRUS.set("stream: ERROR\0");
		assertThat(codigo(cargar("", partes(oficial)))).startsWith("503 ");
		ANTIVIRUS.set(LIMPIO);
		var conDatos = cargar("", partes(PlantillasDePrueba.conDatos()));
		assertThat(codigo(conDatos)).isEqualTo("422 PLANTILLA_RECHAZADA");
		assertThat(texto(conDatos)).contains("DATOS_PERSONALES").doesNotContain("Inventada");
		assertThat(OBJETOS).isEmpty();
		// Si el almacenamiento falla, no queda una revisión sin archivo.
		ESTADO_STORAGE.set(500);
		assertThat(codigo(cargar("", partes(oficial)))).isEqualTo("503 ALMACEN_NO_DISPONIBLE");
		assertThat(jdbc.sql("SELECT count(*) FROM gestion_patin.lista_plantilla WHERE escuela_id = :e").param("e", escuela).query(Integer.class).single())
				.isZero();
		assertThat(auditoria()).singleElement().asString().startsWith("LISTA_PLANTILLA_RECHAZADA");
		assertThat(salida.getAll()).doesNotContain("Inventada");
	}

	/** Con la aplicación entera: la lista sale en la plantilla vigente y, si su archivo se alteró, no sale. */
	@Test
	void laListaUsaLaPlantillaVigente() throws Exception {
		UUID competencia = ListaExportable.crear(fuente, jdbc, admin, temporada, com.banfieldpatin.backend.competencias.TipoCompetencia.NACIONAL, 2);
		String lista = "/../../competencias/" + competencia + "/lista-buena-fe";
		assertThat(codigo(enviar("POST", lista + "/borrador", null))).isEqualTo("409 LISTA_INCOMPLETA");
		String id = JsonPath.read(texto(cargar("", partes(PlantillasDePrueba.sintetica(5)))), "$.id");
		enviar("POST", "/" + id + "/prueba", null);
		assertThat(enviar("POST", "/" + id + "/activacion", "{\"versionEsperada\":\"0\"}").statusCode()).isEqualTo(200);
		var borrador = enviar("POST", lista + "/borrador", null);
		assertThat(borrador.statusCode()).as(texto(borrador)).isEqualTo(200);
		assertThat(borrador.body()).startsWith('P', 'K');
		OBJETOS.values().forEach(b -> b[10] ^= 1);
		assertThat(codigo(enviar("POST", lista + "/borrador", null))).isEqualTo("409 PLANTILLA_DANIADA");
	}

	@Test
	void soloAdmiteLasTresPartesUnaVezCadaUna() throws Exception {
		byte[] oficial = PlantillasDePrueba.oficial();
		String completas = partes(oficial);
		for (String extra : List.of(parte("tipo", "NACIONAL"), parte("nota", "x"), parte("temporadaId", temporada.toString()))) {
			assertThat(codigo(cargar("", extra + completas))).as(extra).isEqualTo("400 SOLICITUD_INVALIDA");
		}
		assertThat(codigo(cargar("?tipo=APM", completas))).isEqualTo("400 SOLICITUD_INVALIDA");
		for (String faltan : List.of(archivo(oficial), parte("tipo", "NACIONAL") + archivo(oficial), parte("temporadaId", temporada.toString()) + parte("tipo", "NACIONAL"),
				parte("temporadaId", temporada.toString()) + parte("tipo", "OTRO") + archivo(oficial))) {
			assertThat(cargar("", faltan).statusCode()).isEqualTo(400);
		}
		assertThat(OBJETOS).isEmpty();
	}

	private String partes(byte[] bytes) {
		return partes("NACIONAL", bytes);
	}

	private String partes(String tipo, byte[] bytes) {
		return parte("temporadaId", temporada.toString()) + parte("tipo", tipo) + archivo(bytes);
	}

	private static String parte(String nombre, String valor) {
		return "--limite\r\nContent-Disposition: form-data; name=\"" + nombre + "\"\r\n\r\n" + valor + "\r\n";
	}

	/** Latin-1 conserva cada byte. */
	private static String archivo(byte[] bytes) {
		return "--limite\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"" + NOMBRE
				+ "\"\r\nContent-Type: application/octet-stream\r\n\r\n" + new String(bytes, StandardCharsets.ISO_8859_1) + "\r\n";
	}

	private HttpResponse<byte[]> cargar(String consulta, String partes) throws Exception {
		var cuerpo = new ByteArrayOutputStream();
		cuerpo.write((partes + "--limite--\r\n").getBytes(StandardCharsets.ISO_8859_1));
		return http.send(pedido(consulta).header("Content-Type", "multipart/form-data; boundary=limite")
				.POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo.toByteArray())).build(), HttpResponse.BodyHandlers.ofByteArray());
	}

	private HttpResponse<byte[]> enviar(String metodo, String ruta, String json) throws Exception {
		return http.send(pedido(ruta).header("Content-Type", "application/json")
				.method(metodo, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json)).build(),
				HttpResponse.BodyHandlers.ofByteArray());
	}

	private HttpRequest.Builder pedido(String ruta) throws Exception {
		var csrf = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf")).build(), HttpResponse.BodyHandlers.ofString());
		String cookie = csrf.headers().allValues("set-cookie").stream().map(s -> s.split(";", 2)[0]).filter(s -> s.startsWith("XSRF-TOKEN=")).findFirst()
				.orElseThrow();
		return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + RUTA + ruta).normalize()).header("Cookie", "BP_SESION=" + sesion + "; " + cookie)
				.header(JsonPath.read(csrf.body(), "$.headerName"), cookie.substring(cookie.indexOf('=') + 1));
	}

	private List<String> auditoria() {
		return jdbc.sql("SELECT accion || detalle::text FROM gestion_patin.auditoria WHERE escuela_id = :e AND accion LIKE 'LISTA_PLANTILLA%' ORDER BY id")
				.param("e", escuela).query(String.class).list();
	}

	private static String texto(HttpResponse<byte[]> r) {
		return new String(r.body(), StandardCharsets.UTF_8);
	}

	private static String codigo(HttpResponse<byte[]> r) {
		return r.statusCode() + " " + JsonPath.read(texto(r), "$.codigo");
	}
}
