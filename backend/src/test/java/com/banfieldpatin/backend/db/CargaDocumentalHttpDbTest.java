package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.*;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import com.banfieldpatin.backend.usuarios.Rol;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;

/** Demostración HTTP real, base exclusiva PG17 y proveedores exclusivamente sintéticos. */
@Tag("db")
@ActiveProfiles({"test", "e2e"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@org.springframework.test.annotation.DirtiesContext(
    classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@org.springframework.context.annotation.Import(CargaDocumentalHttpDbTest.RelojPrueba.class)
@org.junit.jupiter.api.extension.ExtendWith(
    org.springframework.boot.test.system.OutputCaptureExtension.class)
class CargaDocumentalHttpDbTest {
  static final String BASE = PostgresDescartable.crearBase("carga_http");
  static final HttpServer STORAGE;
  static final ServerSocket SCANNER;
  static final AtomicInteger POSTS = new AtomicInteger();
  static final AtomicReference<String> RESPUESTA = new AtomicReference<>("stream: OK\0");
  static final AtomicReference<Runnable> HOOK_STORAGE = new AtomicReference<>(() -> {}),
      HOOK_SCANNER = new AtomicReference<>(() -> {});
  static final AtomicInteger ESTADO_STORAGE = new AtomicInteger(200);
  /** HEAD autenticado de inspección: "existe", "ausente", "error" o "lento" (supera el plazo). */
  static final AtomicReference<String> MODO_HEAD = new AtomicReference<>("ausente");
  static final AtomicLong TAMANIO_HEAD = new AtomicLong();
  static final AtomicInteger HEADS = new AtomicInteger();
  static final AtomicInteger INFOS = new AtomicInteger();
  /** Si no es null, /object/info responde según este modo y no según MODO_HEAD. */
  static final AtomicReference<String> MODO_INFO = new AtomicReference<>();
  /**
   * Credencial sintética con forma de JWT de servicio (U7c: solo una credencial de servicio puede
   * confirmar ausencia). El doble no verifica la firma; "solo-sintetico-storage" sigue siendo la
   * marca que las pruebas buscan en los logs.
   */
  static final String CREDENCIAL_STORAGE =
      java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"HS256\"}".getBytes())
          + "."
          + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"role\":\"service_role\"}".getBytes())
          + ".solo-sintetico-storage";
  static final AtomicReference<Runnable> HOOK_HEAD = new AtomicReference<>(() -> {});
  static final Path TEMPORAL;
  static final AtomicLong DESFASE = new AtomicLong();

  @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
  static class RelojPrueba {
    @org.springframework.context.annotation.Bean
    @org.springframework.context.annotation.Primary
    java.time.Clock relojPrueba() {
      return new java.time.Clock() {
        @Override
        public java.time.ZoneId getZone() {
          return java.time.ZoneOffset.UTC;
        }

        @Override
        public java.time.Clock withZone(java.time.ZoneId z) {
          return this;
        }

        @Override
        public java.time.Instant instant() {
          return java.time.Instant.now().plusSeconds(DESFASE.get());
        }
      };
    }
  }

  static {
    try {
      TEMPORAL = Files.createTempDirectory("carga-http-");
      STORAGE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      STORAGE.createContext(
          "/storage/v1/",
          x -> {
            String path = x.getRequestURI().getPath();
            String body;
            if (x.getRequestMethod().equals("HEAD")) {
              HEADS.incrementAndGet();
              HOOK_HEAD.get().run();
              String modo = MODO_HEAD.get();
              if (modo.equals("lento"))
                try {
                  Thread.sleep(3500);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
              if (modo.equals("existe") || modo.equals("lento")) {
                x.getResponseHeaders().set("Content-Type", "image/png");
                x.getResponseHeaders().set("Content-Length", Long.toString(TAMANIO_HEAD.get()));
                x.sendResponseHeaders(200, -1);
              } else x.sendResponseHeaders(modo.equals("ausente") ? 404 : 500, -1);
              x.close();
              return;
            }
            if (x.getRequestMethod().equals("GET") && path.contains("/object/info/")) {
              // U7c: estado del objeto con el formato verificado contra el Storage real.
              INFOS.incrementAndGet();
              String modo = MODO_INFO.get() != null ? MODO_INFO.get() : MODO_HEAD.get();
              int codigo = modo.equals("ausente") ? 400 : modo.equals("existe") ? 200 : 500;
              byte[] b =
                  (modo.equals("ausente")
                          ? "{\"statusCode\":\"404\",\"error\":\"not_found\",\"message\":\"Object not found\",\"code\":\"NoSuchKey\"}"
                          : "{\"id\":\"sintetico\"}")
                      .getBytes(StandardCharsets.UTF_8);
              x.getResponseHeaders().set("Content-Type", "application/json");
              x.sendResponseHeaders(codigo, b.length);
              x.getResponseBody().write(b);
              x.close();
              return;
            }
            if (x.getRequestMethod().equals("GET")) {
              body = "{\"id\":\"privado\",\"public\":false}";
            } else {
              POSTS.incrementAndGet();
              x.getRequestBody().readAllBytes();
              HOOK_STORAGE.get().run();
              body = "{\"Key\":\"" + path.substring(path.indexOf("object/") + 7) + "\"}";
            }
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", "application/json");
            x.sendResponseHeaders(
                x.getRequestMethod().equals("GET") ? 200 : ESTADO_STORAGE.get(), b.length);
            x.getResponseBody().write(b);
            x.close();
          });
      STORAGE.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
      STORAGE.start();
      SCANNER = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
      Thread.ofVirtual()
          .start(
              () -> {
                while (!SCANNER.isClosed())
                  try {
                    var socket = SCANNER.accept();
                    Thread.ofVirtual()
                        .start(
                            () -> {
                              try (socket;
                                  var in = new DataInputStream(socket.getInputStream())) {
                                if (!Arrays.equals(in.readNBytes(10), "zINSTREAM\0".getBytes()))
                                  throw new IOException();
                                int n;
                                while ((n = in.readInt()) != 0) {
                                  if (n < 0 || n > 8192) throw new IOException();
                                  in.readNBytes(n);
                                }
                                HOOK_SCANNER.get().run();
                                socket
                                    .getOutputStream()
                                    .write(RESPUESTA.get().getBytes(StandardCharsets.US_ASCII));
                              } catch (Exception ignored) {
                              }
                            });
                  } catch (IOException ignored) {
                  }
              });
    } catch (IOException ex) {
      throw new ExceptionInInitializerError(ex);
    }
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () -> PostgresDescartable.urlDeBase(BASE));
    r.add("spring.datasource.username", PostgresDescartable::usuario);
    r.add("spring.datasource.password", PostgresDescartable::clave);
    r.add("spring.flyway.enabled", () -> true);
    r.add("banfield.documentos.carga.habilitada", () -> true);
    r.add("banfield.empadronamiento.habilitado", () -> true);
    r.add("banfield.cuentas.gestion-habilitada", () -> true);
    r.add("banfield.documentos.carga.temporales", () -> TEMPORAL.toString());
    r.add("banfield.documentos.carga.scanner-puerto", SCANNER::getLocalPort);
    r.add("banfield.documentos.carga.scanner-plazo", () -> "PT8S");
    r.add("banfield.documentos.storage.habilitado", () -> true);
    r.add(
        "banfield.documentos.storage.url",
        () -> "http://127.0.0.1:" + STORAGE.getAddress().getPort());
    r.add("banfield.documentos.storage.bucket", () -> "privado");
    r.add("banfield.documentos.storage.credencial", () -> CREDENCIAL_STORAGE);
    r.add("banfield.documentos.storage.respuesta", () -> "PT2S");
  }

  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
  com.banfieldpatin.backend.compartido.auditoria.AuditoriaService auditoria;

  @Autowired javax.sql.DataSource fuente;
  @Autowired com.banfieldpatin.backend.familias.vinculos.VinculoAdminService vinculosAdmin;
  @Autowired JdbcClient jdbc;
  @Autowired ServicioTokens tokens;
  @LocalServerPort int puerto;
  UUID escuela, familia, usuario, atleta;
  String token;

  @BeforeEach
  void datos() {
    DESFASE.set(0);
    POSTS.set(0);
    ESTADO_STORAGE.set(200);
    RESPUESTA.set("stream: OK\0");
    HOOK_STORAGE.set(() -> {});
    HOOK_SCANNER.set(() -> {});
    MODO_HEAD.set("ausente");
    TAMANIO_HEAD.set(0);
    HEADS.set(0);
    INFOS.set(0);
    MODO_INFO.set(null);
    HOOK_HEAD.set(() -> {});
    var d = new DatosDb(jdbc);
    escuela = d.escuela("carga-" + UUID.randomUUID());
    familia = d.familia(escuela, "Familia sintética", true);
    usuario = d.usuarioFamilia(escuela, familia, "sintetico@example.invalid");
    atleta = d.deportista(escuela, "SINTETICO", "Prueba", "Atleta");
    d.vinculo(
        escuela,
        familia,
        atleta,
        "ACTIVO",
        true,
        d.admin(escuela, "admin-sintetico@example.invalid", true));
    token = tokens.emitir(usuario, Rol.FAMILIA, escuela, familia);
  }

  @AfterAll
  void cerrar() throws Exception {
    STORAGE.stop(0);
    SCANNER.close();
    if (fuente instanceof com.zaxxer.hikari.HikariDataSource pool) pool.close();
    PostgresDescartable.eliminarBase(BASE);
    try (var files = Files.walk(TEMPORAL)) {
      for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
    }
  }

  static byte[] png() throws Exception {
    var out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  HttpResponse<String> cargar(UUID key, byte[] bytes) throws Exception {
    return cargar(key, bytes, token, true);
  }

  HttpResponse<String> cargar(UUID key, byte[] bytes, String sesion, boolean csrf)
      throws Exception {
    return cargarArchivo(key, bytes, sesion, csrf, "sintetico.png", "image/png", "OTRO");
  }

  HttpResponse<String> cargarArchivo(
      UUID key, byte[] bytes, String sesion, boolean csrf, String nombre, String mime, String tipo)
      throws Exception {
    return cargarArchivo(key, bytes, sesion, csrf, nombre, mime, tipo, "");
  }

  /** {@code partesExtra}: partes multipart ya serializadas que van después de {@code tipo} (U21: apto físico). */
  HttpResponse<String> cargarArchivo(
      UUID key,
      byte[] bytes,
      String sesion,
      boolean csrf,
      String nombre,
      String mime,
      String tipo,
      String partesExtra)
      throws Exception {
    var client = HttpClient.newHttpClient();
    var c =
        client.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    String value = JsonPath.read(c.body(), "$.token"),
        header = JsonPath.read(c.body(), "$.headerName");
    String cookie =
        c.headers().allValues("set-cookie").stream()
            .map(s -> s.split(";", 2)[0])
            .filter(s -> s.startsWith("XSRF-TOKEN="))
            .findFirst()
            .orElseThrow();
    String boundary = "sintetico-boundary";
    var body = new ByteArrayOutputStream();
    body.write(
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"tipo\"\r\n\r\n"
                + tipo
                + "\r\n"
                + partesExtra
                + "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\""
                + nombre
                + "\"\r\nContent-Type: "
                + mime
                + "\r\n\r\n")
            .getBytes());
    body.write(bytes);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes());
    var request =
        HttpRequest.newBuilder(
                URI.create(
                    "http://127.0.0.1:"
                        + puerto
                        + "/api/familia/deportistas/"
                        + atleta
                        + "/documentos"))
            .timeout(java.time.Duration.ofSeconds(20))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Idempotency-Key", key.toString())
            .header("Cookie", cookie + "; BP_SESION=" + sesion);
    if (csrf) request.header(header, cookie.substring(cookie.indexOf('=') + 1));
    return client.send(
        request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  int documentos() {
    return jdbc.sql("SELECT count(*) FROM gestion_patin.documento WHERE escuela_id=:e")
        .param("e", escuela)
        .query(Integer.class)
        .single();
  }

  static final String EN_CURSO = "\"codigo\":\"OPERACION_EN_CURSO\"";
  static final String NO_REPETIBLE = "\"codigo\":\"OPERACION_NO_REPETIBLE\"";

  String fase(UUID key) {
    return jdbc.sql(
            "SELECT estado FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                + " idempotencia=:k")
        .param("e", escuela)
        .param("k", key)
        .query(String.class)
        .single();
  }

  void sinFugas(HttpResponse<String> r) {
    assertThat(r.body())
        .doesNotContain(
            "privado", "storage", "solo-sintetico", "sintetico.png", "sha256", "reserva_hasta");
    assertThat(r.headers().firstValue("cache-control").orElse("")).contains("no-store");
  }

  @Test
  void cargaConfirmadaVisiblePorD1YRepeticionSinDuplicado() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    var a = cargar(key, file);
    assertThat(a.statusCode()).as(a.body()).isEqualTo(201);
    sinFugas(a);
    assertThat(JsonPath.<String>read(a.body(), "$.estado")).isEqualTo("CARGADO");
    var b = cargar(key, file);
    assertThat(b.statusCode()).as(b.body()).isEqualTo(200);
    assertThat(JsonPath.<String>read(b.body(), "$.id"))
        .isEqualTo(JsonPath.<String>read(a.body(), "$.id"));
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    var get =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create(
                            "http://127.0.0.1:"
                                + puerto
                                + "/api/familia/deportistas/"
                                + atleta
                                + "/documentos"))
                    .header("Cookie", "BP_SESION=" + token)
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(get.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<Integer>read(get.body(), "$.totalElementos")).isEqualTo(1);
    sinFugas(get);
  }

  @Test
  void csrfPermaneceObligatorio() throws Exception {
    assertThat(cargar(UUID.randomUUID(), png(), token, false).statusCode()).isEqualTo(403);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void familiaAjenaYVinculoRevocadoNoInicianTransferencia() throws Exception {
    var d = new DatosDb(jdbc);
    UUID f = d.familia(escuela, "Otra sintética", true),
        u = d.usuarioFamilia(escuela, f, "otro@example.invalid");
    assertThat(
            cargar(UUID.randomUUID(), png(), tokens.emitir(u, Rol.FAMILIA, escuela, f), true)
                .statusCode())
        .isEqualTo(404);
    jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO' WHERE deportista_id=:d")
        .param("d", atleta)
        .update();
    assertThat(cargar(UUID.randomUUID(), png()).statusCode()).isEqualTo(404);
    assertThat(POSTS.get()).isZero();
    assertThat(documentos()).isZero();
  }

  @Test
  void archivoInvalidoNoPublica() throws Exception {
    assertThat(cargar(UUID.randomUUID(), "no es PNG".getBytes()).statusCode()).isEqualTo(422);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void scannerDetectaYFallaCerrado() throws Exception {
    RESPUESTA.set("stream: Firma-Sintetica FOUND\0");
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(422);
    sinFugas(r);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
    RESPUESTA.set("stream: fallo interno ERROR\0");
    r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
    sinFugas(r);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void storageInciertoNoSeReenviaNiBorra() throws Exception {
    ESTADO_STORAGE.set(503);
    var key = UUID.randomUUID();
    byte[] file = png();
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
    assertThat(fase(key)).isEqualTo("RECONCILIANDO");
    assertThat(documentos()).isZero();
    var reintento = cargar(key, file);
    assertThat(reintento.statusCode()).isEqualTo(409);
    // Tras un resultado incierto la reserva sigue acotada y activa: transitorio, se reintenta con la misma clave.
    assertThat(reintento.body()).contains(EN_CURSO);
    assertThat(POSTS.get()).isEqualTo(1);
    sinFugas(r);
  }

  @Test
  void revocacionConfirmadaDuranteTransferenciaImpidePublicar() throws Exception {
    // U11-A: la revocacion real del ADMIN, con la revision de vinculos vigente, confirmada durante la transferencia.
    HOOK_STORAGE.set(this::revocarConRevisionVigente);
    var key = UUID.randomUUID();
    var r = cargar(key, png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
    assertThat(revisionVinculos()).as("la revocacion se confirmo y avanzo la revision").isEqualTo(1);
    assertThat(documentos()).isZero();
    // U5: sin acceso al publicar es un conflicto permanente; se cierra sin publicar el objeto.
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(POSTS.get()).isEqualTo(1);
  }

  /** Revocacion del ADMIN por el servicio real con la revision vigente (como un cliente que acaba de leerla). */
  private void revocarConRevisionVigente() {
    UUID admin = new DatosDb(jdbc).admin(escuela, "admin-revoca@example.invalid", true);
    vinculosAdmin.revocar(
        new com.banfieldpatin.backend.seguridad.UsuarioAutenticado(admin, escuela, null, Rol.ADMIN),
        familia,
        atleta,
        revisionVinculos(),
        com.banfieldpatin.backend.compartido.web.DatosSolicitud.NINGUNA);
  }

  private long revisionVinculos() {
    return jdbc.sql("SELECT version_vinculos FROM gestion_patin.deportista WHERE id=:d")
        .param("d", atleta)
        .query(Long.class)
        .single();
  }

  @Test
  void dosSolicitudesConLaMismaClaveNoDuplican() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          entered.countDown();
          try {
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    var key = UUID.randomUUID();
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var first = pool.submit(() -> cargar(key, file));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      var second = cargar(key, file);
      release.countDown();
      assertThat(second.statusCode()).as(second.body()).isEqualTo(409);
      assertThat(second.body()).contains(EN_CURSO);
      assertThat(first.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      assertThat(documentos()).isEqualTo(1);
      assertThat(POSTS.get()).isEqualTo(1);
    } finally {
      release.countDown();
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"jpeg", "pdf"})
  void cargaCompletaDeLosOtrosFormatos(String formato) throws Exception {
    byte[] bytes;
    if (formato.equals("pdf"))
      try (var d = new org.apache.pdfbox.pdmodel.PDDocument();
          var b = new ByteArrayOutputStream()) {
        d.addPage(new org.apache.pdfbox.pdmodel.PDPage());
        d.save(b);
        bytes = b.toByteArray();
      }
    else {
      var b = new ByteArrayOutputStream();
      ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", b);
      bytes = b.toByteArray();
    }
    var r =
        cargarArchivo(
            UUID.randomUUID(),
            bytes,
            token,
            true,
            "sintetico." + formato,
            formato.equals("pdf") ? "application/pdf" : "image/jpeg",
            "OTRO");
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(documentos()).isEqualTo(1);
    sinFugas(r);
  }

  @Test
  void dniExistenteNoSeReemplazaNiIniciaOtraTransferencia() throws Exception {
    byte[] file = png();
    var key = UUID.randomUUID();
    var a =
        cargarArchivo(
            key, file, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(a.statusCode()).as(a.body()).isEqualTo(201);
    assertThat(
            cargarArchivo(
                    key, file, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE")
                .statusCode())
        .isEqualTo(200);
    var b =
        cargarArchivo(
            UUID.randomUUID(),
            file,
            token,
            true,
            "sintetico.png",
            "image/png",
            "DNI_DEPORTISTA_FRENTE");
    assertThat(b.statusCode()).as(b.body()).isEqualTo(409);
    assertThat(b.body()).contains(NO_REPETIBLE);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
  }

  /**
   * U21-BIS C0: ADMIN quita el acceso Y lo devuelve mientras la carga transfiere. La sesión que inició la carga quedó
   * revocada: la publicación posterior no la revive (aunque la cuenta vuelva a estar activa) y no se crea documento.
   */
  @Test
  void quitarYDevolverElAccesoDuranteLaTransferenciaImpidePublicar() throws Exception {
    var cuentas = contexto.getBean(com.banfieldpatin.backend.usuarios.cuentas.CuentasFamiliaAdminService.class);
    var admin =
        new com.banfieldpatin.backend.seguridad.UsuarioAutenticado(
            new DatosDb(jdbc).admin(escuela, "admin-cuentas-" + UUID.randomUUID() + "@example.invalid", true),
            escuela,
            null,
            Rol.ADMIN);
    var datos = new com.banfieldpatin.backend.compartido.web.DatosSolicitud(null, null);
    HOOK_STORAGE.set(
        () -> {
          cuentas.desactivar(admin, familia, usuario, datos);
          cuentas.reactivar(admin, familia, usuario, datos);
        });
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(401);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(jdbc.sql("SELECT activo FROM gestion_patin.usuario WHERE id = :u").param("u", usuario)
        .query(Boolean.class).single()).isTrue();
  }

  /**
   * Desactivar Y reactivar la familia (o la escuela) mientras la carga transfiere: la sesión que la inició queda revocada
   * (V20) y la publicación posterior no la revive, aunque todo vuelva a estar activo.
   */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"familia", "escuela"})
  void desactivarYReactivarDuranteTransferenciaNoReviveLaCarga(String entidad) throws Exception {
    HOOK_STORAGE.set(
        () -> {
          var d = new DatosDb(jdbc);
          if (entidad.equals("familia")) {
            d.desactivarFamilia(familia);
            d.reactivarFamilia(familia);
          } else {
            d.desactivarEscuela(escuela);
            d.reactivarEscuela(escuela);
          }
        });
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(401);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
    // La cuenta de la prueba sigue activa pero su versión creció: hay que ingresar de nuevo.
    token = tokens.emitir(usuario, Rol.FAMILIA, escuela, familia, jdbc.sql(
        "SELECT version_sesion FROM gestion_patin.usuario WHERE id = :u").param("u", usuario).query(Long.class).single());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"usuario", "familia", "escuela"})
  void desactivacionDuranteTransferenciaImpidePublicar(String entidad) throws Exception {
    HOOK_STORAGE.set(
        () -> {
          var d = new DatosDb(jdbc);
          switch (entidad) {
            case "usuario" -> d.desactivarUsuario(usuario);
            case "familia" -> d.desactivarFamilia(familia);
            default -> d.desactivarEscuela(escuela);
          }
        });
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(401);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void revocacionDuranteScannerNoIniciaStorageNiRetieneTransaccion() throws Exception {
    // U11-A: la revocacion real del ADMIN (con revision) no espera ningun bloqueo de la carga durante el analisis.
    HOOK_SCANNER.set(this::revocarConRevisionVigente);
    var key = UUID.randomUUID();
    var r = cargar(key, png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
    assertThat(revisionVinculos()).as("la revocacion se confirmo y avanzo la revision").isEqualTo(1);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(POSTS.get()).isZero();
    assertThat(documentos()).isZero();
  }

  @Test
  void timeoutStoragePreservaRegistroAunqueLlegueRespuestaTardia() throws Exception {
    var bloqueado = new CountDownLatch(1);
    var liberar = new CountDownLatch(1);
    HOOK_STORAGE.set(
        () -> {
          bloqueado.countDown();
          try {
            liberar.await(8, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
    var key = UUID.randomUUID();
    try {
      var r = cargar(key, png());
      assertThat(bloqueado.getCount()).isZero();
      assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
      assertThat(fase(key)).isEqualTo("RECONCILIANDO");
      assertThat(documentos()).isZero();
      assertThat(POSTS.get()).isEqualTo(1);
    } finally {
      liberar.countDown();
    }
  }

  @Test
  void trabajadorConVersionPerdidaNoPublicaTrasRespuestaTardia() throws Exception {
    HOOK_STORAGE.set(
        () ->
            jdbc.sql(
                    "UPDATE gestion_patin.operacion_carga_documental SET"
                        + " reserva_hasta=clock_timestamp()-interval '1 second',version=version+1"
                        + " WHERE escuela_id=:e AND estado='TRANSFIRIENDO'")
                .param("e", escuela)
                .update());
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void falloDeAuditoriaReviertePublicacionSinBorrarObjeto(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    org.mockito.Mockito.doAnswer(
            inv -> {
              var e =
                  inv.getArgument(
                      0, com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria.class);
              if (e.accion()
                  == com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria
                      .DOCUMENTO_CARGADO)
                throw new org.springframework.dao.DataAccessResourceFailureException(
                    "SENSIBLE-SINTETICO-NO-LOG");
              return inv.callRealMethod();
            })
        .when(auditoria)
        .registrar(org.mockito.ArgumentMatchers.any());
    var key = UUID.randomUUID();
    var r = cargar(key, png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
    assertThat(documentos()).isZero();
    // U5: fallo transitorio con el objeto confirmado: conserva ALMACENADA y libera la reserva.
    assertThat(fase(key)).isEqualTo("ALMACENADA");
    assertThat(reservaLibre(key)).isTrue();
    assertThat(POSTS.get()).isEqualTo(1);
    sinFugas(r);
    assertThat(out.getAll())
        .doesNotContain(
            "SENSIBLE-SINTETICO-NO-LOG", token, "solo-sintetico-storage", "sintetico.png");
  }

  @Test
  void commitConfirmadoConRespuestaInciertaSeRecuperaPorIdempotencia() throws Exception {
    org.mockito.Mockito.doAnswer(
            inv -> {
              var result = inv.callRealMethod();
              var e =
                  inv.getArgument(
                      0, com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria.class);
              if (e.accion()
                  == com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria
                      .DOCUMENTO_CARGADO)
                org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                          @Override
                          public void afterCommit() {
                            throw new org.springframework.dao.DataAccessResourceFailureException(
                                "Commit sintético confirmado sin respuesta");
                          }
                        });
              return result;
            })
        .when(auditoria)
        .registrar(org.mockito.ArgumentMatchers.any());
    var key = UUID.randomUUID();
    byte[] file = png();
    var a = cargar(key, file);
    assertThat(a.statusCode()).as(a.body()).isEqualTo(503);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    var b = cargar(key, file);
    assertThat(b.statusCode()).as(b.body()).isEqualTo(200);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND"
                        + " accion='DOCUMENTO_CARGADO'")
                .param("e", escuela)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void mismoIdempotencyKeyConOtroContextoNoDuplica() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    assertThat(cargar(key, file).statusCode()).isEqualTo(201);
    assertThat(
            cargarArchivo(
                    key, file, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_DORSO")
                .statusCode())
        .isEqualTo(409);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void expiracionDuranteTransferenciaImpidePublicar() throws Exception {
    HOOK_STORAGE.set(() -> DESFASE.set(86400));
    var r = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(401);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void limiteRealDelServletNoPublicaNiEscanea() throws Exception {
    var r = cargar(UUID.randomUUID(), new byte[5000001]);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(413);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
    sinFugas(r);
  }

  /** PNG válido completado con un chunk auxiliar tEXt hasta medir exactamente {@code total} bytes. */
  static byte[] pngDeTamanio(int total) throws Exception {
    byte[] base = png();
    int iend = base.length - 12;
    byte[] contenido = new byte[total - base.length - 12];
    Arrays.fill(contenido, (byte) 'a');
    byte[] clave = "Comment\0".getBytes(StandardCharsets.ISO_8859_1);
    System.arraycopy(clave, 0, contenido, 0, clave.length);
    byte[] tipo = "tEXt".getBytes(StandardCharsets.US_ASCII);
    var crc = new java.util.zip.CRC32();
    crc.update(tipo);
    crc.update(contenido);
    var salida = new ByteArrayOutputStream();
    var datos = new DataOutputStream(salida);
    datos.write(base, 0, iend);
    datos.writeInt(contenido.length);
    datos.write(tipo);
    datos.write(contenido);
    datos.writeInt((int) crc.getValue());
    datos.write(base, iend, 12);
    return salida.toByteArray();
  }

  @Test
  void limitePorDefectoAdmiteCincoMegabytesYRechazaElByteSiguiente() throws Exception {
    byte[] limite = pngDeTamanio(5_000_000), excedido = pngDeTamanio(5_000_001);
    assertThat(limite).hasSize(5_000_000);
    assertThat(excedido).hasSize(5_000_001);
    var r = cargar(UUID.randomUUID(), excedido);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(413);
    assertThat(POSTS.get()).isZero();
    sinFugas(r);
    var a = cargar(UUID.randomUUID(), limite);
    assertThat(a.statusCode()).as(a.body()).isEqualTo(201);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
  }

  @Test
  void capacidadAcotadaRechazaSinEncolarOtroArchivo() throws Exception {
    var entraron = new CountDownLatch(2);
    var liberar = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          entraron.countDown();
          try {
            if (!liberar.await(6, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var a = pool.submit(() -> cargar(UUID.randomUUID(), file));
      var b = pool.submit(() -> cargar(UUID.randomUUID(), file));
      assertThat(entraron.await(5, TimeUnit.SECONDS)).isTrue();
      var c = cargar(UUID.randomUUID(), file);
      assertThat(c.statusCode()).as(c.body()).isEqualTo(429);
      liberar.countDown();
      assertThat(a.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      assertThat(b.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      assertThat(documentos()).isEqualTo(2);
    } finally {
      liberar.countDown();
    }
  }

  @Test
  void publicacionMantieneElBloqueoComunHastaConfirmarAuditoria() throws Exception {
    var publicando = new CountDownLatch(1);
    var liberar = new CountDownLatch(1);
    org.mockito.Mockito.doAnswer(
            inv -> {
              var result = inv.callRealMethod();
              var evento =
                  inv.getArgument(
                      0, com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria.class);
              if (evento.accion()
                  == com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria
                      .DOCUMENTO_CARGADO) {
                publicando.countDown();
                if (!liberar.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
              }
              return result;
            })
        .when(auditoria)
        .registrar(org.mockito.ArgumentMatchers.any());
    UUID admin = new DatosDb(jdbc).admin(escuela, "admin-concurrente@example.invalid", true);
    var identidad =
        new com.banfieldpatin.backend.seguridad.UsuarioAutenticado(admin, escuela, null, Rol.ADMIN);
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var carga = pool.submit(() -> cargar(UUID.randomUUID(), file));
      assertThat(publicando.await(5, TimeUnit.SECONDS)).isTrue();
      var revocacion =
          pool.submit(
              () ->
                  vinculosAdmin.revocar(
                      identidad,
                      familia,
                      atleta,
                      0L,
                      com.banfieldpatin.backend.compartido.web.DatosSolicitud.NINGUNA));
      org.awaitility.Awaitility.await()
          .atMost(java.time.Duration.ofSeconds(1))
          .pollInterval(java.time.Duration.ofMillis(10))
          .until(
              () ->
                  jdbc.sql(
                              "SELECT count(*) FROM pg_stat_activity WHERE"
                                  + " datname=current_database() AND wait_event_type='Lock'")
                          .query(Integer.class)
                          .single()
                      > 0);
      assertThat(revocacion.isDone()).isFalse();
      liberar.countDown();
      assertThat(carga.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      // La revocacion espero el bloqueo comun de la carga (sin deadlock), comparo la revision bajo el bloqueo y la avanzo.
      assertThat(revocacion.get(10, TimeUnit.SECONDS).versionVinculos()).isEqualTo("1");
      assertThat(revisionVinculos()).isEqualTo(1);
      assertThat(documentos()).isEqualTo(1);
      assertThat(cargar(UUID.randomUUID(), file).statusCode()).isEqualTo(404);
    } finally {
      liberar.countDown();
    }
  }

  @Test
  void claveDeOperacionConOtroPropietarioNoSeReutiliza() throws Exception {
    UUID key = UUID.randomUUID();
    var datos = new DatosDb(jdbc);
    UUID tutor = datos.tutor(escuela, familia, "Tutor", "Sintético");
    jdbc.sql(
            "INSERT INTO"
                + " gestion_patin.operacion_carga_documental(escuela_id,solicitante_id,tutor_id,tipo,storage_bucket,objeto_id,idempotencia)"
                + " VALUES(:e,:u,:t,'OTRO','privado',:o,:k)")
        .param("e", escuela)
        .param("u", usuario)
        .param("t", tutor)
        .param("o", UUID.randomUUID())
        .param("k", key)
        .update();
    var r = cargar(key, png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE);
    assertThat(POSTS.get()).isZero();
    assertThat(documentos()).isZero();
    assertThat(fase(key)).isEqualTo("RESERVADA");
  }

  // ---- U4: recuperación de operaciones vencidas mediante CAS ----

  /**
   * Simula una operación que un proceso anterior dejó en {@code estado}: la crea como RESERVADA,
   * recorre las transiciones de V6 y, si {@code vencida}, renuncia a la reserva (lo único que el
   * trigger permite para adelantar el vencimiento). Equivale a una interrupción del proceso.
   */
  UUID operacionPrevia(UUID key, byte[] file, String estado, boolean vencida) throws Exception {
    return operacionPrevia(key, file, estado, vencida, "OTRO");
  }

  UUID operacionPrevia(UUID key, byte[] file, String estado, boolean vencida, String tipo)
      throws Exception {
    return operacionPrevia(key, file, estado, vencida, tipo, null);
  }

  UUID operacionPrevia(
      UUID key, byte[] file, String estado, boolean vencida, String tipo, UUID predecesor)
      throws Exception {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO gestion_patin.operacion_carga_documental(id,escuela_id,solicitante_id,deportista_id,tipo,
              storage_bucket,idempotencia,sha256_archivo,mime_type,tamanio_bytes,reserva_hasta,predecesor_id)
            VALUES(:id,:e,:u,:d,:tipo,'privado',:k,:sha,'image/png',:n,clock_timestamp()+interval '3 minutes',
              CAST(:pre AS uuid))
            """)
        .param("pre", predecesor)
        .param("id", id)
        .param("e", escuela)
        .param("u", usuario)
        .param("d", atleta)
        .param("k", key)
        .param("tipo", tipo)
        .param("sha", java.security.MessageDigest.getInstance("SHA-256").digest(file))
        .param("n", (long) file.length)
        .update();
    var camino =
        switch (estado) {
          case "RESERVADA" -> List.<String>of();
          case "TRANSFIRIENDO" -> List.of("TRANSFIRIENDO");
          case "ALMACENADA" -> List.of("TRANSFIRIENDO", "ALMACENADA");
          case "RECONCILIANDO" -> List.of("TRANSFIRIENDO", "RECONCILIANDO");
          case "CERRADA" -> List.of("CERRADA");
          default -> throw new IllegalArgumentException(estado);
        };
    for (String e : camino)
      jdbc.sql(
              "UPDATE gestion_patin.operacion_carga_documental SET estado=:s,version=version+1,"
                  + "reserva_hasta="
                  + (e.equals("CERRADA") ? "NULL" : "clock_timestamp()+interval '3 minutes'")
                  + " WHERE id=:id")
          .param("s", e)
          .param("id", id)
          .update();
    if (vencida && !estado.equals("CERRADA")) vencer(id);
    return id;
  }

  void vencer(UUID id) {
    assertThat(
            jdbc.sql(
                    "UPDATE gestion_patin.operacion_carga_documental SET version=version+1,"
                        + "reserva_hasta=clock_timestamp()-interval '1 second' WHERE id=:id")
                .param("id", id)
                .update())
        .isEqualTo(1);
  }

  long version(UUID key) {
    return jdbc.sql(
            "SELECT version FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                + " idempotencia=:k")
        .param("e", escuela)
        .param("k", key)
        .query(Long.class)
        .single();
  }

  int auditoriasDeCarga() {
    return jdbc.sql(
            "SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND"
                + " accion='DOCUMENTO_CARGADO'")
        .param("e", escuela)
        .query(Integer.class)
        .single();
  }

  static byte[] png(int lado) throws Exception {
    var out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  @Test
  void operacionCerradaConservaElConflictoDefinitivo() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "CERRADA", false);
    long antes = version(key);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE).doesNotContain("OPERACION_EN_CURSO");
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(version(key)).isEqualTo(antes);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
    sinFugas(r);
  }

  @Test
  void manifiestoDistinteConReservaActivaEsDefinitivoYNoEnCurso() throws Exception {
    var key = UUID.randomUUID();
    operacionPrevia(key, png(), "RESERVADA", false);
    long antes = version(key);
    var r = cargar(key, png(40));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE).doesNotContain("OPERACION_EN_CURSO");
    assertThat(version(key)).isEqualTo(antes);
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void reintentoConLaMismaClaveTrasLaReservaVencidaYaNoEstaEnCurso() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = operacionPrevia(key, file, "RESERVADA", false);
    assertThat(cargar(key, file).body()).contains(EN_CURSO);
    vencer(id);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    var repetida = cargar(key, file);
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"RESERVADA", "ALMACENADA", "TRANSFIRIENDO", "RECONCILIANDO"})
  void reservaActivaImpideQueOtraSolicitudSeApropie(String estado) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, estado, false);
    long antes = version(key);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(EN_CURSO).doesNotContain("OPERACION_NO_REPETIBLE");
    assertThat(fase(key)).isEqualTo(estado);
    assertThat(version(key)).isEqualTo(antes);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
    sinFugas(r);
  }

  @Test
  void reservadaVencidaTrasUnaInterrupcionSeRetomaYCompletaLaCarga(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = operacionPrevia(key, file, "RESERVADA", true);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(JsonPath.<String>read(r.body(), "$.id")).isEqualTo(id.toString());
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(out.getAll())
        .contains("Operación de carga retomada")
        .contains("operacion=" + id)
        .contains("estado=RESERVADA")
        .doesNotContain(token, "solo-sintetico-storage", "sintetico.png", atleta.toString());
    var repetida = cargar(key, file);
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void almacenadaVencidaSePublicaSinRepetirLaTransferencia() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = operacionPrevia(key, file, "ALMACENADA", true);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(JsonPath.<String>read(r.body(), "$.id")).isEqualTo(id.toString());
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).as("no se repite el POST a Storage").isZero();
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(
            jdbc.sql(
                    "SELECT d.storage_key = o.objeto_id::text FROM gestion_patin.documento d JOIN"
                        + " gestion_patin.operacion_carga_documental o ON o.documento_id=d.id"
                        + " WHERE o.id=:id")
                .param("id", id)
                .query(Boolean.class)
                .single())
        .isTrue();
  }

  @Test
  void reintentosConcurrentesSobreUnaReservaVencidaLaRetomanUnaSolaVez() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "RESERVADA", true);
    var escaneos = new AtomicInteger();
    var liberar = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          escaneos.incrementAndGet();
          try {
            if (!liberar.await(7, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    var salida = new CyclicBarrier(2);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<HttpResponse<String>> intento =
          () -> {
            salida.await(5, TimeUnit.SECONDS);
            return cargar(key, file);
          };
      var a = pool.submit(intento);
      var b = pool.submit(intento);
      // El perdedor responde en cuanto ve la reserva renovada; el ganador queda en el scanner.
      long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
      while (!(a.isDone() || b.isDone()) && System.nanoTime() < fin) Thread.sleep(20);
      var perdedor = a.isDone() ? a : b;
      var ganador = perdedor == a ? b : a;
      assertThat(perdedor.isDone()).isTrue();
      assertThat(perdedor.get().statusCode()).as(perdedor.get().body()).isEqualTo(409);
      assertThat(perdedor.get().body()).contains(EN_CURSO);
      // Mientras el ganador mantiene la reserva, los reintentos posteriores tampoco se apropian.
      var tardio = cargar(key, file);
      assertThat(tardio.statusCode()).as(tardio.body()).isEqualTo(409);
      assertThat(tardio.body()).contains(EN_CURSO);
      liberar.countDown();
      assertThat(ganador.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
    } finally {
      liberar.countDown();
    }
    assertThat(escaneos.get()).as("solo el ganador escanea").isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
  }

  @Test
  void reintentosConcurrentesSobreAlmacenadaVencidaPublicanUnaSolaVez() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "ALMACENADA", true);
    var salida = new CyclicBarrier(2);
    List<Integer> estados;
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<Integer> intento =
          () -> {
            salida.await(5, TimeUnit.SECONDS);
            return cargar(key, file).statusCode();
          };
      var a = pool.submit(intento);
      var b = pool.submit(intento);
      estados = List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
    }
    assertThat(estados).filteredOn(e -> e == 201).hasSize(1);
    assertThat(estados).allMatch(e -> e == 201 || e == 200 || e == 409);
    assertThat(documentos()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(POSTS.get()).isZero();
    assertThat(fase(key)).isEqualTo("PUBLICADA");
  }

  @Test
  void propietarioTardioPierdeElCasDespuesDeQueOtroRetomaLaOperacion(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    var primeraEntrada = new AtomicBoolean(true);
    var enScanner = new CountDownLatch(1);
    var liberar = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          if (!primeraEntrada.getAndSet(false)) return;
          enScanner.countDown();
          try {
            if (!liberar.await(7, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var lento = pool.submit(() -> cargar(key, file));
      assertThat(enScanner.await(5, TimeUnit.SECONDS)).isTrue();
      // El propietario sigue vivo, pero su reserva vence: vencida no implica terminado.
      UUID id =
          jdbc.sql(
                  "SELECT id FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                      + " idempotencia=:k")
              .param("e", escuela)
              .param("k", key)
              .query(UUID.class)
              .single();
      vencer(id);
      var reintento = cargar(key, file);
      assertThat(reintento.statusCode()).as(reintento.body()).isEqualTo(201);
      liberar.countDown();
      var tardio = lento.get(10, TimeUnit.SECONDS);
      assertThat(tardio.statusCode()).as(tardio.body()).isEqualTo(409);
      assertThat(out.getAll())
          .contains("operacion=" + id + " fase=iniciar")
          .contains("codigo=OPERACION_NO_REPETIBLE");
    } finally {
      liberar.countDown();
    }
    assertThat(POSTS.get()).as("el propietario tardío no transfiere").isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
  }

  @Autowired org.springframework.transaction.PlatformTransactionManager transacciones;

  /**
   * Vencimiento real, sin incrementar la versión: simula sólo el paso del tiempo. El trigger exige
   * versión+1 en cada UPDATE, así que se lo omite únicamente dentro de esta transacción de prueba.
   */
  void vencerSinCambiarVersion(UUID id) {
    new org.springframework.transaction.support.TransactionTemplate(transacciones)
        .executeWithoutResult(
            s -> {
              jdbc.sql("SET LOCAL session_replication_role = replica").update();
              assertThat(
                      jdbc.sql(
                              "UPDATE gestion_patin.operacion_carga_documental SET"
                                  + " reserva_hasta=clock_timestamp()-interval '1 second' WHERE id=:id")
                          .param("id", id)
                          .update())
                  .isEqualTo(1);
            });
  }

  @Test
  void propietarioTardioConReservaRealmenteVencidaPierdeElCasPorLaRetoma(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    var primeraEntrada = new AtomicBoolean(true);
    var enScanner = new CountDownLatch(1);
    var liberar = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          if (!primeraEntrada.getAndSet(false)) return;
          enScanner.countDown();
          try {
            if (!liberar.await(7, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    UUID id;
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var lento = pool.submit(() -> cargar(key, file));
      assertThat(enScanner.await(5, TimeUnit.SECONDS)).isTrue();
      id =
          jdbc.sql(
                  "SELECT id FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                      + " idempotencia=:k")
              .param("e", escuela)
              .param("k", key)
              .query(UUID.class)
              .single();
      long versionDelPropietario = version(key);
      vencerSinCambiarVersion(id);
      assertThat(version(key)).isEqualTo(versionDelPropietario);
      var reintento = cargar(key, file);
      assertThat(reintento.statusCode()).as(reintento.body()).isEqualTo(201);
      liberar.countDown();
      var tardio = lento.get(10, TimeUnit.SECONDS);
      assertThat(tardio.statusCode()).as(tardio.body()).isEqualTo(409);
    } finally {
      liberar.countDown();
    }
    assertThat(out.getAll())
        .contains("operacion=" + id + " fase=iniciar")
        .contains("operacion=" + id + " fase=cierre");
    assertThat(POSTS.get()).as("el propietario tardío no transfiere").isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
  }

  @Test
  void reintentoConManifiestoOContextoIncompatibleNoSeApropiaDeLaOperacion() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "RESERVADA", true);
    long antes = version(key);
    var otroArchivo = cargar(key, png(3));
    assertThat(otroArchivo.statusCode()).as(otroArchivo.body()).isEqualTo(409);
    var otroTipo =
        cargarArchivo(key, file, token, true, "sintetico.png", "image/png", "SOLICITUD_LICENCIA");
    assertThat(otroTipo.statusCode()).as(otroTipo.body()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("RESERVADA");
    assertThat(version(key)).as("no se renovó la reserva").isEqualTo(antes);
    assertThat(POSTS.get()).isZero();
    assertThat(documentos()).isZero();
  }

  @Test
  void operacionCerradaNuncaSeRetomaNiReutilizaSuObjeto() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "CERRADA", true);
    long antes = version(key);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(version(key)).isEqualTo(antes);
    assertThat(HEADS.get()).isZero();
    assertThat(POSTS.get()).isZero();
    assertThat(documentos()).isZero();
  }

  // ---- U5: reconciliación conservadora con Storage (nunca publica una transferencia incierta) ----

  boolean reservaLibre(UUID key) {
    return jdbc.sql(
            "SELECT reserva_hasta IS NOT NULL AND reserva_hasta <= clock_timestamp() FROM"
                + " gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND idempotencia=:k")
        .param("e", escuela)
        .param("k", key)
        .query(Boolean.class)
        .single();
  }

  UUID objeto(UUID key) {
    return jdbc.sql(
            "SELECT objeto_id FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                + " idempotencia=:k")
        .param("e", escuela)
        .param("k", key)
        .query(UUID.class)
        .single();
  }

  UUID operacion(UUID key) {
    return jdbc.sql(
            "SELECT id FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e AND"
                + " idempotencia=:k")
        .param("e", escuela)
        .param("k", key)
        .query(UUID.class)
        .single();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "TRANSFIRIENDO, existe, true",
    "TRANSFIRIENDO, ausente, true",
    "TRANSFIRIENDO, existe, false",
    "RECONCILIANDO, existe, true",
    "RECONCILIANDO, ausente, true"
  })
  void reconciliacionConExistenciaOAusenciaCierraSinPublicar(
      String estado, String modo, boolean mismoTamanio,
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = operacionPrevia(key, file, estado, true);
    MODO_HEAD.set(modo);
    // Un objeto de otro tamaño es incompatible; uno del mismo tamaño tampoco prueba integridad.
    TAMANIO_HEAD.set(mismoTamanio ? file.length : file.length + 1);
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    sinFugas(r);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(documentos()).isZero();
    assertThat(auditoriasDeCarga()).isZero();
    assertThat(POSTS.get()).as("no se reenvía").isZero();
    assertThat(HEADS.get()).isEqualTo(1);
    assertThat(out.getAll())
        .contains("operacion=" + id + " inspeccion=")
        .contains("resultado=CERRADA")
        .doesNotContain(token, "solo-sintetico-storage", "sintetico.png", atleta.toString());
    // Cerrada es terminal: la misma clave ya no consulta Storage ni se reabre.
    assertThat(cargar(key, file).statusCode()).isEqualTo(409);
    assertThat(HEADS.get()).isEqualTo(1);
    // El reintento correcto usa otra clave de idempotencia y un objeto nuevo, nunca el cerrado.
    var otraClave = UUID.randomUUID();
    var nueva = cargar(otraClave, file);
    assertThat(nueva.statusCode()).as(nueva.body()).isEqualTo(201);
    assertThat(objeto(otraClave)).isNotEqualTo(objeto(key));
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
  }

  @Test
  void resultadoInciertoOTardioConservaReconciliandoYEsReintentable() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "RECONCILIANDO", true);
    MODO_HEAD.set("error");
    var error = cargar(key, file);
    assertThat(error.statusCode()).as(error.body()).isEqualTo(503);
    assertThat(JsonPath.<String>read(error.body(), "$.codigo")).isEqualTo("RESULTADO_CARGA_INCIERTO");
    assertThat(fase(key)).isEqualTo("RECONCILIANDO");
    assertThat(reservaLibre(key)).as("libera la reserva para reintentar").isTrue();
    // Respuesta tardía: el HEAD supera el plazo del cliente (2 s) y se trata como incierta.
    MODO_HEAD.set("lento");
    TAMANIO_HEAD.set(file.length);
    var tardia = cargar(key, file);
    assertThat(tardia.statusCode()).as(tardia.body()).isEqualTo(503);
    assertThat(fase(key)).isEqualTo("RECONCILIANDO");
    assertThat(reservaLibre(key)).isTrue();
    MODO_HEAD.set("existe");
    assertThat(cargar(key, file).statusCode()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(HEADS.get()).isEqualTo(3);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void reintentosConcurrentesReconcilianUnaSolaVez() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "TRANSFIRIENDO", true);
    MODO_HEAD.set("ausente");
    var primero = new AtomicBoolean(true);
    var enHead = new CountDownLatch(1);
    var liberar = new CountDownLatch(1);
    HOOK_HEAD.set(
        () -> {
          if (!primero.getAndSet(false)) return;
          enHead.countDown();
          try {
            liberar.await(1500, TimeUnit.MILLISECONDS);
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
          }
        });
    var salida = new CyclicBarrier(2);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<HttpResponse<String>> intento =
          () -> {
            salida.await(5, TimeUnit.SECONDS);
            return cargar(key, file);
          };
      var a = pool.submit(intento);
      var b = pool.submit(intento);
      assertThat(enHead.await(5, TimeUnit.SECONDS)).isTrue();
      // El otro ve la reserva renovada (o ya la operación cerrada): 409 sin otro HEAD.
      long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (!(a.isDone() || b.isDone()) && System.nanoTime() < fin) Thread.sleep(20);
      var perdedor = a.isDone() ? a : b;
      assertThat(perdedor.isDone()).isTrue();
      assertThat(perdedor.get().statusCode()).isEqualTo(409);
      liberar.countDown();
      var ganador = perdedor == a ? b : a;
      assertThat(ganador.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(409);
    } finally {
      liberar.countDown();
    }
    assertThat(HEADS.get()).isEqualTo(1);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void perdidaDeCasDuranteLaReconciliacionNoCierraUnaOperacionAjena(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = operacionPrevia(key, file, "RECONCILIANDO", true);
    MODO_HEAD.set("existe");
    TAMANIO_HEAD.set(file.length);
    var primero = new AtomicBoolean(true);
    // Otro actor cambia la versión mientras esta solicitud consulta Storage.
    HOOK_HEAD.set(
        () -> {
          if (primero.getAndSet(false)) vencer(id);
        });
    var r = cargar(key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(fase(key)).as("el actor con la versión perdida no cierra").isEqualTo("RECONCILIANDO");
    assertThat(out.getAll())
        .contains("operacion=" + id + " fase=reconciliar")
        .contains("codigo=OPERACION_NO_REPETIBLE");
    // Con la reserva del otro actor vencida, un reintento posterior sí reconcilia.
    assertThat(cargar(key, file).statusCode()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(documentos()).isZero();
  }

  @Test
  void postTardioDespuesDelCierreQuedaHuerfanoYNuncaSePublica() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    var completarPost = new CountDownLatch(1);
    var postRecibido = new CountDownLatch(1);
    // Storage recibe el POST pero lo confirma tarde, después del plazo del cliente (2 s).
    HOOK_STORAGE.set(
        () -> {
          postRecibido.countDown();
          try {
            completarPost.await(15, TimeUnit.SECONDS);
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
          }
        });
    try {
      var original = cargar(key, file);
      assertThat(postRecibido.getCount()).isZero();
      assertThat(original.statusCode()).as(original.body()).isEqualTo(503);
      assertThat(fase(key)).isEqualTo("RECONCILIANDO");
      // Vence la reserva; el HEAD todavía no ve el objeto: la ausencia no prueba el fin del POST.
      vencerSinCambiarVersion(operacion(key));
      MODO_HEAD.set("ausente");
      var reintento = cargar(key, file);
      assertThat(reintento.statusCode()).as(reintento.body()).isEqualTo(409);
      assertThat(fase(key)).isEqualTo("CERRADA");
    } finally {
      // El POST tardío termina y crea el objeto después del cierre.
      completarPost.countDown();
    }
    Thread.sleep(300);
    MODO_HEAD.set("existe");
    TAMANIO_HEAD.set(file.length);
    assertThat(cargar(key, file).statusCode()).isEqualTo(409);
    assertThat(fase(key)).as("cerrada es terminal; el objeto tardío queda huérfano").isEqualTo("CERRADA");
    assertThat(documentos()).isZero();
    assertThat(auditoriasDeCarga()).isZero();
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void almacenadaConFalloTransitorioDePublicacionSeRecuperaConLaMismaClave() throws Exception {
    var fallar = new AtomicBoolean(true);
    org.mockito.Mockito.doAnswer(
            inv -> {
              var e =
                  inv.getArgument(
                      0, com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria.class);
              if (e.accion()
                      == com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria
                          .DOCUMENTO_CARGADO
                  && fallar.getAndSet(false))
                throw new org.springframework.dao.DataAccessResourceFailureException("sintetico");
              return inv.callRealMethod();
            })
        .when(auditoria)
        .registrar(org.mockito.ArgumentMatchers.any());
    var key = UUID.randomUUID();
    byte[] file = png();
    var primera = cargar(key, file);
    assertThat(primera.statusCode()).as(primera.body()).isEqualTo(503);
    assertThat(fase(key)).isEqualTo("ALMACENADA");
    assertThat(reservaLibre(key)).isTrue();
    var segunda = cargar(key, file);
    assertThat(segunda.statusCode()).as(segunda.body()).isEqualTo(201);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    assertThat(POSTS.get()).as("la recuperación no repite la transferencia").isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isEqualTo(1);
  }

  @Test
  void almacenadaConDniYaVigenteSeCierraSinCicloDeReintentos(
      org.springframework.boot.test.system.CapturedOutput out) throws Exception {
    byte[] primero = png();
    var vigente =
        cargarArchivo(
            UUID.randomUUID(), primero, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(vigente.statusCode()).as(vigente.body()).isEqualTo(201);
    var key = UUID.randomUUID();
    byte[] otro = png(3);
    UUID id = operacionPrevia(key, otro, "ALMACENADA", true, "DNI_DEPORTISTA_FRENTE");
    var r =
        cargarArchivo(key, otro, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(out.getAll()).contains("operacion=" + id + " inspeccion=CONFLICTO_409 resultado=CERRADA");
    long cerrada = version(key);
    var otraVez =
        cargarArchivo(key, otro, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(otraVez.statusCode()).isEqualTo(409);
    assertThat(version(key)).as("sin ciclo: el reintento no vuelve a tomar la operación").isEqualTo(cerrada);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(HEADS.get()).isZero();
  }

  @Test
  void reservadaConDniYaVigenteRevierteLaRetoma() throws Exception {
    var vigente =
        cargarArchivo(
            UUID.randomUUID(), png(), token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(vigente.statusCode()).as(vigente.body()).isEqualTo(201);
    var key = UUID.randomUUID();
    byte[] otro = png(3);
    operacionPrevia(key, otro, "RESERVADA", true, "DNI_DEPORTISTA_FRENTE");
    long antes = version(key);
    var r =
        cargarArchivo(key, otro, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("RESERVADA");
    assertThat(version(key)).as("el rollback deshace la retoma").isEqualTo(antes);
    assertThat(reservaLibre(key)).as("la reserva sigue vencida").isTrue();
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(1);
  }

  // ---- U6: permiso de procesamiento después del spool ----

  @Autowired org.springframework.context.ApplicationContext contexto;

  int permisosLibres() throws Exception {
    Object servicio =
        contexto.getBean(
            Class.forName("com.banfieldpatin.backend.documentos.carga.CargaDocumentalService"));
    var campo = servicio.getClass().getDeclaredField("cupos");
    campo.setAccessible(true);
    return ((Semaphore) campo.get(servicio)).availablePermits();
  }

  int recepcionesLibres() throws Exception {
    Object servicio =
        contexto.getBean(
            Class.forName("com.banfieldpatin.backend.documentos.carga.CargaDocumentalService"));
    var campo = servicio.getClass().getDeclaredField("recepciones");
    campo.setAccessible(true);
    return ((Semaphore) campo.get(servicio)).availablePermits();
  }

  void esperarRecepcionesLibres(int esperado) throws Exception {
    long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (recepcionesLibres() != esperado && System.nanoTime() < fin) Thread.sleep(25);
    assertThat(recepcionesLibres()).isEqualTo(esperado);
  }

  /** Archivos del spool multipart de Tomcat y temporales de carga presentes ahora. */
  long spool() throws Exception {
    // Tomcat borra su spool en paralelo: un archivo puede desaparecer durante el recorrido.
    for (int intento = 0; ; intento++)
      try (var w = Files.walk(TEMPORAL)) {
        return w.filter(Files::isRegularFile).count();
      } catch (UncheckedIOException ex) {
        if (!(ex.getCause() instanceof NoSuchFileException) || intento >= 50) throw ex;
      }
  }

  void esperarSinTemporales() throws Exception {
    long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (spool() > 0 && System.nanoTime() < fin) Thread.sleep(25);
    assertThat(spool()).as("sin temporales ni spool residual").isZero();
    try (var w = Files.list(TEMPORAL)) {
      assertThat(w.filter(p -> p.getFileName().toString().startsWith("c-")).toList()).isEmpty();
    }
  }

  void esperarSpool(long minimo) throws Exception {
    long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (spool() < minimo && System.nanoTime() < fin) Thread.sleep(25);
    assertThat(spool()).isGreaterThanOrEqualTo(minimo);
  }

  /** Cliente HTTP crudo que envía cabeceras y una parte del cuerpo, y queda esperando. */
  record ClienteLento(Socket socket, OutputStream salida, byte[] resto) implements AutoCloseable {
    void enviarMas(int bytes) throws IOException {
      salida.write(resto, 0, Math.min(bytes, resto.length));
      salida.flush();
    }

    String estado() throws IOException {
      var in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
      return in.readLine();
    }

    @Override
    public void close() throws IOException {
      socket.close();
    }
  }

  ClienteLento clienteLento(UUID deportista, String sesion, byte[] file, int prefijo)
      throws Exception {
    var c =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf"))
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    String cabecera = JsonPath.read(c.body(), "$.headerName");
    String cookie =
        c.headers().allValues("set-cookie").stream()
            .map(x -> x.split(";", 2)[0])
            .filter(x -> x.startsWith("XSRF-TOKEN="))
            .findFirst()
            .orElseThrow();
    // Como en cargarArchivo: la cabecera repite el valor de la cookie.
    String valor = cookie.substring(cookie.indexOf('=') + 1);
    String limite = "sintetico-lento";
    var cuerpo = new ByteArrayOutputStream();
    cuerpo.write(
        ("--" + limite + "\r\nContent-Disposition: form-data; name=\"tipo\"\r\n\r\nOTRO\r\n--" + limite
                + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"sintetico.png\""
                + "\r\nContent-Type: image/png\r\n\r\n")
            .getBytes());
    int inicioArchivo = cuerpo.size();
    cuerpo.write(file);
    cuerpo.write(("\r\n--" + limite + "--\r\n").getBytes());
    byte[] total = cuerpo.toByteArray();
    var socket = new Socket("127.0.0.1", puerto);
    socket.setSoTimeout(15000);
    var salida = socket.getOutputStream();
    String cabeceras =
        "POST /api/familia/deportistas/" + deportista + "/documentos HTTP/1.1\r\n"
            + "Host: 127.0.0.1:" + puerto + "\r\n"
            + "Content-Type: multipart/form-data; boundary=" + limite + "\r\n"
            + "Content-Length: " + total.length + "\r\n"
            + "Idempotency-Key: " + UUID.randomUUID() + "\r\n"
            + "Cookie: " + cookie + (sesion == null ? "" : "; BP_SESION=" + sesion) + "\r\n"
            + cabecera + ": " + valor + "\r\n"
            + "Connection: close\r\n\r\n";
    salida.write(cabeceras.getBytes(StandardCharsets.US_ASCII));
    int enviados = prefijo < 0 ? 0 : Math.min(total.length - 1, inicioArchivo + prefijo);
    salida.write(total, 0, enviados);
    salida.flush();
    return new ClienteLento(
        socket, salida, Arrays.copyOfRange(total, enviados, total.length));
  }

  @Test
  void clientesLentosNoOcupanLosPermisosDeProcesamientoAntesDeCompletarLaRecepcion()
      throws Exception {
    byte[] file = png();
    // Los lentos nunca completan su envío: basta un contenido sintético mayor que el búfer del
    // parser, para que el spool de Tomcat aparezca en disco mientras siguen recibiendo.
    byte[] grande = new byte[256 * 1024];
    try (var lento1 = clienteLento(atleta, token, grande, 64 * 1024)) {
      esperarSpool(1);
      long conUno = spool();
      try (var lento2 = clienteLento(atleta, token, grande, 64 * 1024)) {
        esperarSpool(conUno + 1);
        // Ambos superaron la preautorización y están recibiendo el cuerpo: ningún permiso de
        // procesamiento tomado; cada uno ocupa una recepción (U6b).
        assertThat(permisosLibres()).isEqualTo(2);
        assertThat(recepcionesLibres()).isEqualTo(6);
        // Una carga completa se procesa mientras los lentos siguen enviando datos.
        lento1.enviarMas(1024);
        lento2.enviarMas(1024);
        var normal = cargar(UUID.randomUUID(), file);
        assertThat(normal.statusCode()).as(normal.body()).isEqualTo(201);
        assertThat(documentos()).isEqualTo(1);
        assertThat(permisosLibres()).isEqualTo(2);
      }
    }
    // Los lentos abandonan: no quedan permisos tomados ni spool ni temporales de carga.
    esperarSinTemporales();
    esperarRecepcionesLibres(8);
    assertThat(permisosLibres()).isEqualTo(2);
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void laPreautorizacionRechazaAntesDeRecibirElCuerpo() throws Exception {
    byte[] file = png();
    // Solo cabeceras: si el filtro esperara el cuerpo, no habría respuesta.
    try (var ajeno = clienteLento(UUID.randomUUID(), token, file, -1)) {
      assertThat(ajeno.estado()).startsWith("HTTP/1.1 404");
    }
    try (var anonimo = clienteLento(atleta, null, file, -1)) {
      assertThat(anonimo.estado()).startsWith("HTTP/1.1 401");
    }
    assertThat(permisosLibres()).isEqualTo(2);
    esperarSinTemporales();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void permisosAgotadosRechazanUnaCargaCompletaSinEncolarNiDejarTemporales() throws Exception {
    var entraron = new CountDownLatch(2);
    var liberar = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          entraron.countDown();
          try {
            if (!liberar.await(6, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var a = pool.submit(() -> cargar(UUID.randomUUID(), file));
      var b = pool.submit(() -> cargar(UUID.randomUUID(), file));
      assertThat(entraron.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(permisosLibres()).isZero();
      assertThat(recepcionesLibres()).isEqualTo(6);
      long directorios;
      try (var w = Files.list(TEMPORAL)) {
        directorios = w.filter(p -> p.getFileName().toString().startsWith("c-")).count();
      }
      var c = cargar(UUID.randomUUID(), file);
      assertThat(c.statusCode()).as(c.body()).isEqualTo(429);
      assertThat(JsonPath.<String>read(c.body(), "$.codigo")).isEqualTo("CARGA_OCUPADA");
      try (var w = Files.list(TEMPORAL)) {
        assertThat(w.filter(p -> p.getFileName().toString().startsWith("c-")).count())
            .as("el rechazo no prepara su temporal")
            .isEqualTo(directorios);
      }
      liberar.countDown();
      assertThat(a.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      assertThat(b.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
    } finally {
      liberar.countDown();
    }
    esperarSinTemporales();
    assertThat(permisosLibres()).isEqualTo(2);
    assertThat(documentos()).isEqualTo(2);
  }

  @Test
  void elPermisoSeLiberaTrasExitoRechazoYExcepcionEnElFlujoHttp() throws Exception {
    assertThat(cargar(UUID.randomUUID(), png()).statusCode()).isEqualTo(201);
    assertThat(permisosLibres()).isEqualTo(2);
    assertThat(cargar(UUID.randomUUID(), "no es un png".getBytes()).statusCode()).isEqualTo(422);
    assertThat(permisosLibres()).isEqualTo(2);
    RESPUESTA.set("stream: Eicar-Sintetico FOUND\0");
    assertThat(cargar(UUID.randomUUID(), png()).statusCode()).isEqualTo(422);
    assertThat(permisosLibres()).isEqualTo(2);
    RESPUESTA.set("respuesta-no-valida");
    assertThat(cargar(UUID.randomUUID(), png()).statusCode()).isEqualTo(503);
    assertThat(permisosLibres()).isEqualTo(2);
    RESPUESTA.set("stream: OK\0");
    ESTADO_STORAGE.set(503);
    assertThat(cargar(UUID.randomUUID(), png()).statusCode()).isEqualTo(503);
    assertThat(permisosLibres()).isEqualTo(2);
    esperarRecepcionesLibres(8);
    esperarSinTemporales();
  }

  // ---- U6b: cuota independiente de recepciones multipart simultáneas ----

  @Test
  void elPermisoDeRecepcionSeTomaAntesDeLeerElCuerpo() throws Exception {
    try (var soloCabeceras = clienteLento(atleta, token, png(), -1)) {
      // Superó la seguridad y tomó la recepción sin que exista ningún byte del cuerpo en disco.
      esperarRecepcionesLibres(7);
      assertThat(spool()).isZero();
      assertThat(permisosLibres()).isEqualTo(2);
    }
    esperarRecepcionesLibres(8);
    esperarSinTemporales();
  }

  @Test
  void cuotaDeRecepcionAgotadaResponde429SinConsumirElMultipart() throws Exception {
    var abiertos = new ArrayList<ClienteLento>();
    try {
      for (int i = 0; i < 8; i++) abiertos.add(clienteLento(atleta, token, png(), -1));
      esperarRecepcionesLibres(0);
      // Sin cuota: 429 inmediato aunque el cliente no haya enviado el cuerpo.
      try (var excedente = clienteLento(atleta, token, png(), -1)) {
        assertThat(excedente.estado()).startsWith("HTTP/1.1 429");
      }
      // La seguridad sigue antes que la cuota.
      try (var ajeno = clienteLento(UUID.randomUUID(), token, png(), -1)) {
        assertThat(ajeno.estado()).startsWith("HTTP/1.1 404");
      }
      try (var anonimo = clienteLento(atleta, null, png(), -1)) {
        assertThat(anonimo.estado()).startsWith("HTTP/1.1 401");
      }
      assertThat(spool()).as("ningún cuerpo consumido").isZero();
      assertThat(recepcionesLibres()).isZero();
      assertThat(permisosLibres()).isEqualTo(2);
    } finally {
      for (var c : abiertos) c.close();
    }
    // Desconexiones: cada recepción vuelve exactamente una vez.
    esperarRecepcionesLibres(8);
    esperarSinTemporales();
    var normal = cargar(UUID.randomUUID(), png());
    assertThat(normal.statusCode()).as(normal.body()).isEqualTo(201);
    esperarRecepcionesLibres(8);
    assertThat(permisosLibres()).isEqualTo(2);
  }

  @Test
  void elCuerpoDel429DeRecepcionConservaElContrato() throws Exception {
    var abiertos = new ArrayList<ClienteLento>();
    try {
      for (int i = 0; i < 8; i++) abiertos.add(clienteLento(atleta, token, png(), -1));
      esperarRecepcionesLibres(0);
      var r = cargar(UUID.randomUUID(), png());
      assertThat(r.statusCode()).isEqualTo(429);
      assertThat(JsonPath.<String>read(r.body(), "$.codigo")).isEqualTo("CARGA_OCUPADA");
      assertThat(JsonPath.<String>read(r.body(), "$.mensaje"))
          .isEqualTo("No hay capacidad de carga disponible.");
      assertThat(r.headers().firstValue("cache-control").orElse("")).contains("no-store");
      sinFugas(r);
    } finally {
      for (var c : abiertos) c.close();
    }
    esperarRecepcionesLibres(8);
  }

  // ---- U7c: la reconciliación solo cierra por ausencia confirmada ----

  @Test
  void unHead404SinAusenciaConfirmadaNoCierraYSigueReintentable() throws Exception {
    var key = UUID.randomUUID();
    byte[] file = png();
    operacionPrevia(key, file, "TRANSFIRIENDO", true);
    MODO_HEAD.set("ausente");
    MODO_INFO.set("error");
    var incierta = cargar(key, file);
    assertThat(incierta.statusCode()).as(incierta.body()).isEqualTo(503);
    assertThat(JsonPath.<String>read(incierta.body(), "$.codigo")).isEqualTo("RESULTADO_CARGA_INCIERTO");
    assertThat(fase(key)).as("un 404 del HEAD no basta para cerrar").isEqualTo("RECONCILIANDO");
    assertThat(reservaLibre(key)).isTrue();
    assertThat(INFOS.get()).isEqualTo(1);
    // Con la ausencia confirmada por /object/info, el reintento cierra sin publicar.
    MODO_INFO.set(null);
    var cerrada = cargar(key, file);
    assertThat(cerrada.statusCode()).as(cerrada.body()).isEqualTo(409);
    assertThat(fase(key)).isEqualTo("CERRADA");
    assertThat(INFOS.get()).isEqualTo(2);
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  // ---- U18: reemplazo de un DNI observado -------------------------------------------------------------

  static final String NO_ENCONTRADO = "\"codigo\":\"DOCUMENTO_NO_ENCONTRADO\"";

  HttpResponse<String> reemplazar(UUID key, byte[] bytes, UUID predecesor) throws Exception {
    return reemplazar(key, bytes, predecesor, token, true, "");
  }

  /** {@code partesExtra}: partes multipart adicionales ya serializadas (para probar la lista cerrada). */
  HttpResponse<String> reemplazar(
      UUID key, byte[] bytes, Object predecesor, String sesion, boolean csrf, String partesExtra)
      throws Exception {
    var client = HttpClient.newHttpClient();
    var c =
        client.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    String value = JsonPath.read(c.body(), "$.token"),
        header = JsonPath.read(c.body(), "$.headerName");
    String cookie =
        c.headers().allValues("set-cookie").stream()
            .map(x -> x.split(";", 2)[0])
            .filter(x -> x.startsWith("XSRF-TOKEN="))
            .findFirst()
            .orElseThrow();
    String boundary = "sintetico-boundary";
    var body = new ByteArrayOutputStream();
    body.write(
        (partesExtra
                + "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"sintetico.png\""
                + "\r\nContent-Type: image/png\r\n\r\n")
            .getBytes());
    body.write(bytes);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes());
    var request =
        HttpRequest.newBuilder(
                URI.create(
                    "http://127.0.0.1:"
                        + puerto
                        + "/api/familia/deportistas/"
                        + atleta
                        + "/documentos/"
                        + predecesor
                        + "/reemplazo"))
            .timeout(java.time.Duration.ofSeconds(20))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Idempotency-Key", key.toString())
            .header("Cookie", cookie + "; BP_SESION=" + sesion);
    if (csrf) request.header(header, cookie.substring(cookie.indexOf('=') + 1));
    return client.send(
        request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  static String parteTexto(String nombre, String valor) {
    return "--sintetico-boundary\r\nContent-Disposition: form-data; name=\"" + nombre + "\"\r\n\r\n"
        + valor + "\r\n";
  }

  UUID documentoDe(UUID deportista, String tipo, String estado, boolean vigente) {
    return documentoDe(escuela, usuario, deportista, tipo, estado, vigente);
  }

  UUID documentoDe(
      UUID escuelaId, UUID autor, UUID deportista, String tipo, String estado, boolean vigente) {
    return jdbc.sql(
            """
            INSERT INTO gestion_patin.documento(escuela_id,deportista_id,tipo,nombre_original,storage_key,
              mime_type,tamanio_bytes,estado,motivo_observacion,vigente,cargado_por)
            VALUES(:e,:d,:t,'documento',:k,'image/png',10,:s,CASE WHEN :s='OBSERVADO' THEN 'Imagen ilegible' END,
              :v,:a) RETURNING id
            """)
        .param("e", escuelaId)
        .param("d", deportista)
        .param("t", tipo)
        .param("k", UUID.randomUUID().toString())
        .param("s", estado)
        .param("v", vigente)
        .param("a", autor)
        .query(UUID.class)
        .single();
  }

  UUID observado() {
    return documentoDe(atleta, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true);
  }

  Map<String, Object> fila(UUID documento) {
    return jdbc.sql("SELECT * FROM gestion_patin.documento WHERE id=:id")
        .param("id", documento)
        .query()
        .singleRow();
  }

  int operacionesDe(UUID predecesor) {
    return jdbc.sql(
            "SELECT count(*) FROM gestion_patin.operacion_carga_documental WHERE predecesor_id=:p")
        .param("p", predecesor)
        .query(Integer.class)
        .single();
  }

  int auditorias(String accion) {
    return jdbc.sql(
            "SELECT count(*) FROM gestion_patin.auditoria WHERE escuela_id=:e AND accion=:a")
        .param("e", escuela)
        .param("a", accion)
        .query(Integer.class)
        .single();
  }

  UUID idDe(HttpResponse<String> r) {
    return UUID.fromString(JsonPath.read(r.body(), "$.id"));
  }

  @Test
  void reemplazoPublicaAlSucesorHeredaLaSerieYConservaAlPredecesor() throws Exception {
    UUID predecesor = observado();
    var antes = fila(predecesor);
    var key = UUID.randomUUID();
    var r = reemplazar(key, png(), predecesor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    sinFugas(r);
    UUID sucesor = idDe(r);
    assertThat(sucesor).isNotEqualTo(predecesor);
    assertThat((String) JsonPath.read(r.body(), "$.tipo")).isEqualTo("DNI_DEPORTISTA_FRENTE");
    assertThat((String) JsonPath.read(r.body(), "$.estado")).isEqualTo("CARGADO");
    assertThat((Boolean) JsonPath.read(r.body(), "$.vigente")).isTrue();

    var nuevo = fila(sucesor);
    assertThat(nuevo)
        .containsEntry("documento_anterior_id", predecesor)
        .containsEntry("serie_id", antes.get("serie_id"))
        .containsEntry("vigente", true)
        .containsEntry("cargado_por", usuario);
    var viejo = fila(predecesor);
    assertThat(viejo)
        .containsEntry("estado", "OBSERVADO")
        .containsEntry("motivo_observacion", "Imagen ilegible")
        .containsEntry("vigente", false)
        .containsEntry("serie_id", antes.get("serie_id"));
    assertThat(((Number) viejo.get("version")).longValue())
        .isEqualTo(((Number) antes.get("version")).longValue() + 1);
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM gestion_patin.documento WHERE serie_id=:s AND vigente")
                .param("s", antes.get("serie_id"))
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    assertThat(operacionesDe(predecesor)).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
    assertThat(auditoriasDeCarga()).as("sin DOCUMENTO_CARGADO").isZero();
    assertThat(
            jdbc.sql(
                    "SELECT detalle::text FROM gestion_patin.auditoria WHERE escuela_id=:e AND"
                        + " accion='DOCUMENTO_REEMPLAZADO'")
                .param("e", escuela)
                .query(String.class)
                .single())
        .contains(predecesor.toString())
        .doesNotContain("Imagen ilegible", "storage", "sintetico.png");
  }

  @Test
  void repeticionDeUnReemplazoPublicadoEsIdempotenteAunqueElPredecesorYaNoSeaVigente() throws Exception {
    UUID predecesor = observado();
    var key = UUID.randomUUID();
    byte[] file = png();
    var primera = reemplazar(key, file, predecesor);
    assertThat(primera.statusCode()).as(primera.body()).isEqualTo(201);
    assertThat((Boolean) fila(predecesor).get("vigente")).isFalse();

    var repetida = reemplazar(key, file, predecesor);
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(idDe(repetida)).isEqualTo(idDe(primera));
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(2);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  @Test
  void laMismaClaveConOtroPredecesorOtraRutaOArchivoDistintoEsDefinitiva() throws Exception {
    UUID predecesor = observado();
    UUID dorso = documentoDe(atleta, "DNI_DEPORTISTA_DORSO", "OBSERVADO", true);
    var key = UUID.randomUUID();
    byte[] file = png();
    assertThat(reemplazar(key, file, predecesor).statusCode()).isEqualTo(201);
    long version = version(key);
    var otroPredecesor = reemplazar(key, file, dorso);
    assertThat(otroPredecesor.statusCode()).as(otroPredecesor.body()).isEqualTo(409);
    assertThat(otroPredecesor.body()).contains(NO_REPETIBLE);
    var otroArchivo = reemplazar(key, png(40), predecesor);
    assertThat(otroArchivo.statusCode()).as(otroArchivo.body()).isEqualTo(409);
    assertThat(otroArchivo.body()).contains(NO_REPETIBLE);
    // La misma clave por la ruta de la carga original tampoco es la misma operación.
    var original =
        cargarArchivo(key, file, token, true, "sintetico.png", "image/png", "DNI_DEPORTISTA_FRENTE");
    assertThat(original.statusCode()).as(original.body()).isEqualTo(409);
    assertThat(original.body()).contains(NO_REPETIBLE);
    assertThat(version(key)).isEqualTo(version);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(operacionesDe(dorso)).isZero();
  }

  @Test
  void unPredecesorInexistenteAjenoOFueraDeAlcanceEsSiempreElMismo404() throws Exception {
    var datos = new DatosDb(jdbc);
    UUID otroAtleta = datos.deportista(escuela, "SINTETICO-2", "Otro", "Atleta");
    UUID otraEscuela = datos.escuela("otra-" + UUID.randomUUID());
    UUID otroAdmin = datos.admin(otraEscuela, "otra@example.invalid", true);
    UUID atletaOtraEscuela = datos.deportista(otraEscuela, "SINTETICO-3", "Ajeno", "Escuela");
    var candidatos =
        List.of(
            UUID.randomUUID(),
            documentoDe(otroAtleta, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true),
            documentoDe(atleta, "OTRO", "OBSERVADO", true),
            documentoDe(
                otraEscuela, otroAdmin, atletaOtraEscuela, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true));
    for (UUID candidato : candidatos) {
      var r = reemplazar(UUID.randomUUID(), png(), candidato);
      assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
      assertThat(r.body()).contains(NO_ENCONTRADO);
      sinFugas(r);
    }
    assertThat(POSTS.get()).isZero();
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM gestion_patin.operacion_carga_documental WHERE"
                        + " escuela_id=:e")
                .param("e", escuela)
                .query(Integer.class)
                .single())
        .as("un rechazo no deja operaciones")
        .isZero();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"CARGADO", "APROBADO", "VENCIDO"})
  void unPredecesorQueNoEstaObservadoEsConflictoDefinitivo(String estado) throws Exception {
    UUID predecesor = documentoDe(atleta, "DNI_DEPORTISTA_FRENTE", estado, true);
    var r = reemplazar(UUID.randomUUID(), png(), predecesor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE).doesNotContain("OPERACION_EN_CURSO");
    assertThat(operacionesDe(predecesor)).isZero();
    assertThat(POSTS.get()).isZero();
    assertThat((Boolean) fila(predecesor).get("vigente")).isTrue();
  }

  @Test
  void unPredecesorYaReemplazadoEsDefinitivoParaOtraClave() throws Exception {
    UUID predecesor = observado();
    assertThat(reemplazar(UUID.randomUUID(), png(), predecesor).statusCode()).isEqualTo(201);
    var segunda = reemplazar(UUID.randomUUID(), png(), predecesor);
    assertThat(segunda.statusCode()).as(segunda.body()).isEqualTo(409);
    assertThat(segunda.body()).contains(NO_REPETIBLE).doesNotContain("OPERACION_EN_CURSO");
    assertThat(operacionesDe(predecesor)).as("la rechazada no deja operación").isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void otroReemplazoActivoDelMismoPredecesorEsTransitorioYNoTransfiere() throws Exception {
    UUID predecesor = observado();
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          entered.countDown();
          try {
            if (!release.await(7, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    var primera = UUID.randomUUID();
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var primero = pool.submit(() -> reemplazar(primera, file, predecesor));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      var segunda = UUID.randomUUID();
      var r = reemplazar(segunda, file, predecesor);
      assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
      assertThat(r.body()).contains(EN_CURSO).doesNotContain("OPERACION_NO_REPETIBLE");
      sinFugas(r);
      assertThat(operacionesDe(predecesor)).as("el rechazo no deja operación").isEqualTo(1);
      assertThat(POSTS.get()).isZero();
      release.countDown();
      assertThat(primero.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
      // Ya reemplazado: ahora la misma segunda clave es un conflicto DEFINITIVO.
      var tardia = reemplazar(segunda, file, predecesor);
      assertThat(tardia.statusCode()).as(tardia.body()).isEqualTo(409);
      assertThat(tardia.body()).contains(NO_REPETIBLE);
    } finally {
      release.countDown();
    }
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(2);
  }

  @Test
  void operacionesCerradasAbandonadasOVencidasNoBloqueanUnReemplazoValido() throws Exception {
    UUID predecesor = observado();
    byte[] file = png();
    var cerrada = UUID.randomUUID();
    var abandonada = UUID.randomUUID();
    var transfiriendo = UUID.randomUUID();
    operacionPrevia(cerrada, file, "CERRADA", false, "DNI_DEPORTISTA_FRENTE", predecesor);
    operacionPrevia(abandonada, file, "RESERVADA", true, "DNI_DEPORTISTA_FRENTE", predecesor);
    operacionPrevia(transfiriendo, file, "TRANSFIRIENDO", true, "DNI_DEPORTISTA_FRENTE", predecesor);

    var nueva = UUID.randomUUID();
    var r = reemplazar(nueva, file, predecesor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(fase(cerrada)).isEqualTo("CERRADA");
    assertThat(fase(abandonada)).isEqualTo("RESERVADA");
    assertThat(fase(transfiriendo)).isEqualTo("TRANSFIRIENDO");
    // Si alguien retoma la abandonada, el predecesor ya fue reemplazado: conflicto definitivo, sin transferir.
    var retomada = reemplazar(abandonada, file, predecesor);
    assertThat(retomada.statusCode()).as(retomada.body()).isEqualTo(409);
    assertThat(retomada.body()).contains(NO_REPETIBLE);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void unaOperacionActivaDeOtroPredecesorNoBloquea() throws Exception {
    UUID uno = observado();
    UUID otro = documentoDe(atleta, "DNI_DEPORTISTA_DORSO", "OBSERVADO", true);
    byte[] file = png();
    operacionPrevia(UUID.randomUUID(), file, "RESERVADA", false, "DNI_DEPORTISTA_DORSO", otro);
    var r = reemplazar(UUID.randomUUID(), file, uno);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
  }

  @Test
  void dosReemplazosConcurrentesDelMismoPredecesorTienenUnSoloGanador() throws Exception {
    UUID predecesor = observado();
    byte[] file = png();
    var salida = new CyclicBarrier(2);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<HttpResponse<String>> intento =
          () -> {
            salida.await(5, TimeUnit.SECONDS);
            return reemplazar(UUID.randomUUID(), file, predecesor);
          };
      var a = pool.submit(intento);
      var b = pool.submit(intento);
      var ra = a.get(20, TimeUnit.SECONDS);
      var rb = b.get(20, TimeUnit.SECONDS);
      var codigos = List.of(ra.statusCode(), rb.statusCode());
      assertThat(codigos).as(ra.body() + rb.body()).containsExactlyInAnyOrder(201, 409);
      var perdedor = ra.statusCode() == 409 ? ra : rb;
      assertThat(perdedor.body()).matches(m -> m.contains(EN_CURSO) || m.contains(NO_REPETIBLE));
    }
    assertThat(POSTS.get()).as("el perdedor nunca transfiere").isEqualTo(1);
    assertThat(documentos()).isEqualTo(2);
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM gestion_patin.documento WHERE escuela_id=:e AND vigente"
                        + " AND tipo='DNI_DEPORTISTA_FRENTE'")
                .param("e", escuela)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  /**
   * Dos solicitudes con la MISMA clave sobre una ALMACENADA vencida (una publica mientras la otra reserva), a la vez.
   * Debe haber un único ganador y ningún error de infraestructura (deadlock o timeout de bloqueo: 5xx). Nota: no
   * discrimina el orden predecesor→operación por sí sola, porque {@code autorizar} toma el deportista FOR UPDATE al
   * comienzo de toda reserva y publicación y ya las serializa; ese orden es defensa en profundidad.
   */
  @RepeatedTest(8)
  void publicacionYReservaConcurrentesDelMismoPredecesorNoSeCruzan() throws Exception {
    UUID predecesor = documentoDe(atleta, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true);
    byte[] file = png();
    var almacenada = UUID.randomUUID();
    operacionPrevia(almacenada, file, "ALMACENADA", true, "DNI_DEPORTISTA_FRENTE", predecesor);
    var salida = new CyclicBarrier(2);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var claves = List.of(almacenada, almacenada);
      var respuestas = new ArrayList<Future<HttpResponse<String>>>();
      for (UUID clave : claves)
        respuestas.add(
            pool.submit(
                () -> {
                  salida.await(5, TimeUnit.SECONDS);
                  return reemplazar(clave, file, predecesor);
                }));
      var codigos = new ArrayList<Integer>();
      var cuerpos = new StringBuilder();
      for (var f : respuestas) {
        var r = f.get(30, TimeUnit.SECONDS);
        codigos.add(r.statusCode());
        cuerpos.append(r.body());
      }
      assertThat(codigos).as(cuerpos.toString()).allMatch(c -> c == 200 || c == 201 || c == 409);
      assertThat(codigos.stream().filter(c -> c == 201).count()).as(codigos.toString()).isEqualTo(1);
    }
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM gestion_patin.documento WHERE escuela_id=:e AND vigente"
                        + " AND tipo='DNI_DEPORTISTA_FRENTE'")
                .param("e", escuela)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  @Test
  void unaOperacionCerradaSinPublicarPermiteUnNuevoIntentoMientrasElPredecesorSigaObservado()
      throws Exception {
    UUID predecesor = observado();
    byte[] file = png();
    var primera = UUID.randomUUID();
    UUID op = operacionPrevia(primera, file, "RECONCILIANDO", true, "DNI_DEPORTISTA_FRENTE", predecesor);
    MODO_HEAD.set("ausente");
    var cierre = reemplazar(primera, file, predecesor);
    assertThat(cierre.statusCode()).as(cierre.body()).isEqualTo(409);
    assertThat(cierre.body()).contains(NO_REPETIBLE);
    assertThat(fase(primera)).isEqualTo("CERRADA");
    var intacto = fila(predecesor);
    assertThat(intacto).containsEntry("vigente", true).containsEntry("estado", "OBSERVADO");
    assertThat(op).isNotNull();
    // Nuevo intento válido, con otra clave: el predecesor sigue vigente y OBSERVADO.
    var otra = reemplazar(UUID.randomUUID(), file, predecesor);
    assertThat(otra.statusCode()).as(otra.body()).isEqualTo(201);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void fallaLaAuditoriaDelReemplazoYSeRevierteTodoSinPerderElObjeto() throws Exception {
    org.mockito.Mockito.doAnswer(
            inv -> {
              var e =
                  inv.getArgument(
                      0, com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria.class);
              if (e.accion()
                  == com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria
                      .DOCUMENTO_REEMPLAZADO)
                throw new org.springframework.dao.DataAccessResourceFailureException(
                    "SENSIBLE-SINTETICO-NO-LOG");
              return inv.callRealMethod();
            })
        .when(auditoria)
        .registrar(org.mockito.ArgumentMatchers.any());
    UUID predecesor = observado();
    var antes = fila(predecesor);
    var key = UUID.randomUUID();
    var r = reemplazar(key, png(), predecesor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(503);
    sinFugas(r);
    assertThat(fila(predecesor)).as("el predecesor no cambia").isEqualTo(antes);
    assertThat(documentos()).as("ningún sucesor").isEqualTo(1);
    assertThat(fase(key)).isEqualTo("ALMACENADA");
    assertThat(reservaLibre(key)).isTrue();
    assertThat(POSTS.get()).isEqualTo(1);
    // Con la auditoría restablecida, el reintento publica sin repetir la transferencia.
    org.mockito.Mockito.reset(auditoria);
    var reintento = reemplazar(key, png(), predecesor);
    assertThat(reintento.statusCode()).as(reintento.body()).isEqualTo(201);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat((Boolean) fila(predecesor).get("vigente")).isFalse();
  }

  @Test
  void elReemplazoExigeCsrfYUnaUnicaParteArchivo() throws Exception {
    UUID predecesor = observado();
    var sinCsrf = reemplazar(UUID.randomUUID(), png(), predecesor, token, false, "");
    assertThat(sinCsrf.statusCode()).as(sinCsrf.body()).isEqualTo(403);
    for (String extra : List.of(parteTexto("tipo", "DNI_DEPORTISTA_FRENTE"), parteTexto("temporadaId", UUID.randomUUID().toString()))) {
      var r = reemplazar(UUID.randomUUID(), png(), predecesor, token, true, extra);
      assertThat(r.statusCode()).as(r.body()).isEqualTo(422);
    }
    assertThat(operacionesDe(predecesor)).isZero();
    assertThat(POSTS.get()).isZero();
    assertThat((Boolean) fila(predecesor).get("vigente")).isTrue();
  }

  @Test
  void unaSesionSinPermisoNoPuedeReemplazar() throws Exception {
    UUID predecesor = observado();
    var otraFamilia = new DatosDb(jdbc).familia(escuela, "Otra familia", true);
    var ajeno = new DatosDb(jdbc).usuarioFamilia(escuela, otraFamilia, "ajeno@example.invalid");
    String sesion = tokens.emitir(ajeno, Rol.FAMILIA, escuela, otraFamilia);
    var r = reemplazar(UUID.randomUUID(), png(), predecesor, sesion, true, "");
    assertThat(r.statusCode()).as(r.body()).isEqualTo(404); // el deportista no está en su alcance
    assertThat(POSTS.get()).isZero();
    assertThat((Boolean) fila(predecesor).get("vigente")).isTrue();
  }

  @Test
  void unaAlmacenadaRetomadaConElPredecesorYaReemplazadoSeCierraSinPublicar() throws Exception {
    UUID predecesor = observado();
    byte[] file = png();
    var vieja = UUID.randomUUID();
    operacionPrevia(vieja, file, "ALMACENADA", true, "DNI_DEPORTISTA_FRENTE", predecesor);
    assertThat(reemplazar(UUID.randomUUID(), file, predecesor).statusCode()).isEqualTo(201);
    var r = reemplazar(vieja, file, predecesor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE);
    assertThat(fase(vieja)).isEqualTo("CERRADA");
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(documentos()).isEqualTo(2);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  @Test
  void laRutaDeReemplazoSoloAtiendeASesionesDeFamilia() throws Exception {
    UUID predecesor = observado();
    String admin =
        tokens.emitir(new DatosDb(jdbc).admin(escuela, "admin2@example.invalid", true), Rol.ADMIN, escuela, null);
    assertThat(reemplazar(UUID.randomUUID(), png(), predecesor, admin, true, "").statusCode()).isEqualTo(403);
    assertThat(reemplazar(UUID.randomUUID(), png(), predecesor, "token-invalido", true, "").statusCode())
        .isEqualTo(401);
    assertThat(operacionesDe(predecesor)).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void unDocumentoIdQueNoEsUuidSeRechazaAntesDeLeerElCuerpo() throws Exception {
    var r = reemplazar(UUID.randomUUID(), png(), "no-es-un-uuid", token, true, "");
    assertThat(r.statusCode()).as(r.body()).isEqualTo(400);
    assertThat(r.body()).contains("SOLICITUD_INVALIDA");
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void elDniDeUnTutorNoEsReemplazablePorEstaRuta() throws Exception {
    var datos = new DatosDb(jdbc);
    UUID tutor = datos.tutor(escuela, familia, "Tutor", "Sintético");
    UUID dniTutor =
        jdbc.sql(
                """
                INSERT INTO gestion_patin.documento(escuela_id,tutor_id,tipo,nombre_original,storage_key,
                  mime_type,tamanio_bytes,estado,motivo_observacion,cargado_por)
                VALUES(:e,:t,'DNI_TUTOR_FRENTE','documento',:k,'image/png',10,'OBSERVADO','Ilegible',:a)
                RETURNING id
                """)
            .param("e", escuela)
            .param("t", tutor)
            .param("k", UUID.randomUUID().toString())
            .param("a", usuario)
            .query(UUID.class)
            .single();
    var r = reemplazar(UUID.randomUUID(), png(), dniTutor);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
    assertThat(r.body()).contains(NO_ENCONTRADO);
    assertThat(POSTS.get()).isZero();
  }

  // ---- U19: documentos de tutores ----------------------------------------------------------------------

  UUID tutorA;

  @BeforeEach
  void reiniciarTutorDeLaPrueba() {
    tutorA = null; // cada prueba tiene su propia escuela y familia
  }

  /** Un tutor activo de la familia del usuario de la prueba (creado a demanda). */
  UUID tutorPropio() {
    if (tutorA == null) tutorA = nuevoTutor(familia);
    return tutorA;
  }

  UUID nuevoTutor(UUID deFamilia) {
    return new DatosDb(jdbc).tutor(escuela, deFamilia, "Tutor" + UUID.randomUUID().toString().substring(0, 4), "Sintético");
  }

  HttpResponse<String> enviarTutor(
      String ruta, UUID key, byte[] bytes, String sesion, boolean csrf, String partes) throws Exception {
    var client = HttpClient.newHttpClient();
    var c =
        client.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    String header = JsonPath.read(c.body(), "$.headerName");
    String cookie =
        c.headers().allValues("set-cookie").stream()
            .map(x -> x.split(";", 2)[0])
            .filter(x -> x.startsWith("XSRF-TOKEN="))
            .findFirst()
            .orElseThrow();
    String boundary = "sintetico-boundary";
    var body = new ByteArrayOutputStream();
    body.write(
        (partes
                + "--" + boundary
                + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"sintetico.png\""
                + "\r\nContent-Type: image/png\r\n\r\n")
            .getBytes());
    body.write(bytes);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes());
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
            .timeout(java.time.Duration.ofSeconds(20))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Idempotency-Key", key.toString())
            .header("Cookie", cookie + "; BP_SESION=" + sesion);
    if (csrf) request.header(header, cookie.substring(cookie.indexOf('=') + 1));
    return client.send(
        request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  HttpResponse<String> cargarTutor(UUID tutor, String tipo, UUID key, byte[] bytes) throws Exception {
    return enviarTutor("/api/familia/tutores/" + tutor + "/documentos", key, bytes, token, true, parteTexto("tipo", tipo));
  }

  HttpResponse<String> reemplazarTutor(UUID tutor, Object predecesor, UUID key, byte[] bytes) throws Exception {
    return enviarTutor(
        "/api/familia/tutores/" + tutor + "/documentos/" + predecesor + "/reemplazo", key, bytes, token, true, "");
  }

  UUID documentoTutor(UUID tutor, String tipo, String estado, boolean vigente) {
    return documentoTutor(escuela, usuario, tutor, tipo, estado, vigente);
  }

  UUID documentoTutor(UUID escuelaId, UUID autor, UUID tutor, String tipo, String estado, boolean vigente) {
    return jdbc.sql(
            """
            INSERT INTO gestion_patin.documento(escuela_id,tutor_id,tipo,nombre_original,storage_key,mime_type,
              tamanio_bytes,estado,motivo_observacion,vigente,cargado_por)
            VALUES(:e,:t,:tipo,'documento',:k,'image/png',10,:s,CASE WHEN :s='OBSERVADO' THEN 'Imagen ilegible' END,:v,:a)
            RETURNING id
            """)
        .param("e", escuelaId).param("t", tutor).param("tipo", tipo).param("k", UUID.randomUUID().toString())
        .param("s", estado).param("v", vigente).param("a", autor).query(UUID.class).single();
  }

  int operacionesDeTutor(UUID tutor) {
    return jdbc.sql("SELECT count(*) FROM gestion_patin.operacion_carga_documental WHERE tutor_id=:t")
        .param("t", tutor).query(Integer.class).single();
  }

  @Test
  void cargaDeLosDosDniDeUnTutorPublicaUnaRaizPorLadoYLaRepeticionEsIdempotente() throws Exception {
    UUID tutor = tutorPropio();
    var kf = UUID.randomUUID();
    byte[] file = png();
    var r = cargarTutor(tutor, "DNI_TUTOR_FRENTE", kf, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    sinFugas(r);
    UUID doc = idDe(r);
    assertThat(fila(doc)).containsEntry("tutor_id", tutor).containsEntry("deportista_id", null)
        .containsEntry("vigente", true).containsEntry("estado", "CARGADO").containsEntry("serie_id", doc)
        .containsEntry("documento_anterior_id", null).containsEntry("cargado_por", usuario);
    assertThat(fase(kf)).isEqualTo("PUBLICADA");
    assertThat(auditoriasDeCarga()).isEqualTo(1);
    assertThat(cargarTutor(tutor, "DNI_TUTOR_DORSO", UUID.randomUUID(), file).statusCode()).isEqualTo(201);
    var repetida = cargarTutor(tutor, "DNI_TUTOR_FRENTE", kf, file);
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(idDe(repetida)).isEqualTo(doc);
    assertThat(POSTS.get()).isEqualTo(2);
    // Otro DNI vigente del mismo lado con otra clave: conflicto definitivo (como el del deportista).
    var otra = cargarTutor(tutor, "DNI_TUTOR_FRENTE", UUID.randomUUID(), file);
    assertThat(otra.statusCode()).as(otra.body()).isEqualTo(409);
    assertThat(otra.body()).contains(NO_REPETIBLE);
    assertThat(POSTS.get()).isEqualTo(2);
  }

  /**
   * U21-BIS C2: un adulto que la familia DECLARÓ (sin cuenta, sin verificar) sigue las reglas vigentes de la carga: su familia
   * puede cargar su DNI como el de cualquier tutor activo propio, y cargarlo no verifica su identidad. Uno declarado por otra
   * familia es el mismo 404.
   */
  @Test
  void unAdultoDeclaradoPorLaFamiliaSigueLasReglasVigentesDeLaCargaYNoQuedaVerificado() throws Exception {
    UUID declarado = nuevoTutor(familia);
    jdbc.sql("UPDATE gestion_patin.tutor SET origen = 'FAMILIA', verificacion = 'DECLARADO', declarado_por = :u WHERE id = :t")
        .param("u", usuario).param("t", declarado).update();
    var r = cargarTutor(declarado, "DNI_TUTOR_FRENTE", UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(fila(idDe(r))).containsEntry("tutor_id", declarado).containsEntry("estado", "CARGADO");
    assertThat(jdbc.sql("SELECT verificacion FROM gestion_patin.tutor WHERE id = :t").param("t", declarado)
        .query(String.class).single()).as("cargar un DNI no verifica la identidad").isEqualTo("DECLARADO");

    UUID ajeno = nuevoTutor(new DatosDb(jdbc).familia(escuela, "Otra familia declarante", true));
    jdbc.sql("UPDATE gestion_patin.tutor SET origen = 'FAMILIA', verificacion = 'DECLARADO' WHERE id = :t")
        .param("t", ajeno).update();
    var ajena = cargarTutor(ajeno, "DNI_TUTOR_FRENTE", UUID.randomUUID(), png());
    assertThat(ajena.statusCode()).as(ajena.body()).isEqualTo(404);
    assertThat(ajena.body()).contains("TUTOR_NO_ENCONTRADO");
  }

  @Test
  void laRutaDeTutorSoloAdmiteLosDniDelTutorYNoLaTemporada() throws Exception {
    UUID tutor = tutorPropio();
    for (String tipo : List.of("OTRO", "DNI_DEPORTISTA_FRENTE", "APTO_FISICO", "CERTIFICADO_WADA")) {
      var r = cargarTutor(tutor, tipo, UUID.randomUUID(), png());
      assertThat(r.statusCode()).as(tipo + " " + r.body()).isEqualTo(422);
    }
    var conTemporada =
        enviarTutor("/api/familia/tutores/" + tutor + "/documentos", UUID.randomUUID(), png(), token, true,
            parteTexto("tipo", "DNI_TUTOR_FRENTE") + parteTexto("temporadaId", UUID.randomUUID().toString()));
    assertThat(conTemporada.statusCode()).as(conTemporada.body()).isEqualTo(422);
    assertThat(operacionesDeTutor(tutor)).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void unTutorAjenoInexistenteOInactivoEsSiempreElMismo404ySinEfectos() throws Exception {
    var datos = new DatosDb(jdbc);
    UUID otraFamilia = datos.familia(escuela, "Otra familia", true);
    UUID deOtraFamilia = nuevoTutor(otraFamilia);
    UUID otraEscuela = datos.escuela("otra-" + UUID.randomUUID());
    UUID tutorOtraEscuela = datos.tutor(otraEscuela, datos.familia(otraEscuela, "Ajena", true), "Aje", "Na");
    UUID inactivo = nuevoTutor(familia);
    datos.desactivarTutor(inactivo);
    String cuerpo = null;
    for (UUID candidato : List.of(UUID.randomUUID(), deOtraFamilia, tutorOtraEscuela, inactivo, atleta)) {
      var r = cargarTutor(candidato, "DNI_TUTOR_FRENTE", UUID.randomUUID(), png());
      assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
      assertThat(r.body()).contains("TUTOR_NO_ENCONTRADO");
      if (cuerpo == null) cuerpo = r.body();
      assertThat(r.body()).as("cuerpo uniforme").isEqualTo(cuerpo);
      sinFugas(r);
    }
    assertThat(POSTS.get()).isZero();
    assertThat(
            jdbc.sql("SELECT count(*) FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e")
                .param("e", escuela).query(Integer.class).single())
        .isZero();
  }

  @Test
  void conLaFamiliaInactivaLaSesionYaNoValeIgualQueEnLaCargaDelDeportista() throws Exception {
    UUID tutor = tutorPropio();
    new DatosDb(jdbc).desactivarFamilia(familia);
    var r = cargarTutor(tutor, "DNI_TUTOR_FRENTE", UUID.randomUUID(), png());
    var d = cargar(UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(d.statusCode());
    assertThat(r.statusCode()).isEqualTo(401);
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void adminSinSesionYSinCsrfNoPuedenCargarDocumentosDeTutores() throws Exception {
    UUID tutor = tutorPropio();
    String admin = tokens.emitir(new DatosDb(jdbc).admin(escuela, "admin3@example.invalid", true), Rol.ADMIN, escuela, null);
    String ruta = "/api/familia/tutores/" + tutor + "/documentos";
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), admin, true, parteTexto("tipo", "DNI_TUTOR_FRENTE")).statusCode())
        .isEqualTo(403);
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), "invalido", true, parteTexto("tipo", "DNI_TUTOR_FRENTE")).statusCode())
        .isEqualTo(401);
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), token, false, parteTexto("tipo", "DNI_TUTOR_FRENTE")).statusCode())
        .isEqualTo(403);
    assertThat(operacionesDeTutor(tutor)).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void reemplazoDeUnDniObservadoDeTutorHeredaLaSerieConservaAlPredecesorYAudita() throws Exception {
    UUID tutor = tutorPropio();
    UUID predecesor = documentoTutor(tutor, "DNI_TUTOR_DORSO", "OBSERVADO", true);
    var antes = fila(predecesor);
    var key = UUID.randomUUID();
    byte[] file = png();
    var r = reemplazarTutor(tutor, predecesor, key, file);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    sinFugas(r);
    UUID sucesor = idDe(r);
    assertThat(fila(sucesor)).containsEntry("documento_anterior_id", predecesor)
        .containsEntry("serie_id", antes.get("serie_id")).containsEntry("tutor_id", tutor)
        .containsEntry("vigente", true).containsEntry("tipo", "DNI_TUTOR_DORSO");
    assertThat(fila(predecesor)).containsEntry("estado", "OBSERVADO").containsEntry("motivo_observacion", "Imagen ilegible")
        .containsEntry("vigente", false);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
    assertThat(auditoriasDeCarga()).isZero();
    var repetida = reemplazarTutor(tutor, predecesor, key, file);
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(idDe(repetida)).isEqualTo(sucesor);
    assertThat(POSTS.get()).isEqualTo(1);
    // Ya reemplazado: otra clave es un conflicto definitivo.
    var tarde = reemplazarTutor(tutor, predecesor, UUID.randomUUID(), file);
    assertThat(tarde.statusCode()).as(tarde.body()).isEqualTo(409);
    assertThat(tarde.body()).contains(NO_REPETIBLE);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void elPredecesorDeUnTutorDebeSerDeEseTutorYUnDniObservado() throws Exception {
    UUID tutor = tutorPropio();
    UUID deOtro = documentoTutor(nuevoTutor(familia), "DNI_TUTOR_FRENTE", "OBSERVADO", true);
    UUID deDeportista = documentoDe(atleta, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", true);
    UUID otroTipo = documentoTutor(tutor, "OTRO", "OBSERVADO", true);
    for (UUID candidato : List.of(UUID.randomUUID(), deOtro, deDeportista, otroTipo)) {
      var r = reemplazarTutor(tutor, candidato, UUID.randomUUID(), png());
      assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
      assertThat(r.body()).contains(NO_ENCONTRADO);
    }
    for (String estado : List.of("CARGADO", "APROBADO")) {
      UUID p = documentoTutor(tutor, "DNI_TUTOR_FRENTE", estado, true);
      var r = reemplazarTutor(tutor, p, UUID.randomUUID(), png());
      assertThat(r.statusCode()).as(estado + r.body()).isEqualTo(409);
      assertThat(r.body()).contains(NO_REPETIBLE);
      jdbc.sql("UPDATE gestion_patin.documento SET vigente=false WHERE id=:id").param("id", p).update();
    }
    assertThat(POSTS.get()).isZero();
    // La ruta del deportista no alcanza documentos de un tutor, ni al revés.
    var cruzada = reemplazar(UUID.randomUUID(), png(), deOtro, token, true, "");
    assertThat(cruzada.statusCode()).as(cruzada.body()).isEqualTo(404);
    var inversa = reemplazarTutor(tutor, deDeportista, UUID.randomUUID(), png());
    assertThat(inversa.statusCode()).as(inversa.body()).isEqualTo(404);
  }

  @Test
  void dosReemplazosConcurrentesDelMismoDniDeTutorTienenUnSoloGanador() throws Exception {
    UUID tutor = tutorPropio();
    UUID predecesor = documentoTutor(tutor, "DNI_TUTOR_FRENTE", "OBSERVADO", true);
    byte[] file = png();
    var salida = new CyclicBarrier(2);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<HttpResponse<String>> intento =
          () -> {
            salida.await(5, TimeUnit.SECONDS);
            return reemplazarTutor(tutor, predecesor, UUID.randomUUID(), file);
          };
      var a = pool.submit(intento);
      var b = pool.submit(intento);
      var ra = a.get(25, TimeUnit.SECONDS);
      var rb = b.get(25, TimeUnit.SECONDS);
      assertThat(List.of(ra.statusCode(), rb.statusCode())).as(ra.body() + rb.body())
          .containsExactlyInAnyOrder(201, 409);
    }
    assertThat(POSTS.get()).as("el perdedor nunca transfiere").isEqualTo(1);
    assertThat(
            jdbc.sql("SELECT count(*) FROM gestion_patin.documento WHERE tutor_id=:t AND vigente AND tipo='DNI_TUTOR_FRENTE'")
                .param("t", tutor).query(Integer.class).single())
        .isEqualTo(1);
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  @Test
  void otroReemplazoActivoDelMismoDniDeTutorEsTransitorio() throws Exception {
    UUID tutor = tutorPropio();
    UUID predecesor = documentoTutor(tutor, "DNI_TUTOR_FRENTE", "OBSERVADO", true);
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    HOOK_SCANNER.set(
        () -> {
          entered.countDown();
          try {
            if (!release.await(7, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
          }
        });
    byte[] file = png();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var primero = pool.submit(() -> reemplazarTutor(tutor, predecesor, UUID.randomUUID(), file));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      var r = reemplazarTutor(tutor, predecesor, UUID.randomUUID(), file);
      assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
      assertThat(r.body()).contains(EN_CURSO);
      assertThat(POSTS.get()).isZero();
      release.countDown();
      assertThat(primero.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
    } finally {
      release.countDown();
    }
  }

  @Test
  void elReemplazoDeTutorNoAlcanzaATutoresAjenosInactivosNiAOtraEscuelaYPideSesionYCsrf() throws Exception {
    var datos = new DatosDb(jdbc);
    UUID propio = tutorPropio();
    UUID predecesor = documentoTutor(propio, "DNI_TUTOR_FRENTE", "OBSERVADO", true);
    UUID deOtraFamilia = nuevoTutor(datos.familia(escuela, "Otra familia", true));
    UUID observadoAjeno = documentoTutor(deOtraFamilia, "DNI_TUTOR_FRENTE", "OBSERVADO", true);
    UUID otraEscuela = datos.escuela("otra-" + UUID.randomUUID());
    UUID tutorOtraEscuela = datos.tutor(otraEscuela, datos.familia(otraEscuela, "Ajena", true), "Aje", "Na");
    UUID inactivo = nuevoTutor(familia);
    UUID observadoInactivo = documentoTutor(inactivo, "DNI_TUTOR_DORSO", "OBSERVADO", true);
    datos.desactivarTutor(inactivo);
    String cuerpo = null;
    for (var par : List.of(
        Map.entry(deOtraFamilia, observadoAjeno), Map.entry(tutorOtraEscuela, predecesor),
        Map.entry(inactivo, observadoInactivo), Map.entry(UUID.randomUUID(), predecesor))) {
      var r = reemplazarTutor(par.getKey(), par.getValue(), UUID.randomUUID(), png());
      assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
      assertThat(r.body()).contains("TUTOR_NO_ENCONTRADO");
      if (cuerpo == null) cuerpo = r.body();
      assertThat(r.body()).isEqualTo(cuerpo);
    }
    String admin = tokens.emitir(datos.admin(escuela, "admin4@example.invalid", true), Rol.ADMIN, escuela, null);
    String ruta = "/api/familia/tutores/" + propio + "/documentos/" + predecesor + "/reemplazo";
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), admin, true, "").statusCode()).isEqualTo(403);
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), "invalido", true, "").statusCode()).isEqualTo(401);
    assertThat(enviarTutor(ruta, UUID.randomUUID(), png(), token, false, "").statusCode()).isEqualTo(403);
    assertThat(POSTS.get()).isZero();
    for (UUID t : List.of(propio, deOtraFamilia, inactivo)) assertThat(operacionesDeTutor(t)).isZero();
    assertThat((Boolean) fila(predecesor).get("vigente")).isTrue();
  }

  @Test
  void unPredecesorDelOtroLadoDelMismoTutorNoSeReemplazaPorLaRutaDelOtroLadoYElDorsoSiSeReemplaza() throws Exception {
    UUID tutor = tutorPropio();
    UUID dorso = documentoTutor(tutor, "DNI_TUTOR_DORSO", "OBSERVADO", true);
    UUID frente = documentoTutor(tutor, "DNI_TUTOR_FRENTE", "APROBADO", true);
    // El reemplazo del dorso no toca el frente y publica un dorso: el tipo sale del predecesor.
    var r = reemplazarTutor(tutor, dorso, UUID.randomUUID(), png());
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat((String) JsonPath.read(r.body(), "$.tipo")).isEqualTo("DNI_TUTOR_DORSO");
    assertThat(fila(frente)).containsEntry("vigente", true).containsEntry("estado", "APROBADO");
    assertThat(operacionesDe(frente)).isZero();
  }

  // ---- U21: apto físico anual con metadatos --------------------------------------------------------

  static final String MEDICO = "Medico Sintetico";
  static final String MATRICULA = "MP 0001";

  String hace10Dias() {
    return java.time.LocalDate.now(com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto.ZONA)
        .minusDays(10)
        .toString();
  }

  UUID temporadaApto(int anio) {
    return new DatosDb(jdbc).temporada(escuela, anio, false);
  }

  String metadatos(String fecha, String nombre, String matricula) {
    return (fecha == null ? "" : parteTexto("fechaEmision", fecha))
        + (nombre == null ? "" : parteTexto("medicoNombre", nombre))
        + (matricula == null ? "" : parteTexto("medicoMatricula", matricula));
  }

  HttpResponse<String> cargarApto(UUID key, UUID temporada, String metadatos) throws Exception {
    return cargarArchivo(
        key,
        png(),
        token,
        true,
        "sintetico.png",
        "image/png",
        "APTO_FISICO",
        (temporada == null ? "" : parteTexto("temporadaId", temporada.toString())) + metadatos);
  }

  int operaciones() {
    return jdbc.sql("SELECT count(*) FROM gestion_patin.operacion_carga_documental WHERE escuela_id=:e")
        .param("e", escuela)
        .query(Integer.class)
        .single();
  }

  @Test
  void aptoSePublicaConSusMetadatosYLaRepeticionNoDuplica() throws Exception {
    UUID temporada = temporadaApto(2026);
    var key = UUID.randomUUID();
    String meta = metadatos(hace10Dias(), "  " + MEDICO + "  ", " " + MATRICULA + " ");
    var a = cargarApto(key, temporada, meta);
    assertThat(a.statusCode()).as(a.body()).isEqualTo(201);
    sinFugas(a);
    assertThat((String) JsonPath.read(a.body(), "$.tipo")).isEqualTo("APTO_FISICO");
    var fila = fila(idDe(a));
    assertThat(fila)
        .containsEntry("temporada_id", temporada)
        .containsEntry("medico_nombre", MEDICO)
        .containsEntry("medico_matricula", MATRICULA)
        .containsEntry("estado", "CARGADO")
        .containsEntry("vigente", true);
    assertThat(fila.get("fecha_emision").toString()).isEqualTo(hace10Dias());
    var b = cargarApto(key, temporada, meta);
    assertThat(b.statusCode()).as(b.body()).isEqualTo(200);
    assertThat(idDe(b)).isEqualTo(idDe(a));
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
    assertThat(auditorias("DOCUMENTO_CARGADO")).isEqualTo(1);
  }

  @Test
  void laMismaClaveConOtrosMetadatosOOtraTemporadaEsConflictoDefinitivo() throws Exception {
    UUID temporada = temporadaApto(2026);
    UUID otra = temporadaApto(2027);
    var key = UUID.randomUUID();
    assertThat(cargarApto(key, temporada, metadatos(hace10Dias(), MEDICO, MATRICULA)).statusCode()).isEqualTo(201);
    for (var distinta :
        List.of(
            cargarApto(key, temporada, metadatos(hace10Dias(), MEDICO, "MP 0002")),
            cargarApto(key, temporada, metadatos(hace10Dias(), "Otro Medico Sintetico", MATRICULA)),
            cargarApto(
                key,
                temporada,
                metadatos(java.time.LocalDate.parse(hace10Dias()).minusDays(1).toString(), MEDICO, MATRICULA)),
            cargarApto(key, otra, metadatos(hace10Dias(), MEDICO, MATRICULA)))) {
      assertThat(distinta.statusCode()).as(distinta.body()).isEqualTo(409);
      assertThat(distinta.body()).contains(NO_REPETIBLE).doesNotContain(MEDICO, MATRICULA);
    }
    assertThat(documentos()).isEqualTo(1);
    assertThat(POSTS.get()).isEqualTo(1);
  }

  @Test
  void aptoConMetadatosAusentesOInvalidosNoIniciaNingunaOperacion() throws Exception {
    UUID temporada = temporadaApto(2026);
    String futura =
        java.time.LocalDate.now(com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto.ZONA)
            .plusDays(2)
            .toString();
    for (String meta :
        List.of(
            "",
            metadatos(hace10Dias(), MEDICO, null),
            metadatos(hace10Dias(), null, MATRICULA),
            metadatos(null, MEDICO, MATRICULA),
            metadatos(futura, MEDICO, MATRICULA),
            metadatos("no-es-fecha", MEDICO, MATRICULA),
            metadatos("1999-12-31", MEDICO, MATRICULA),
            metadatos(hace10Dias(), "   ", MATRICULA),
            metadatos(hace10Dias(), "M".repeat(151), MATRICULA),
            metadatos(hace10Dias(), MEDICO, "***"),
            metadatos(hace10Dias(), MEDICO, "9".repeat(51)))) {
      var r = cargarApto(UUID.randomUUID(), temporada, meta);
      assertThat(r.statusCode()).as(r.body()).isEqualTo(400);
      assertThat(r.body()).contains("\"codigo\":\"VALIDACION\"").doesNotContain(MEDICO, MATRICULA, "no-es-fecha");
    }
    assertThat(operaciones()).isZero();
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void losMetadatosDelAptoSoloSeAceptanParaApto() throws Exception {
    var r =
        cargarArchivo(
            UUID.randomUUID(),
            png(),
            token,
            true,
            "sintetico.png",
            "image/png",
            "OTRO",
            metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(400);
    assertThat(r.body()).doesNotContain(MEDICO, MATRICULA);
    assertThat(operaciones()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void aptoSinTemporadaOConTemporadaAjenaEsArchivoInvalido() throws Exception {
    var ajena = new DatosDb(jdbc).temporada(new DatosDb(jdbc).escuela("otra-" + UUID.randomUUID()), 2026, false);
    for (UUID temporada : new UUID[] {null, ajena, UUID.randomUUID()}) {
      var r = cargarApto(UUID.randomUUID(), temporada, metadatos(hace10Dias(), MEDICO, MATRICULA));
      assertThat(r.statusCode()).as(r.body()).isEqualTo(422);
      assertThat(r.body()).contains("ARCHIVO_INVALIDO");
    }
    assertThat(documentos()).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void unSegundoAptoVigenteDeLaMismaTemporadaEsConflictoYOtraTemporadaConvive() throws Exception {
    UUID temporada = temporadaApto(2026);
    UUID siguiente = temporadaApto(2027);
    String meta = metadatos(hace10Dias(), MEDICO, MATRICULA);
    assertThat(cargarApto(UUID.randomUUID(), temporada, meta).statusCode()).isEqualTo(201);
    var segundo = cargarApto(UUID.randomUUID(), temporada, meta);
    assertThat(segundo.statusCode()).as(segundo.body()).isEqualTo(409);
    assertThat(segundo.body()).contains(NO_REPETIBLE);
    assertThat(cargarApto(UUID.randomUUID(), siguiente, meta).statusCode()).isEqualTo(201);
    assertThat(documentos()).isEqualTo(2);
    assertThat(POSTS.get()).isEqualTo(2);
  }

  UUID aptoObservado(UUID temporada) {
    return jdbc.sql(
            """
            INSERT INTO gestion_patin.documento(escuela_id,deportista_id,temporada_id,tipo,nombre_original,storage_key,
              mime_type,tamanio_bytes,estado,motivo_observacion,vigente,cargado_por,fecha_emision,medico_nombre,
              medico_matricula)
            VALUES(:e,:d,:t,'APTO_FISICO','documento',:k,'image/png',10,'OBSERVADO','Imagen ilegible',true,:a,
              DATE '2026-01-15','Medico Anterior','MP 9999') RETURNING id
            """)
        .param("e", escuela)
        .param("d", atleta)
        .param("t", temporada)
        .param("k", UUID.randomUUID().toString())
        .param("a", usuario)
        .query(UUID.class)
        .single();
  }

  @Test
  void reemplazarUnAptoObservadoHeredaLaTemporadaYTraeSusPropiosMetadatos() throws Exception {
    UUID temporada = temporadaApto(2026);
    UUID predecesor = aptoObservado(temporada);
    var r = reemplazar(UUID.randomUUID(), png(), predecesor, token, true, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    sinFugas(r);
    var nuevo = fila(idDe(r));
    assertThat(nuevo)
        .containsEntry("tipo", "APTO_FISICO")
        .containsEntry("temporada_id", temporada)
        .containsEntry("medico_nombre", MEDICO)
        .containsEntry("medico_matricula", MATRICULA)
        .containsEntry("documento_anterior_id", predecesor)
        .containsEntry("vigente", true);
    assertThat(fila(predecesor))
        .containsEntry("vigente", false)
        .containsEntry("estado", "OBSERVADO")
        .containsEntry("medico_nombre", "Medico Anterior")
        .containsEntry("medico_matricula", "MP 9999");
    assertThat(auditorias("DOCUMENTO_REEMPLAZADO")).isEqualTo(1);
  }

  @Test
  void reemplazarUnAptoSinMetadatosOConUnaTemporadaNuevaNoInicia() throws Exception {
    UUID predecesor = aptoObservado(temporadaApto(2026));
    var sin = reemplazar(UUID.randomUUID(), png(), predecesor, token, true, "");
    assertThat(sin.statusCode()).as(sin.body()).isEqualTo(400);
    var otraTemporada =
        reemplazar(
            UUID.randomUUID(),
            png(),
            predecesor,
            token,
            true,
            metadatos(hace10Dias(), MEDICO, MATRICULA) + parteTexto("temporadaId", UUID.randomUUID().toString()));
    assertThat(otraTemporada.statusCode()).as(otraTemporada.body()).isEqualTo(422);
    assertThat(operacionesDe(predecesor)).isZero();
    assertThat(POSTS.get()).isZero();
    assertThat((Boolean) fila(predecesor).get("vigente")).isTrue();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"CARGADO", "APROBADO", "VENCIDO"})
  void unAptoQueNoEstaObservadoNoSeReemplaza(String estado) throws Exception {
    UUID temporada = temporadaApto(2026);
    UUID predecesor = aptoObservado(temporada);
    jdbc.sql("UPDATE gestion_patin.documento SET estado=:s,motivo_observacion=NULL WHERE id=:i")
        .param("s", estado)
        .param("i", predecesor)
        .update();
    var r = reemplazar(UUID.randomUUID(), png(), predecesor, token, true, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE);
    assertThat(operacionesDe(predecesor)).isZero();
    assertThat(POSTS.get()).isZero();
  }

  @Test
  void elAptoDeOtroDeportistaSeResuelveComoDocumentoNoEncontrado() throws Exception {
    var d = new DatosDb(jdbc);
    UUID ajeno = d.deportista(escuela, "SINTETICO3", "Otro", "Atleta");
    UUID temporada = temporadaApto(2026);
    UUID predecesor =
        jdbc.sql(
                """
                INSERT INTO gestion_patin.documento(escuela_id,deportista_id,temporada_id,tipo,nombre_original,
                  storage_key,mime_type,tamanio_bytes,estado,motivo_observacion,vigente,cargado_por,fecha_emision,
                  medico_nombre,medico_matricula)
                VALUES(:e,:d,:t,'APTO_FISICO','documento',:k,'image/png',10,'OBSERVADO','x',true,:a,
                  DATE '2026-01-15','Medico Anterior','MP 9999') RETURNING id
                """)
            .param("e", escuela)
            .param("d", ajeno)
            .param("t", temporada)
            .param("k", UUID.randomUUID().toString())
            .param("a", usuario)
            .query(UUID.class)
            .single();
    var r = reemplazar(UUID.randomUUID(), png(), predecesor, token, true, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(404);
    assertThat(r.body()).contains(NO_ENCONTRADO);
    assertThat(operacionesDe(predecesor)).isZero();
  }

  /** Una operación de apto ya almacenada con sus datos (p. ej. tras un corte): se publica sin repetir Storage y con SUS datos. */
  UUID aptoAlmacenado(UUID key, byte[] file, UUID temporada) throws Exception {
    // La operación nace con los datos del apto desde la reserva: se siembra con su identidad completa (no se borra ninguna).
    UUID apto = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO gestion_patin.operacion_carga_documental(id,escuela_id,solicitante_id,deportista_id,tipo,
              temporada_id,storage_bucket,idempotencia,sha256_archivo,mime_type,tamanio_bytes,reserva_hasta,
              fecha_emision,medico_nombre,medico_matricula)
            VALUES(:id,:e,:u,:d,'APTO_FISICO',:t,'privado',:k,:sha,'image/png',:n,clock_timestamp()+interval '3 minutes',
              CAST(:f AS date),:mn,:mm)
            """)
        .param("id", apto)
        .param("e", escuela)
        .param("u", usuario)
        .param("d", atleta)
        .param("t", temporada)
        .param("k", key)
        .param("sha", java.security.MessageDigest.getInstance("SHA-256").digest(file))
        .param("n", (long) file.length)
        .param("f", hace10Dias())
        .param("mn", MEDICO)
        .param("mm", MATRICULA)
        .update();
    for (String e : List.of("TRANSFIRIENDO", "ALMACENADA"))
      jdbc.sql(
              "UPDATE gestion_patin.operacion_carga_documental SET estado=:s,version=version+1,"
                  + "reserva_hasta=clock_timestamp()+interval '3 minutes' WHERE id=:id")
          .param("s", e)
          .param("id", apto)
          .update();
    vencer(apto);
    return apto;
  }

  @Test
  void unAptoAlmacenadoSePublicaConLosDatosDeSuOperacionSinRepetirStorage() throws Exception {
    UUID temporada = temporadaApto(2026);
    var key = UUID.randomUUID();
    byte[] file = png();
    UUID id = aptoAlmacenado(key, file, temporada);
    var r = cargarApto(key, temporada, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    assertThat(idDe(r)).isEqualTo(id);
    assertThat(fase(key)).isEqualTo("PUBLICADA");
    assertThat(POSTS.get()).as("no se repite el POST a Storage").isZero();
    assertThat(fila(id))
        .containsEntry("tipo", "APTO_FISICO")
        .containsEntry("temporada_id", temporada)
        .containsEntry("medico_nombre", MEDICO)
        .containsEntry("medico_matricula", MATRICULA);
  }

  @Test
  void unAptoAlmacenadoNoSePublicaSiLaRepeticionTraeOtrosDatos() throws Exception {
    UUID temporada = temporadaApto(2026);
    var key = UUID.randomUUID();
    UUID id = aptoAlmacenado(key, png(), temporada);
    var r = cargarApto(key, temporada, metadatos(hace10Dias(), MEDICO, "MP 0002"));
    assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
    assertThat(r.body()).contains(NO_REPETIBLE).doesNotContain(MEDICO, MATRICULA, "MP 0002");
    assertThat(fase(key)).isEqualTo("ALMACENADA");
    assertThat(documentos()).isZero();
    assertThat(id).isNotNull();
  }

  // ---- U21: privacidad entre familias vinculadas al mismo deportista -------------------------------

  HttpResponse<String> obtener(String ruta, String sesion) throws Exception {
    return HttpClient.newHttpClient()
        .send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta))
                .header("Cookie", "BP_SESION=" + sesion)
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void losDatosDelAptoSoloLosVeLaFamiliaQueLoCargoYNingunOtroEndpointLosExpone() throws Exception {
    var d = new DatosDb(jdbc);
    UUID temporada = temporadaApto(2026);
    var subida = cargarApto(UUID.randomUUID(), temporada, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(subida.statusCode()).as(subida.body()).isEqualTo(201);
    assertThat(subida.body()).doesNotContain(MEDICO, MATRICULA);

    UUID otraFamilia = d.familia(escuela, "Segunda familia sintética", true);
    UUID otroUsuario = d.usuarioFamilia(escuela, otraFamilia, "segunda@example.invalid");
    d.vinculo(escuela, otraFamilia, atleta, "ACTIVO", false, d.admin(escuela, "admin2@example.invalid", true));
    String segunda = tokens.emitir(otroUsuario, Rol.FAMILIA, escuela, otraFamilia);
    String ruta = "/api/familia/deportistas/" + atleta + "/temporadas/" + temporada + "/apto-fisico";

    var propia = obtener(ruta, token);
    assertThat(propia.statusCode()).as(propia.body()).isEqualTo(200);
    assertThat((String) JsonPath.read(propia.body(), "$.estado")).isEqualTo("EN_REVISION");
    assertThat((String) JsonPath.read(propia.body(), "$.documento.medicoMatricula")).isEqualTo(MATRICULA);
    assertThat((Boolean) JsonPath.read(propia.body(), "$.documento.datosVisibles")).isTrue();

    var ajena = obtener(ruta, segunda);
    assertThat(ajena.statusCode()).as(ajena.body()).isEqualTo(200);
    assertThat((String) JsonPath.read(ajena.body(), "$.estado")).isEqualTo("EN_REVISION");
    assertThat((String) JsonPath.read(ajena.body(), "$.vigencia.hasta")).isEqualTo("2026-12-31");
    assertThat((Boolean) JsonPath.read(ajena.body(), "$.documento.datosVisibles")).isFalse();
    assertThat(ajena.body()).doesNotContain(MEDICO, MATRICULA, hace10Dias());

    // Ningún otro endpoint documental de la familia (listado, checklist) lleva los datos, ni para la que cargó ni para la otra.
    for (String sesion : List.of(token, segunda)) {
      for (String otra :
          List.of(
              "/api/familia/deportistas/" + atleta + "/documentos",
              "/api/familia/deportistas/" + atleta + "/checklist-documental")) {
        var r = obtener(otra, sesion);
        assertThat(r.statusCode()).as(otra + r.body()).isEqualTo(200);
        assertThat(r.body()).doesNotContain(MEDICO, MATRICULA, hace10Dias());
      }
    }

    // La familia no tiene ruta de archivo: la descarga es solo de ADMIN.
    UUID documento = idDe(subida);
    for (String sesion : List.of(token, segunda)) {
      var archivo = obtener("/api/familia/deportistas/" + atleta + "/documentos/" + documento + "/archivo", sesion);
      assertThat(archivo.statusCode()).isIn(404, 405);
    }
    var comoAdmin = obtener("/api/admin/deportistas/" + atleta + "/documentos/" + documento + "/archivo", token);
    assertThat(comoAdmin.statusCode()).isEqualTo(403);

    // Revocado el vínculo de la que cargó, deja de ver todo; la otra sigue sin ver los datos ajenos.
    jdbc.sql("UPDATE gestion_patin.familia_deportista SET estado='REVOCADO' WHERE familia_id=:f AND deportista_id=:d")
        .param("f", familia)
        .param("d", atleta)
        .update();
    assertThat(obtener(ruta, token).statusCode()).isEqualTo(404);
    var despues = obtener(ruta, segunda);
    assertThat(despues.statusCode()).isEqualTo(200);
    assertThat(despues.body()).doesNotContain(MEDICO, MATRICULA);
  }

  @Test
  void elMotivoDeLaObservacionDelAptoSoloLoVeLaFamiliaQueCargoPorTodosLosContratosFamiliares() throws Exception {
    var d = new DatosDb(jdbc);
    UUID temporada = temporadaApto(2026);
    var subida = cargarApto(UUID.randomUUID(), temporada, metadatos(hace10Dias(), MEDICO, MATRICULA));
    assertThat(subida.statusCode()).as(subida.body()).isEqualTo(201);
    jdbc.sql(
            "UPDATE gestion_patin.documento SET estado='OBSERVADO', motivo_observacion='MOTIVO_SENSIBLE',"
                + " version=version+1 WHERE id=:i")
        .param("i", idDe(subida))
        .update();
    UUID otraFamilia = d.familia(escuela, "Segunda familia sintética", true);
    UUID otroUsuario = d.usuarioFamilia(escuela, otraFamilia, "segunda@example.invalid");
    d.vinculo(escuela, otraFamilia, atleta, "ACTIVO", false, d.admin(escuela, "admin2@example.invalid", true));
    String segunda = tokens.emitir(otroUsuario, Rol.FAMILIA, escuela, otraFamilia);
    String apto = "/api/familia/deportistas/" + atleta + "/temporadas/" + temporada + "/apto-fisico";
    String lista = "/api/familia/deportistas/" + atleta + "/documentos";
    String checklist = "/api/familia/deportistas/" + atleta + "/checklist-documental";

    var propia = obtener(apto, token);
    assertThat((String) JsonPath.read(propia.body(), "$.estado")).isEqualTo("OBSERVADO");
    assertThat((String) JsonPath.read(propia.body(), "$.documento.motivoObservacion")).isEqualTo("MOTIVO_SENSIBLE");
    assertThat(obtener(lista, token).body()).contains("MOTIVO_SENSIBLE");

    var ajena = obtener(apto, segunda);
    assertThat((String) JsonPath.read(ajena.body(), "$.estado")).isEqualTo("OBSERVADO");
    assertThat((String) JsonPath.read(ajena.body(), "$.documento.estado")).isEqualTo("OBSERVADO");
    assertThat(ajena.body()).contains("APTO_OBSERVADO_REQUIERE_REEMPLAZO").doesNotContain("MOTIVO_SENSIBLE", MEDICO, MATRICULA);
    for (String ruta : List.of(lista, checklist)) {
      var r = obtener(ruta, segunda);
      assertThat(r.statusCode()).as(ruta + r.body()).isEqualTo(200);
      assertThat(r.body()).doesNotContain("MOTIVO_SENSIBLE", MEDICO, MATRICULA);
    }
    assertThat(obtener(lista, segunda).body()).contains("OBSERVADO");
  }

  /** U22-7a: multipart a la ruta ADMIN del comprobante, con las partes ya serializadas (la de archivo incluida). */
  HttpResponse<String> cargarComprobante(UUID key, String sesion, boolean csrf, String partesExtra) throws Exception {
    var client = HttpClient.newHttpClient();
    var c =
        client.send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + "/api/auth/csrf")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    String header = JsonPath.read(c.body(), "$.headerName");
    String cookie =
        c.headers().allValues("set-cookie").stream()
            .map(x -> x.split(";", 2)[0])
            .filter(x -> x.startsWith("XSRF-TOKEN="))
            .findFirst()
            .orElseThrow();
    String boundary = "sintetico-boundary";
    var body = new ByteArrayOutputStream();
    body.write(
        (partesExtra
                + "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"comprobante.png\"\r\nContent-Type:"
                + " image/png\r\n\r\n")
            .getBytes());
    body.write(png());
    body.write(("\r\n--" + boundary + "--\r\n").getBytes());
    var request =
        HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + puerto + "/api/admin/deportistas/" + atleta + "/comprobantes-pago"))
            .timeout(java.time.Duration.ofSeconds(20))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Idempotency-Key", key.toString())
            .header("Cookie", cookie + "; BP_SESION=" + sesion);
    if (csrf) request.header(header, cookie.substring(cookie.indexOf('=') + 1));
    return client.send(
        request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void adminCargaElComprobanteDePagoQueRespaldaElPagoYLaFamiliaNiLoCargaNiLoVe() throws Exception {
    var d = new DatosDb(jdbc);
    UUID admin = d.admin(escuela, "admin-comprobante@example.invalid", true);
    String sesionAdmin = tokens.emitir(admin, Rol.ADMIN, escuela, null);
    UUID key = UUID.randomUUID();

    // Solo la parte archivo; sin CSRF ni con sesión FAMILIA no se recibe nada.
    String tipo = "--sintetico-boundary\r\nContent-Disposition: form-data; name=\"tipo\"\r\n\r\nOTRO\r\n";
    assertThat(cargarComprobante(UUID.randomUUID(), sesionAdmin, true, tipo).statusCode()).isEqualTo(422);
    assertThat(cargarComprobante(UUID.randomUUID(), sesionAdmin, false, "").statusCode()).isEqualTo(403);
    assertThat(cargarComprobante(UUID.randomUUID(), token, true, "").statusCode()).isEqualTo(403);
    // Un ADMIN de otra escuela no alcanza al deportista.
    UUID otraEscuela = d.escuela("otra-" + UUID.randomUUID());
    String ajeno = tokens.emitir(d.admin(otraEscuela, "admin-ajeno@example.invalid", true), Rol.ADMIN, otraEscuela, null);
    var ajena = cargarComprobante(UUID.randomUUID(), ajeno, true, "");
    assertThat(ajena.statusCode()).as(ajena.body()).isEqualTo(404);
    assertThat(ajena.body()).contains("DEPORTISTA_NO_ENCONTRADO");
    assertThat(documentos()).isZero();

    var subida = cargarComprobante(key, sesionAdmin, true, "");
    assertThat(subida.statusCode()).as(subida.body()).isEqualTo(201);
    UUID comprobante = UUID.fromString(JsonPath.read(subida.body(), "$.id"));
    assertThat(subida.body()).contains("COMPROBANTE_PAGO_LICENCIA");
    var repetida = cargarComprobante(key, sesionAdmin, true, "");
    assertThat(repetida.statusCode()).as(repetida.body()).isEqualTo(200);
    assertThat(documentos()).isEqualTo(1);
    assertThat(jdbc.sql(
                "SELECT tipo || ':' || estado || ':' || (cargado_por = :a) || ':' || (deportista_id = :d)"
                    + " FROM gestion_patin.documento WHERE id = :id")
            .param("a", admin).param("d", atleta).param("id", comprobante).query(String.class).single())
        .isEqualTo("COMPROBANTE_PAGO_LICENCIA:CARGADO:true:true");

    // La familia no carga comprobantes ni los ve; la bandeja de revisión tampoco los lista; ADMIN sí lo ve.
    var familiar =
        cargarArchivo(UUID.randomUUID(), png(), token, true, "x.png", "image/png", "COMPROBANTE_PAGO_LICENCIA");
    assertThat(familiar.statusCode()).as(familiar.body()).isEqualTo(422);
    var listaFamilia = obtener("/api/familia/deportistas/" + atleta + "/documentos", token);
    assertThat(listaFamilia.statusCode()).isEqualTo(200);
    assertThat(listaFamilia.body()).doesNotContain(comprobante.toString());
    var bandeja = obtener("/api/admin/documentos/pendientes", sesionAdmin);
    assertThat(bandeja.statusCode()).as(bandeja.body()).isEqualTo(200);
    assertThat(bandeja.body()).doesNotContain(comprobante.toString());
    assertThat(obtener("/api/admin/deportistas/" + atleta + "/documentos", sesionAdmin).body())
        .contains(comprobante.toString());

    // El comprobante cargado respalda el pago único de la licencia (V34).
    UUID temporada = d.temporada(escuela, 2027, false);
    UUID licencia = d.licenciaVigente(escuela, atleta, temporada, "FEDERATIVA", admin);
    jdbc.sql(
            "INSERT INTO gestion_patin.pago_licencia (escuela_id, licencia_id, fecha_pago, comprobante_id, registrado_por)"
                + " VALUES (:e, :l, DATE '2026-03-01', :c, :a)")
        .param("e", escuela).param("l", licencia).param("c", comprobante).param("a", admin).update();
    assertThat(jdbc.sql("SELECT importe::text FROM gestion_patin.pago_licencia WHERE licencia_id = :l")
            .param("l", licencia).query(String.class).single())
        .isEqualTo("1000.00");
  }

  @Test
  void conElDeportistaInactivoNoSeCarganComprobantesNuevosYSeConservanLosCargados() throws Exception {
    var d = new DatosDb(jdbc);
    String sesionAdmin = tokens.emitir(d.admin(escuela, "admin-inactivo@example.invalid", true), Rol.ADMIN, escuela, null);
    var subida = cargarComprobante(UUID.randomUUID(), sesionAdmin, true, "");
    assertThat(subida.statusCode()).as(subida.body()).isEqualTo(201);
    UUID comprobante = UUID.fromString(JsonPath.read(subida.body(), "$.id"));

    jdbc.sql("UPDATE gestion_patin.deportista SET activo = false WHERE id = :d").param("d", atleta).update();
    var rechazada = cargarComprobante(UUID.randomUUID(), sesionAdmin, true, "");
    assertThat(rechazada.statusCode()).as(rechazada.body()).isEqualTo(409);
    assertThat(rechazada.body()).contains("DEPORTISTA_INACTIVO");
    assertThat(documentos()).isEqualTo(1);
    assertThat(obtener("/api/admin/deportistas/" + atleta + "/documentos", sesionAdmin).body())
        .contains(comprobante.toString());
  }
}
