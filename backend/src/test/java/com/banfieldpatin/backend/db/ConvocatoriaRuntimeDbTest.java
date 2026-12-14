package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.ConvocatoriaAdminService;
import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaRespuesta;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** F6-2 con el servicio real conectado como runtime restringido, incluida la concurrencia sobre la competencia. */
@Tag("db")
class ConvocatoriaRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;
	private static final LocalDate FECHA = LocalDate.now().plusDays(90);
	private static final Instant LIMITE = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.SECONDS);

	private record Contexto(String url, JdbcClient owner, V41CompetenciaDbTest.Escenario e,
			CompetenciaAdminService competencias, ConvocatoriaAdminService convocatorias, TransactionTemplate tx,
			UsuarioAutenticado admin) {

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

		List<ConvocatoriaRespuesta> convocados(UUID id) {
			return en(() -> convocatorias.listar(admin, id, Pagina.pedir(0, 100))).contenido();
		}

		EstadoCompetencia estado(UUID id) {
			return en(() -> competencias.obtener(admin, id)).estado();
		}

		ConvocatoriaRespuesta desconvocar(UUID id, ConvocatoriaRespuesta fila) {
			return en(() -> convocatorias.desconvocar(admin, id, fila.id(),
					new Desconvocatoria(Long.parseLong(fila.version()), "Lesión"), SIN_DATOS));
		}
	}

	@FunctionalInterface
	private interface Caso {
		void ejecutar(Contexto c) throws Exception;
	}

	private static void conRuntime(Caso caso) throws Exception {
		enBase((url, owner, runtime, e) -> {
			for (UUID deportista : List.of(e.dep(), e.otro())) {
				owner.sql("""
						INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id)
						VALUES (:e, :d, :t)
						""").param("e", e.escuela()).param("d", deportista).param("t", e.temporada()).update();
			}
			var fuente = fuente(url, "banfield_runtime", "solo-en-testcontainers");
			var jdbc = JdbcClient.create(fuente);
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(20));
			caso.ejecutar(new Contexto(url, owner, e,
					new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC()),
					new ConvocatoriaAdminService(jdbc, auditoria, propiedades),
					new TransactionTemplate(new DataSourceTransactionManager(fuente)),
					new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN)));
		});
	}

	@Test
	void elCircuitoCompletoFuncionaConLosPermisosDelRuntime() throws Exception {
		conRuntime(c -> {
			UUID id = c.borrador();
			var admin = c.admin();
			assertThat(c.en(() -> c.convocatorias().candidatos(admin, id, Pagina.pedir(0, 20))).contenido())
					.allMatch(x -> x.elegible() && !x.convocado());
			assertThat(c.en(() -> c.convocatorias().convocarTodos(admin, id, SIN_DATOS)).convocados()).hasSize(2);
			c.en(() -> c.competencias().publicar(admin, id, 0, SIN_DATOS));
			var primera = c.convocados(id).getFirst();
			c.owner().sql("""
					UPDATE gestion_patin.inscripcion_competencia SET estado = 'PARTICIPA', observaciones = 'Aviso',
					    version = version + 1, actualizado_por = :a WHERE id = :id
					""").param("a", admin.id()).param("id", primera.id()).update();
			c.desconvocar(id, c.convocados(id).getFirst());
			assertThat(c.en(() -> c.convocatorias().convocar(admin, id, List.of(primera.deportistaId()), SIN_DATOS))
					.reconvocados()).containsExactly(primera.deportistaId());
			// Volver a convocar recupera la respuesta anterior.
			assertThat(c.convocados(id).getFirst().estado()).isEqualTo(EstadoInscripcion.PARTICIPA);
			c.en(() -> c.competencias().actualizar(admin, id, new CompetenciaActualizacion(c.e().temporada(), "Copa Dos",
					TipoCompetencia.APM, "San Pedro", FECHA, LIMITE, null, 1L, "Nuevo nombre"), SIN_DATOS));
			assertThat(c.en(() -> c.competencias().historial(admin, id, Pagina.pedir(0, 1))).contenido().getFirst().motivo())
					.isEqualTo("Nuevo nombre");
			c.en(() -> c.competencias().cerrar(admin, id, 2, SIN_DATOS));
			c.en(() -> c.competencias().finalizar(admin, id, 3, SIN_DATOS));
			assertThat(c.estado(id)).isEqualTo(EstadoCompetencia.FINALIZADA);
			UUID otra = c.borrador(c.e().dep());
			c.en(() -> c.competencias().cancelar(admin, otra, 0, "Lluvia", SIN_DATOS));
			assertThat(c.estado(otra)).isEqualTo(EstadoCompetencia.CANCELADA);
		});
	}

	@Test
	void dosDesconvocatoriasSimultaneasNoDejanUnaPublicadaSinConvocados() throws Exception {
		conRuntime(c -> {
			UUID id = c.borrador(c.e().dep(), c.e().otro());
			c.en(() -> c.competencias().publicar(c.admin(), id, 0, SIN_DATOS));
			var filas = c.convocados(id);
			var resultados = encoladas(c, id, () -> c.desconvocar(id, filas.get(0)), () -> c.desconvocar(id, filas.get(1)));
			assertThat(resultados).containsExactly("OK", "COMPETENCIA_SIN_CONVOCADOS");
			assertThat(c.convocados(id)).hasSize(1);
		});
	}

	@Test
	void desconvocarYPublicarSeSerializanEnCualquierOrden() throws Exception {
		conRuntime(c -> {
			UUID primero = c.borrador(c.e().dep());
			var fila = c.convocados(primero).getFirst();
			assertThat(encoladas(c, primero, () -> c.desconvocar(primero, fila),
					() -> c.en(() -> c.competencias().publicar(c.admin(), primero, 0, SIN_DATOS))))
					.containsExactly("OK", "COMPETENCIA_SIN_CONVOCADOS");
			assertThat(c.estado(primero)).isEqualTo(EstadoCompetencia.BORRADOR);

			UUID segundo = c.borrador(c.e().dep());
			var otra = c.convocados(segundo).getFirst();
			assertThat(encoladas(c, segundo, () -> c.en(() -> c.competencias().publicar(c.admin(), segundo, 0, SIN_DATOS)),
					() -> c.desconvocar(segundo, otra))).containsExactly("OK", "COMPETENCIA_SIN_CONVOCADOS");
			assertThat(c.convocados(segundo)).hasSize(1);
		});
	}

	@Test
	void cerrarYConvocarSeSerializanEnCualquierOrden() throws Exception {
		conRuntime(c -> {
			UUID primero = c.borrador(c.e().dep());
			c.en(() -> c.competencias().publicar(c.admin(), primero, 0, SIN_DATOS));
			assertThat(encoladas(c, primero, () -> c.en(() -> c.competencias().cerrar(c.admin(), primero, 1, SIN_DATOS)),
					() -> c.en(() -> c.convocatorias().convocar(c.admin(), primero, List.of(c.e().otro()), SIN_DATOS))))
					.containsExactly("OK", "COMPETENCIA_NO_EDITABLE");
			assertThat(c.convocados(primero)).hasSize(1);

			UUID segundo = c.borrador(c.e().dep());
			c.en(() -> c.competencias().publicar(c.admin(), segundo, 0, SIN_DATOS));
			assertThat(encoladas(c, segundo,
					() -> c.en(() -> c.convocatorias().convocar(c.admin(), segundo, List.of(c.e().otro()), SIN_DATOS)),
					() -> c.en(() -> c.competencias().cerrar(c.admin(), segundo, 1, SIN_DATOS)))).containsExactly("OK", "OK");
			assertThat(c.convocados(segundo)).hasSize(2);
		});
	}

	/**
	 * Retiene la competencia, encola las dos acciones en orden (cada una ya esperando el bloqueo) y la libera: el solapamiento
	 * es seguro y el orden conocido. Devuelve «OK» o el código de error de cada una.
	 */
	private static List<String> encoladas(Contexto c, UUID competencia, Supplier<?> primera, Supplier<?> segunda)
			throws Exception {
		CompletableFuture<String> a;
		CompletableFuture<String> b;
		try (Connection retenedor = fuente(c.url(), "banfield_runtime", "solo-en-testcontainers").getConnection()) {
			retenedor.setAutoCommit(false);
			try (var s = retenedor.createStatement()) {
				s.execute("SELECT 1 FROM gestion_patin.competencia WHERE id = '" + competencia + "' FOR NO KEY UPDATE");
			}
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
