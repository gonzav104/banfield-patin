package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.spy;

import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import com.banfieldpatin.backend.competencias.MotivoOmision;
import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.SituacionFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CambioPublicado;
import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaDeFamilia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.CompetenciasDeFamilia;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaRespuesta;
import com.banfieldpatin.backend.competencias.dto.DeportistaConvocado;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ResumenCompetenciasFamilia;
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
			var pagina = en(() -> portal.listar(u, null, Pagina.pedir(0, 100)));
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

		CompetenciasDeFamilia listado(SituacionFamilia situacion, int pagina, int tamanio) {
			return en(() -> portal.listar(familia, situacion, Pagina.pedir(pagina, tamanio)));
		}

		List<UUID> ids(SituacionFamilia situacion) {
			return listado(situacion, 0, 100).contenido().stream().map(CompetenciaDeFamilia::id).toList();
		}

		/** The home of the family with only the competitions module on. */
		List<PendientesFamilia.DeportistaPendiente> inicio() {
			return new PendientesFamiliaService(runtime(), new CompetenciasPropiedades(true, Duration.ofSeconds(20)),
					new EmpadronamientoPropiedades(false, Duration.ofSeconds(3)), false, false, Clock.systemUTC())
					.consultar(familia).deportistas();
		}

		UUID hermana() {
			UUID id = datos.deportista(e.escuela(), "20594103", "Hermana", "Sintética");
			owner.sql("""
					INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id)
					VALUES (:e, :d, :t)
					""").param("e", e.escuela()).param("d", id).param("t", e.temporada()).update();
			datos.vinculo(e.escuela(), familia.familiaId(), id, "ACTIVO", false, e.admin());
			return id;
		}

		void mover(UUID id, LocalDate fecha, Instant limite) {
			long version = version(id);
			en(() -> competencias.actualizar(admin, id, new CompetenciaActualizacion(e.temporada(), "Copa",
					TipoCompetencia.APM, "San Pedro", fecha, limite, null, version, "MOTIVO-INTERNO " + version), SIN_DATOS));
		}

		void sql(String sentencia, UUID id) {
			assertThat(owner.sql(sentencia).param("id", id).update()).isEqualTo(1);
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

			var vista = pendientes.consultar(c.familia());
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
			assertThat(pendientes.consultar(c.familia()).deportistas()).isEmpty();
			falla(() -> c.detalle(c.familia(), publicadas.getFirst()), NO_ENCONTRADA);
			falla(() -> c.participa(publicadas.getFirst(), 0), NO_ENCONTRADA);
		});
	}

	@Test
	void cadaCompetenciaCaeEnUnaSolaSituacionYElResumenLasCuentaTodas() throws Exception {
		conRuntime(c -> {
			UUID dep = c.e().dep();
			UUID hermana = c.hermana();
			LocalDate hoy = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
			LocalDate ayer = hoy.minusDays(1);

			// Two siblings, one answer: the competition is still pending.
			UUID aMedias = c.publicada(dep, hermana);
			c.participa(aMedias, 0);
			UUID distintas = c.publicada(dep, hermana);
			c.participa(distintas, 0);
			c.responder(c.familia(), distintas, hermana, RespuestaFamilia.NO_PARTICIPA, 0);
			// Only the sibling that no longer is called up had not answered.
			UUID conDesconvocada = c.publicada(dep, hermana);
			c.participa(conDesconvocada, 0);
			c.desconvocar(conDesconvocada, c.convocatoria(conDesconvocada, hermana));

			UUID vencida = c.publicada(dep);
			c.editar(vencida, "Copa", Instant.now().minusSeconds(1));
			UUID cerrada = c.publicada(dep);
			c.en(() -> c.competencias().cerrar(c.admin(), cerrada, 1, SIN_DATOS));
			UUID cancelada = c.publicada(dep);
			c.en(() -> c.competencias().cancelar(c.admin(), cancelada, 1, "MOTIVO-INTERNO", SIN_DATOS));
			UUID soloDesconvocada = c.publicada(dep, c.e().otro());
			c.desconvocar(soloDesconvocada, c.convocatoria(soloDesconvocada, dep));

			UUID finalizada = c.publicada(dep);
			c.en(() -> c.competencias().cerrar(c.admin(), finalizada, 1, SIN_DATOS));
			c.en(() -> c.competencias().finalizar(c.admin(), finalizada, 2, SIN_DATOS));
			UUID pasada = c.publicada(dep);
			c.mover(pasada, ayer, Instant.now().minus(Duration.ofDays(3)));

			UUID deHoy = c.publicada(dep); // still ahead: it goes to the history tomorrow
			c.mover(deHoy, hoy, Instant.now().minusSeconds(1));

			assertThat(c.ids(SituacionFamilia.PENDIENTES)).containsExactly(aMedias);
			c.mover(distintas, FECHA.minusDays(1), LIMITE); // both are ordered by the nearest date
			assertThat(c.ids(SituacionFamilia.RESPONDIDAS)).containsExactly(distintas, conDesconvocada);
			assertThat(c.ids(SituacionFamilia.CERRADAS)).startsWith(deHoy).containsExactlyInAnyOrder(vencida, deHoy,
					cerrada, cancelada, soloDesconvocada);
			assertThat(c.ids(SituacionFamilia.HISTORIAL)).containsExactly(finalizada, pasada); // the most recent first
			var resumen = new ResumenCompetenciasFamilia(1, 2, 5, 2, 1);
			for (SituacionFamilia situacion : SituacionFamilia.values()) {
				var pagina = c.listado(situacion, 0, 100);
				assertThat(pagina.resumen()).isEqualTo(resumen); // the same whatever the filter
				assertThat(pagina.totalElementos()).isEqualTo(pagina.contenido().size());
			}
			assertThat(c.listado(null, 0, 1).totalElementos()).isEqualTo(10);
			assertThat(c.ids(null)).hasSize(10).doesNotHaveDuplicates();
			assertThat(c.inicio()).singleElement().satisfies(d -> {
				assertThat(d.deportistaId()).isEqualTo(hermana);
				assertThat(d.tareas()).extracting(PendientesFamilia.Tarea::competenciaId).containsExactly(aMedias);
			});
		});
	}

	@Test
	void masDeCincuentaSeFiltranAntesDePaginarYElInicioCuentaLasMismas() throws Exception {
		conRuntime(c -> {
			UUID hermana = c.hermana();
			// The answered ones run later: by date alone they would fill the first pages.
			List<UUID> respondidas = new ArrayList<>();
			for (int i = 0; i < 12; i++) {
				UUID id = c.publicada(c.e().dep());
				c.participa(id, 0);
				respondidas.add(id);
			}
			List<UUID> pendientes = new ArrayList<>();
			for (int i = 0; i < 53; i++) {
				UUID id = c.publicada(c.e().dep(), hermana);
				c.mover(id, FECHA.minusDays(20), LIMITE.minus(Duration.ofHours(i)));
				pendientes.addFirst(id); // each one expires before the previous one
			}

			List<UUID> recorridas = new ArrayList<>();
			for (int pagina = 0; pagina < 3; pagina++) {
				var vista = c.listado(SituacionFamilia.PENDIENTES, pagina, 20);
				assertThat(vista.totalElementos()).isEqualTo(53);
				assertThat(vista.resumen()).isEqualTo(new ResumenCompetenciasFamilia(53, 12, 0, 0, 106));
				vista.contenido().forEach(x -> recorridas.add(x.id()));
			}
			assertThat(recorridas).containsExactlyElementsOf(pendientes);
			assertThat(c.listado(SituacionFamilia.PENDIENTES, 3, 20).contenido()).isEmpty();
			assertThat(c.ids(SituacionFamilia.RESPONDIDAS)).containsExactlyInAnyOrderElementsOf(respondidas);
			assertThat(c.listado(null, 0, 10).contenido()).extracting(CompetenciaDeFamilia::id)
					.isSubsetOf(respondidas); // without the parameter, the order of always
			assertThat(c.inicio().stream().mapToLong(d -> d.tareas().size()).sum()).isEqualTo(106);
		});
	}

	@Test
	void unDeportistaInactivoSoloDebeLoQueElServidorTodaviaLeDejaResponder() throws Exception {
		conRuntime(c -> {
			UUID dep = c.e().dep();
			UUID vigente = c.publicada(dep, c.e().otro());
			UUID vencida = c.publicada(dep);
			c.editar(vencida, "Copa", Instant.now().minusSeconds(1));
			UUID cerrada = c.publicada(dep);
			c.en(() -> c.competencias().cerrar(c.admin(), cerrada, 1, SIN_DATOS));
			UUID nueva = c.publicada(c.e().otro());
			c.sql("UPDATE gestion_patin.deportista SET activo = false WHERE id = :id", dep);

			assertThat(c.inicio()).singleElement().satisfies(d -> assertThat(d.tareas()).containsExactly(
					new PendientesFamilia.Tarea(PendientesFamilia.Tipo.COMPETENCIA_SIN_RESPONDER, "Copa", vigente)));
			assertThat(c.ids(SituacionFamilia.PENDIENTES)).containsExactly(vigente);
			assertThat(c.listado(null, 0, 1).resumen().respuestasPendientes()).isEqualTo(1);
			// No new call-up for someone inactive.
			var resultado = c.en(() -> c.convocatorias().convocar(c.admin(), nueva, List.of(dep), SIN_DATOS));
			assertThat(resultado.convocados()).isEmpty();
			assertThat(resultado.omitidos()).singleElement()
					.satisfies(o -> assertThat(o.motivo()).isEqualTo(MotivoOmision.DEPORTISTA_INACTIVO));

			// Each condition on its own takes the task away, and the server agrees by refusing the answer.
			c.sql("UPDATE gestion_patin.familia SET activa = false WHERE id = :id", c.familia().familiaId());
			sinNadaQueResponder(c, vigente);
			c.sql("UPDATE gestion_patin.familia SET activa = true WHERE id = :id", c.familia().familiaId());
			c.sql("UPDATE gestion_patin.familia_deportista SET estado = 'REVOCADO', es_principal = false WHERE id = :id",
					c.vinculo());
			sinNadaQueResponder(c, vigente);
			c.sql("UPDATE gestion_patin.familia_deportista SET estado = 'ACTIVO', es_principal = true WHERE id = :id", c.vinculo());

			assertThat(c.participa(vigente, 0).respuesta()).isEqualTo(EstadoInscripcion.PARTICIPA);
			assertThat(c.inicio()).isEmpty();
			assertThat(c.ids(SituacionFamilia.RESPONDIDAS)).containsExactly(vigente);
			c.desconvocar(vigente, c.convocatoria(vigente, dep));
			assertThat(c.ids(SituacionFamilia.CERRADAS)).contains(vigente);
		});
	}

	private static void sinNadaQueResponder(Contexto c, UUID id) {
		assertThat(c.inicio()).isEmpty();
		assertThat(c.listado(null, 0, 20).resumen()).isEqualTo(new ResumenCompetenciasFamilia(0, 0, 0, 0, 0));
		falla(() -> c.participa(id, 0), NO_ENCONTRADA);
	}

	@Test
	void elListadoHaceLasMismasConsultasConUnaCompetenciaQueConVarias() throws Exception {
		conRuntime(c -> {
			UUID hermana = c.hermana();
			var espia = spy(c.runtime());
			var portal = new CompetenciaFamiliaService(espia, mock(AuditoriaService.class),
					new CompetenciasPropiedades(true, Duration.ofSeconds(20)));
			c.publicada(c.e().dep());
			long conUna = sentencias(espia, () -> portal.listar(c.familia(), SituacionFamilia.PENDIENTES, Pagina.pedir(0, 20)));
			for (int i = 0; i < 6; i++) {
				c.publicada(c.e().dep(), hermana);
			}
			assertThat(sentencias(espia, () -> portal.listar(c.familia(), SituacionFamilia.PENDIENTES, Pagina.pedir(0, 20))))
					.isEqualTo(conUna).isEqualTo(4);
		});
	}

	static long sentencias(JdbcClient espia, Runnable accion) {
		clearInvocations(espia);
		accion.run();
		return mockingDetails(espia).getInvocations().stream().filter(i -> i.getMethod().getName().equals("sql")).count();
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
