package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.inicio.PendientesFamilia;
import com.banfieldpatin.backend.inicio.PendientesFamiliaService;
import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciaFamiliaService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.ConvocatoriaAdminService;
import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CambioPublicado;
import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaDeFamilia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaRespuesta;
import com.banfieldpatin.backend.competencias.dto.DeportistaConvocado;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** F6-3 con los servicios reales conectados como runtime restringido: aislamiento, plazo, estados y concurrencia. */
@Tag("db")
class CompetenciaFamiliaRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;
	private static final LocalDate FECHA = LocalDate.now().plusDays(90);
	private static final Instant LIMITE = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.SECONDS);
	private static final String NO_ENCONTRADA = "COMPETENCIA_NO_ENCONTRADA";

	/** La familia de {@code familia} tiene a {@code dep}; {@code vecina}, de la misma escuela, a {@code otro}. */
	private record Contexto(String url, JdbcClient owner, DatosDb datos, V41CompetenciaDbTest.Escenario e,
			CompetenciaAdminService competencias, ConvocatoriaAdminService convocatorias,
			CompetenciaFamiliaService portal, TransactionTemplate tx, UsuarioAutenticado admin, UsuarioAutenticado familia,
			UsuarioAutenticado vecina, UUID vinculo) {

		/** The application's own database role, the one the services run with. */
		JdbcClient runtime() {
			return JdbcClient.create(fuente(url, "banfield_runtime", "solo-en-testcontainers"));
		}

		<T> T en(Supplier<T> accion) {
			return tx.execute(t -> accion.get());
		}

		UUID borrador(UUID... deportistas) {
			UUID id = en(() -> competencias.crear(admin, new CompetenciaSolicitud(e.temporada(), "Copa", TipoCompetencia.APM,
					"San Pedro", FECHA, LIMITE, null), SIN_DATOS)).id();
			if (deportistas.length > 0) {
				en(() -> convocatorias.convocar(admin, id, List.of(deportistas), SIN_DATOS));
			}
			return id;
		}

		UUID publicada(UUID... deportistas) {
			UUID id = borrador(deportistas);
			en(() -> competencias.publicar(admin, id, version(id), SIN_DATOS));
			return id;
		}

		long version(UUID id) {
			return Long.parseLong(en(() -> competencias.obtener(admin, id)).version());
		}

		void editar(UUID id, String nombre, Instant limite) {
			long version = version(id);
			en(() -> competencias.actualizar(admin, id, new CompetenciaActualizacion(e.temporada(), nombre,
					TipoCompetencia.APM, "San Pedro", FECHA, limite, null, version, "MOTIVO-INTERNO " + version), SIN_DATOS));
		}

		ConvocatoriaRespuesta convocatoria(UUID id, UUID deportista) {
			return en(() -> convocatorias.listar(admin, id, Pagina.pedir(0, 100))).contenido().stream()
					.filter(f -> f.deportistaId().equals(deportista)).findFirst().orElseThrow();
		}

		void desconvocar(UUID id, ConvocatoriaRespuesta fila) {
			en(() -> convocatorias.desconvocar(admin, id, fila.id(),
					new Desconvocatoria(Long.parseLong(fila.version()), "MOTIVO-INTERNO"), SIN_DATOS));
		}

		List<CompetenciaDeFamilia> visibles(UsuarioAutenticado u) {
			var pagina = en(() -> portal.listar(u, Pagina.pedir(0, 100)));
			assertThat(pagina.habilitado()).isTrue();
			assertThat(pagina.totalElementos()).isEqualTo(pagina.contenido().size());
			return pagina.contenido();
		}

		CompetenciaDeFamilia detalle(UsuarioAutenticado u, UUID id) {
			return en(() -> portal.obtener(u, id)).competencia();
		}

		DeportistaConvocado responder(UsuarioAutenticado u, UUID id, UUID deportista, RespuestaFamilia r, long version) {
			return en(() -> portal.responder(u, versionSesion(u), id, deportista, new RespuestaSolicitud(r, version), SIN_DATOS));
		}

		DeportistaConvocado participa(UUID id, long version) {
			return responder(familia, id, e.dep(), RespuestaFamilia.PARTICIPA, version);
		}

		long versionSesion(UsuarioAutenticado u) {
			return owner.sql("SELECT version_sesion FROM gestion_patin.usuario WHERE id = :id").param("id", u.id())
					.query(Long.class).single();
		}

		long eventos(UUID id) {
			return owner.sql("SELECT count(*) FROM gestion_patin.inscripcion_competencia_historial "
					+ "WHERE competencia_id = :id AND tipo = 'RESPUESTA'").param("id", id).query(Long.class).single();
		}
	}

	@FunctionalInterface
	private interface Caso {
		void ejecutar(Contexto c) throws Exception;
	}

	private static void conRuntime(Caso caso) throws Exception {
		enBase((url, owner, runtime, e) -> {
			var datos = new DatosDb(owner);
			for (UUID deportista : List.of(e.dep(), e.otro())) {
				owner.sql("""
						INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id)
						VALUES (:e, :d, :t)
						""").param("e", e.escuela()).param("d", deportista).param("t", e.temporada()).update();
			}
			UUID familia = owner.sql("SELECT familia_id FROM gestion_patin.usuario WHERE id = :id").param("id", e.cuenta())
					.query(UUID.class).single();
			UUID vecina = datos.familia(e.escuela(), "Vecina", true);
			UUID cuentaVecina = datos.usuarioFamilia(e.escuela(), vecina, "vecina@familia.invalid");
			UUID vinculo = datos.vinculo(e.escuela(), familia, e.dep(), "ACTIVO", true, e.admin());
			datos.vinculo(e.escuela(), vecina, e.otro(), "ACTIVO", true, e.admin());
			var fuente = fuente(url, "banfield_runtime", "solo-en-testcontainers");
			var jdbc = JdbcClient.create(fuente);
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(20));
			caso.ejecutar(new Contexto(url, owner, datos, e,
					new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC()),
					new ConvocatoriaAdminService(jdbc, auditoria, propiedades),
					new CompetenciaFamiliaService(jdbc, auditoria, propiedades),
					new TransactionTemplate(new DataSourceTransactionManager(fuente)),
					new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN),
					new UsuarioAutenticado(e.cuenta(), e.escuela(), familia, Rol.FAMILIA),
					new UsuarioAutenticado(cuentaVecina, e.escuela(), vecina, Rol.FAMILIA), vinculo));
		});
	}

	private static void falla(Supplier<?> accion, String codigo) {
		assertThatThrownBy(accion::get).isInstanceOfSatisfying(ExcepcionNegocio.class,
				x -> assertThat(x.getCodigo()).isEqualTo(codigo));
	}

	@Test
	void laFamiliaVeLoPublicadoDeSusDeportistasYNadaDeLoAjeno() throws Exception {
		conRuntime(c -> {
			UUID borrador = c.borrador(c.e().dep());
			UUID canceladaSinPublicar = c.borrador(c.e().dep());
			c.en(() -> c.competencias().cancelar(c.admin(), canceladaSinPublicar, 0, "MOTIVO-INTERNO", SIN_DATOS));
			UUID ajena = c.publicada(c.e().otro());
			UUID compartida = c.publicada(c.e().dep(), c.e().otro());

			assertThat(c.visibles(c.familia())).extracting(CompetenciaDeFamilia::id).containsExactly(compartida);
			assertThat(c.visibles(c.familia()).getFirst().deportistas()).extracting(DeportistaConvocado::deportistaId)
					.containsExactly(c.e().dep());
			assertThat(c.visibles(c.vecina())).extracting(CompetenciaDeFamilia::id)
					.containsExactlyInAnyOrder(ajena, compartida);
			for (UUID oculta : List.of(borrador, canceladaSinPublicar, ajena, UUID.randomUUID())) {
				falla(() -> c.detalle(c.familia(), oculta), NO_ENCONTRADA);
				falla(() -> c.participa(oculta, 0), NO_ENCONTRADA);
			}
			falla(() -> c.responder(c.familia(), compartida, c.e().otro(), RespuestaFamilia.PARTICIPA, 0), NO_ENCONTRADA);
			falla(() -> c.responder(c.familia(), compartida, UUID.randomUUID(), RespuestaFamilia.PARTICIPA, 0),
					NO_ENCONTRADA);

			// Otra escuela: ni con el id de la competencia ni con el del deportista.
			UUID escuela = c.datos().escuela("f6-b");
			UUID familia = c.datos().familia(escuela, "B", true);
			var forastera = new UsuarioAutenticado(c.datos().usuarioFamilia(escuela, familia, "b@familia.invalid"), escuela,
					familia, Rol.FAMILIA);
			assertThat(c.visibles(forastera)).isEmpty();
			falla(() -> c.detalle(forastera, compartida), NO_ENCONTRADA);
			falla(() -> c.responder(forastera, compartida, c.e().dep(), RespuestaFamilia.PARTICIPA, 0), NO_ENCONTRADA);
			assertThat(c.eventos(compartida)).isZero();
		});
	}

	@Test
	void losPendientesLlevanElIdDeCadaCompetenciaYLoPierdenConElAcceso() throws Exception {
		conRuntime(c -> {
			// More than the 50 the portal used to search, all with the same name.
			List<UUID> publicadas = new ArrayList<>();
			for (int i = 0; i < 53; i++) {
				publicadas.add(c.publicada(c.e().dep(), c.e().otro()));
			}
			var pendientes = new PendientesFamiliaService(c.runtime(), new CompetenciasPropiedades(true, Duration.ofSeconds(20)),
					new EmpadronamientoPropiedades(false, Duration.ofSeconds(3)), false, false, Clock.systemUTC());

			var vista = c.en(() -> pendientes.consultar(c.familia()));
			assertThat(vista.deportistas()).extracting(PendientesFamilia.DeportistaPendiente::deportistaId)
					.containsExactly(c.e().dep());
			var tareas = vista.deportistas().getFirst().tareas();
			assertThat(tareas).extracting(PendientesFamilia.Tarea::referencia).containsOnly("Copa");
			assertThat(tareas).extracting(PendientesFamilia.Tarea::competenciaId)
					.containsExactlyInAnyOrderElementsOf(publicadas);
			assertThat(c.detalle(c.familia(), publicadas.getLast()).id()).isEqualTo(publicadas.getLast());

			// The link loses its access with the family: the id alone opens nothing, the server decides again.
			c.owner().sql("UPDATE gestion_patin.familia_deportista SET estado = 'REVOCADO', es_principal = false WHERE id = :id")
					.param("id", c.vinculo()).update();
			assertThat(c.en(() -> pendientes.consultar(c.familia())).deportistas()).isEmpty();
			falla(() -> c.detalle(c.familia(), publicadas.getFirst()), NO_ENCONTRADA);
			falla(() -> c.participa(publicadas.getFirst(), 0), NO_ENCONTRADA);
		});
	}

	@Test
	void responderCambiarYVerLosCambiosPublicados() throws Exception {
		conRuntime(c -> {
			UUID id = c.borrador(c.e().dep());
			c.editar(id, "Copa en borrador", LIMITE);
			c.en(() -> c.competencias().publicar(c.admin(), id, c.version(id), SIN_DATOS));
			assertThat(c.detalle(c.familia(), id).cambios()).isEmpty();
			assertThat(c.detalle(c.familia(), id).deportistas()).containsExactly(new DeportistaConvocado(c.e().dep(),
					"Persona", "Sintética", EstadoInscripcion.SIN_RESPONDER, true, true, "0"));

			assertThat(c.participa(id, 0)).extracting(DeportistaConvocado::respuesta, DeportistaConvocado::version)
					.containsExactly(EstadoInscripcion.PARTICIPA, "1");
			// Repetir la misma respuesta no escribe; con versión vieja no pasa.
			assertThat(c.participa(id, 1).version()).isEqualTo("1");
			falla(() -> c.participa(id, 0), "EDICION_DESACTUALIZADA");
			assertThat(c.responder(c.familia(), id, c.e().dep(), RespuestaFamilia.NO_PARTICIPA, 1).version()).isEqualTo("2");
			assertThat(c.eventos(id)).isEqualTo(2);
			assertThat(c.owner().sql("SELECT respondido_por FROM gestion_patin.inscripcion_competencia WHERE competencia_id = :id")
					.param("id", id).query(UUID.class).single()).isEqualTo(c.familia().id());
			assertThat(c.owner().sql("SELECT count(*) FROM gestion_patin.auditoria WHERE recurso_id = :id "
					+ "AND accion = 'COMPETENCIA_RESPUESTA_FAMILIA' AND detalle::text NOT LIKE '%Persona%'").param("id", id)
					.query(Long.class).single()).isEqualTo(2);

			c.editar(id, "Copa Dos", LIMITE);
			assertThat(c.detalle(c.familia(), id).cambios())
					.extracting(CambioPublicado::campo, CambioPublicado::valorAnterior, CambioPublicado::valorNuevo)
					.containsExactly(org.assertj.core.groups.Tuple.tuple("nombre", "Copa en borrador", "Copa Dos"));
			assertThat(c.detalle(c.familia(), id).toString()).doesNotContain("MOTIVO-INTERNO");
		});
	}

	@Test
	void elPlazoLoFijaElServidorYSePuedeExtender() throws Exception {
		conRuntime(c -> {
			UUID id = c.publicada(c.e().dep());
			c.editar(id, "Copa", Instant.now().minusSeconds(1));
			assertThat(c.detalle(c.familia(), id).deportistas().getFirst().puedeResponder()).isFalse();
			falla(() -> c.participa(id, 0), "FECHA_LIMITE_VENCIDA");
			c.editar(id, "Copa extendida", LIMITE);
			assertThat(c.detalle(c.familia(), id).deportistas().getFirst().puedeResponder()).isTrue();
			assertThat(c.participa(id, 0).version()).isEqualTo("1");
		});
	}

	@Test
	void unaRespuestaQueEsperaHastaDespuesDelLimiteSeRechaza() throws Exception {
		conRuntime(c -> {
			UUID id = c.publicada(c.e().dep());
			Instant limite = Instant.now().plusSeconds(4);
			c.editar(id, "Copa", limite);
			CompletableFuture<String> respuesta;
			try (Connection retenedor = retener(c, "SELECT 1 FROM gestion_patin.competencia WHERE id = '" + id
					+ "' FOR NO KEY UPDATE")) {
				respuesta = CompletableFuture.supplyAsync(() -> resultado(() -> c.participa(id, 0)));
				esperarBloqueadas(c.owner(), 1);
				Thread.sleep(Math.max(0, Duration.between(Instant.now(), limite).toMillis()) + 500);
				retenedor.commit();
			}
			assertThat(respuesta.get(30, TimeUnit.SECONDS)).isEqualTo("FECHA_LIMITE_VENCIDA");
			assertThat(c.eventos(id)).isZero();
		});
	}

	@Test
	void cerradaFinalizadaYCanceladaSeVenPeroNoAdmitenRespuestas() throws Exception {
		conRuntime(c -> {
			UUID cerrada = c.publicada(c.e().dep());
			c.en(() -> c.competencias().cerrar(c.admin(), cerrada, 1, SIN_DATOS));
			UUID finalizada = c.publicada(c.e().dep());
			c.en(() -> c.competencias().cerrar(c.admin(), finalizada, 1, SIN_DATOS));
			c.en(() -> c.competencias().finalizar(c.admin(), finalizada, 2, SIN_DATOS));
			UUID cancelada = c.publicada(c.e().dep());
			c.en(() -> c.competencias().cancelar(c.admin(), cancelada, 1, "MOTIVO-INTERNO", SIN_DATOS));
			assertThat(c.visibles(c.familia())).extracting(CompetenciaDeFamilia::estado).containsExactlyInAnyOrder(
					EstadoCompetencia.CERRADA, EstadoCompetencia.FINALIZADA, EstadoCompetencia.CANCELADA);
			assertThat(c.visibles(c.familia()).toString()).doesNotContain("MOTIVO-INTERNO");
			for (UUID id : List.of(cerrada, finalizada, cancelada)) {
				assertThat(c.detalle(c.familia(), id).deportistas().getFirst().puedeResponder()).isFalse();
				falla(() -> c.participa(id, 0), "COMPETENCIA_NO_EDITABLE");
			}
		});
	}

	@Test
	void elDesconvocadoVeQueYaNoEstaSalvoQueSeHayaQuitadoEnBorrador() throws Exception {
		conRuntime(c -> {
			UUID enBorrador = c.borrador(c.e().dep(), c.e().otro());
			c.desconvocar(enBorrador, c.convocatoria(enBorrador, c.e().dep()));
			c.en(() -> c.competencias().publicar(c.admin(), enBorrador, 0, SIN_DATOS));
			falla(() -> c.detalle(c.familia(), enBorrador), NO_ENCONTRADA);
			falla(() -> c.participa(enBorrador, 1), NO_ENCONTRADA);

			UUID publicada = c.publicada(c.e().dep(), c.e().otro());
			c.participa(publicada, 0);
			c.desconvocar(publicada, c.convocatoria(publicada, c.e().dep()));
			var fila = c.detalle(c.familia(), publicada).deportistas().getFirst();
			assertThat(fila.convocado()).isFalse();
			assertThat(fila.puedeResponder()).isFalse();
			assertThat(c.detalle(c.familia(), publicada).toString()).doesNotContain("MOTIVO-INTERNO");
			falla(() -> c.participa(publicada, 2), "CONVOCATORIA_NO_VIGENTE");
		});
	}

	@Test
	void publicacionYDesconvocatoriaRespetanElOrdenDelBloqueo() throws Exception {
		conRuntime(c -> {
			for (boolean publicarPrimero : List.of(false, true)) {
				UUID id = c.borrador(c.e().dep(), c.e().otro());
				var fila = c.convocatoria(id, c.e().dep());
				CountDownLatch iniciada = new CountDownLatch(1), ejecutar = new CountDownLatch(1);
				CountDownLatch primeraLista = new CountDownLatch(1), confirmar = new CountDownLatch(1);
				var antigua = CompletableFuture.supplyAsync(() -> resultado(() -> c.en(() -> {
					c.competencias().obtener(c.admin(), id); // Abre la transacción antes que la otra.
					iniciada.countDown();
					esperar(ejecutar);
					if (publicarPrimero) c.convocatorias().desconvocar(c.admin(), id, fila.id(),
							new Desconvocatoria(Long.parseLong(fila.version()), "motivo"), SIN_DATOS);
					else c.competencias().publicar(c.admin(), id, 0, SIN_DATOS);
					return null;
				})));
				assertThat(iniciada.await(10, TimeUnit.SECONDS)).isTrue();
				var primera = CompletableFuture.supplyAsync(() -> resultado(() -> c.en(() -> {
					if (publicarPrimero) c.competencias().publicar(c.admin(), id, 0, SIN_DATOS);
					else c.convocatorias().desconvocar(c.admin(), id, fila.id(),
							new Desconvocatoria(Long.parseLong(fila.version()), "motivo"), SIN_DATOS);
					primeraLista.countDown();
					esperar(confirmar);
					return null;
				})));
				try {
					assertThat(primeraLista.await(10, TimeUnit.SECONDS)).isTrue();
					ejecutar.countDown();
					esperarBloqueadas(c.owner(), 1);
				} finally {
					ejecutar.countDown();
					confirmar.countDown();
				}
				assertThat(primera.get(30, TimeUnit.SECONDS)).isEqualTo("OK");
				assertThat(antigua.get(30, TimeUnit.SECONDS)).isEqualTo("OK");
				if (publicarPrimero) assertThat(c.detalle(c.familia(), id).deportistas().getFirst().convocado()).isFalse();
				else falla(() -> c.detalle(c.familia(), id), NO_ENCONTRADA);
				assertThat(c.owner().sql("SELECT count(*) FROM gestion_patin.inscripcion_competencia_historial "
						+ "WHERE inscripcion_id = :id AND tipo = 'DESCONVOCADA'")
						.param("id", fila.id()).query(Long.class).single()).isEqualTo(1);
			}
		});
	}

	private static void esperar(CountDownLatch latch) {
		try {
			if (!latch.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Espera agotada");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	@Test
	void unVinculoRevocadoOUnaFamiliaInactivaNoVenNiResponden() throws Exception {
		conRuntime(c -> {
			UUID id = c.publicada(c.e().dep(), c.e().otro());
			CompletableFuture<String> respuesta;
			// Revocación en curso: la respuesta espera y relee el vínculo.
			try (Connection revocacion = retener(c, "UPDATE gestion_patin.familia_deportista SET estado = 'REVOCADO', "
					+ "es_principal = false WHERE id = '" + c.vinculo() + "'")) {
				respuesta = CompletableFuture.supplyAsync(() -> resultado(() -> c.participa(id, 0)));
				esperarBloqueadas(c.owner(), 1);
				revocacion.commit();
			}
			assertThat(respuesta.get(30, TimeUnit.SECONDS)).isEqualTo(NO_ENCONTRADA);
			assertThat(c.visibles(c.familia())).isEmpty();
			falla(() -> c.detalle(c.familia(), id), NO_ENCONTRADA);
			assertThat(c.eventos(id)).isZero();

			c.datos().desactivarFamilia(c.vecina().familiaId());
			assertThat(c.visibles(c.vecina())).isEmpty();
			falla(() -> c.responder(c.vecina(), id, c.e().otro(), RespuestaFamilia.PARTICIPA, 0), NO_ENCONTRADA);
		});
	}

	@Test
	void responderYCerrarSeSerializanEnCualquierOrden() throws Exception {
		conRuntime(c -> {
			UUID primero = c.publicada(c.e().dep());
			assertThat(encoladas(c, primero, () -> c.en(() -> c.competencias().cerrar(c.admin(), primero, 1, SIN_DATOS)),
					() -> c.participa(primero, 0))).containsExactly("OK", "COMPETENCIA_NO_EDITABLE");
			assertThat(c.eventos(primero)).isZero();

			UUID segundo = c.publicada(c.e().dep());
			assertThat(encoladas(c, segundo, () -> c.participa(segundo, 0),
					() -> c.en(() -> c.competencias().cerrar(c.admin(), segundo, 1, SIN_DATOS))))
					.containsExactly("OK", "OK");
			assertThat(c.eventos(segundo)).isEqualTo(1);
		});
	}

	@Test
	void responderYDesconvocarSeSerializanEnCualquierOrden() throws Exception {
		conRuntime(c -> {
			UUID primero = c.publicada(c.e().dep(), c.e().otro());
			var fila = c.convocatoria(primero, c.e().dep());
			assertThat(encoladas(c, primero, () -> {
				c.desconvocar(primero, fila);
				return null;
			}, () -> c.participa(primero, 0))).containsExactly("OK", "CONVOCATORIA_NO_VIGENTE");

			UUID segundo = c.publicada(c.e().dep(), c.e().otro());
			var otra = c.convocatoria(segundo, c.e().dep());
			assertThat(encoladas(c, segundo, () -> c.participa(segundo, 0), () -> {
				c.desconvocar(segundo, otra);
				return null;
			})).containsExactly("OK", "EDICION_DESACTUALIZADA");
		});
	}

	@Test
	void unaSesionRevocadaMientrasEsperaYaNoResponde() throws Exception {
		conRuntime(c -> {
			UUID id = c.publicada(c.e().dep());
			long anterior = c.versionSesion(c.familia());
			CompletableFuture<String> respuesta;
			try (Connection retenedor = retener(c,
					"SELECT 1 FROM gestion_patin.competencia WHERE id = '" + id + "' FOR NO KEY UPDATE")) {
				respuesta = CompletableFuture.supplyAsync(() -> resultado(() -> c.en(() -> c.portal().responder(c.familia(),
						anterior, id, c.e().dep(), new RespuestaSolicitud(RespuestaFamilia.PARTICIPA, 0L), SIN_DATOS))));
				esperarBloqueadas(c.owner(), 1);
				c.owner().sql("UPDATE gestion_patin.usuario SET version_sesion = version_sesion + 1 WHERE id = :id")
						.param("id", c.familia().id()).update();
				retenedor.commit();
			}
			assertThat(respuesta.get(30, TimeUnit.SECONDS)).isEqualTo("SESION_NO_VIGENTE");
			assertThat(c.eventos(id)).isZero();
		});
	}

	private static Connection retener(Contexto c, String sql) throws Exception {
		Connection retenedor = fuente(c.url(), "banfield_runtime", "solo-en-testcontainers").getConnection();
		retenedor.setAutoCommit(false);
		try (var s = retenedor.createStatement()) {
			s.execute(sql);
		}
		return retenedor;
	}

	/** Retiene la competencia, encola las dos acciones en orden y la libera: solapamiento seguro y orden conocido. */
	private static List<String> encoladas(Contexto c, UUID competencia, Supplier<?> primera, Supplier<?> segunda)
			throws Exception {
		CompletableFuture<String> a;
		CompletableFuture<String> b;
		try (Connection retenedor = retener(c,
				"SELECT 1 FROM gestion_patin.competencia WHERE id = '" + competencia + "' FOR NO KEY UPDATE")) {
			a = CompletableFuture.supplyAsync(() -> resultado(primera));
			esperarBloqueadas(c.owner(), 1);
			b = CompletableFuture.supplyAsync(() -> resultado(segunda));
			esperarBloqueadas(c.owner(), 2);
			retenedor.commit();
		}
		return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
	}

	private static String resultado(Supplier<?> accion) {
		try {
			accion.get();
			return "OK";
		} catch (ExcepcionNegocio e) {
			return e.getCodigo();
		} catch (RuntimeException e) {
			throw new CompletionException(e);
		}
	}

	private static void esperarBloqueadas(JdbcClient owner, int cantidad) throws InterruptedException {
		long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (owner.sql("""
				SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'
				""").query(Long.class).single() < cantidad) {
			assertThat(System.nanoTime()).as("esperando %d bloqueadas", cantidad).isLessThan(fin);
			Thread.sleep(20);
		}
	}
}
