package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.DEPORTISTA_INACTIVO;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.ESTADO_SUSPENDIDO;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_APTO_VIGENTE;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_LICENCIA_VIGENTE;
import static com.banfieldpatin.backend.competencias.AdvertenciaCompetencia.SIN_TEMPORADA;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.spy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.ConsolidadoAdminService;
import com.banfieldpatin.backend.competencias.ConvocatoriaAdminService;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaRespuesta;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.ConsolidadoRespuesta;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.competencias.dto.EntradaHistorialConvocatoria;
import com.banfieldpatin.backend.competencias.dto.FilaConsolidado;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.competencias.dto.TotalesConvocatoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/**
 * F6-4 con los servicios reales conectados como runtime restringido y las concesiones aplicadas como en producción (las
 * advertencias leen licencias y documentos de otros módulos): totales, advertencias, respuesta de ADMIN e historial.
 */
@Tag("db")
class ConsolidadoRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;
	private static final LocalDate FECHA = LocalDate.of(V41CompetenciaDbTest.ANIO, 12, 15);
	private static final Instant LIMITE = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.SECONDS);

	private record Contexto(JdbcClient jdbc, JdbcClient owner, DatosDb datos, V41CompetenciaDbTest.Escenario e,
			CompetenciaAdminService competencias, ConvocatoriaAdminService convocatorias, ConsolidadoAdminService consolidado,
			TransactionTemplate tx, TransactionTemplate foto, UsuarioAutenticado admin) {

		<T> T en(Supplier<T> accion) {
			return tx.execute(t -> accion.get());
		}

		UUID borrador(LocalDate fecha, UUID... deportistas) {
			return borrador(TipoCompetencia.APM, fecha, deportistas);
		}

		UUID borrador(TipoCompetencia tipo, LocalDate fecha, UUID... deportistas) {
			UUID id = en(() -> competencias.crear(admin, new CompetenciaSolicitud(e.temporada(), "Copa", tipo,
					"San Pedro", fecha, LIMITE, null), SIN_DATOS)).id();
			en(() -> convocatorias.convocar(admin, id, List.of(deportistas), SIN_DATOS));
			return id;
		}

		UUID publicada(UUID... deportistas) {
			UUID id = borrador(FECHA, deportistas);
			en(() -> competencias.publicar(admin, id, version(id), SIN_DATOS));
			return id;
		}

		long version(UUID id) {
			return Long.parseLong(en(() -> competencias.obtener(admin, id)).version());
		}

		ConsolidadoRespuesta ver(UUID id, EstadoInscripcion filtro, boolean desconvocados) {
			return foto.execute(t -> consolidado.consolidado(admin, id, filtro, desconvocados, Pagina.pedir(0, 100)));
		}

		FilaConsolidado fila(UUID id, UUID deportista) {
			return ver(id, null, false).filas().contenido().stream().filter(f -> f.deportistaId().equals(deportista))
					.findFirst().orElseThrow();
		}

		FilaConsolidado responder(UUID id, FilaConsolidado fila, RespuestaFamilia respuesta, String observacion) {
			return en(() -> consolidado.responder(admin, id, fila.id(),
					new RespuestaAdminSolicitud(respuesta, observacion, Long.parseLong(fila.version())), SIN_DATOS));
		}

		List<EntradaHistorialConvocatoria> historial(UUID id, UUID convocatoria) {
			return en(() -> consolidado.historial(admin, id, convocatoria, Pagina.pedir(0, 100))).contenido();
		}

		UUID atleta(String dni, String nombre, String apellido) {
			UUID id = datos.deportista(e.escuela(), dni, nombre, apellido);
			temporada(id);
			return id;
		}

		void temporada(UUID deportista) {
			owner.sql("""
					INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id)
					VALUES (:e, :d, :t)
					""").param("e", e.escuela()).param("d", deportista).param("t", e.temporada()).update();
		}

		UUID licenciaAprobada(UUID deportista, String tipo) {
			UUID licencia = datos.licenciaVigente(e.escuela(), deportista, e.temporada(), tipo, e.admin());
			for (String estado : List.of("SOLICITADA", "APROBADA")) {
				owner.sql("UPDATE gestion_patin.licencia SET estado = :estado, version = version + 1, actualizado_por = :a "
						+ "WHERE id = :id").param("estado", estado).param("a", e.admin()).param("id", licencia).update();
			}
			return licencia;
		}

		void aptoAprobado(UUID deportista) {
			UUID documento = owner.sql("""
					INSERT INTO gestion_patin.documento (escuela_id, deportista_id, tipo, nombre_original, storage_key, mime_type,
					    tamanio_bytes, estado, cargado_por, temporada_id, fecha_emision, medico_nombre, medico_matricula)
					VALUES (:e, :d, 'APTO_FISICO', 'apto.pdf', :k, 'application/pdf', 100, 'CARGADO', :a, :t, '2027-01-01',
					    'Médica Sintética', '12345')
					RETURNING id
					""").param("e", e.escuela()).param("d", deportista).param("k", UUID.randomUUID().toString())
					.param("a", e.admin()).param("t", e.temporada()).query(UUID.class).single();
			owner.sql("UPDATE gestion_patin.documento SET estado = 'APROBADO', revisado_por = :a, revisado_en = now(), "
					+ "version = version + 1 WHERE id = :id").param("a", e.admin()).param("id", documento).update();
		}
	}

	@FunctionalInterface
	private interface Caso {
		void ejecutar(Contexto c) throws Exception;
	}

	private static void conRuntime(Caso caso) throws Exception {
		enBase(false, (url, owner, runtime, e) -> {
			conceder(url, "u22-1", "u22-3", "u22-7a", "u22-4", "u22-7b", "u22-8", "f6");
			var fuente = fuente(url, "banfield_runtime", "solo-en-testcontainers");
			var jdbc = spy(JdbcClient.create(fuente));
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(20));
			var manejador = new DataSourceTransactionManager(fuente);
			var foto = new TransactionTemplate(manejador);
			foto.setReadOnly(true);
			foto.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
			var c = new Contexto(jdbc, owner, new DatosDb(owner), e,
					new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC()),
					new ConvocatoriaAdminService(jdbc, auditoria, propiedades),
					new ConsolidadoAdminService(jdbc, auditoria, propiedades), new TransactionTemplate(manejador), foto,
					new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN));
			c.temporada(e.dep());
			c.temporada(e.otro());
			caso.ejecutar(c);
		});
	}

	private static void falla(Supplier<?> accion, String codigo) {
		assertThatThrownBy(accion::get).isInstanceOfSatisfying(ExcepcionNegocio.class,
				x -> assertThat(x.getCodigo()).isEqualTo(codigo));
	}

	@Test
	void losTotalesCoincidenConLosConvocadosYLasFilasSeFiltranOrdenanYPaginan() throws Exception {
		conRuntime(c -> {
			UUID zoe = c.atleta("32000001", "Zoe", "alvarez");
			UUID bea = c.atleta("32000002", "Bea", "Benitez");
			UUID id = c.publicada(c.e().dep(), c.e().otro(), zoe, bea);
			c.responder(id, c.fila(id, zoe), RespuestaFamilia.PARTICIPA, "Por teléfono");
			c.responder(id, c.fila(id, bea), RespuestaFamilia.NO_PARTICIPA, "Por teléfono");
			var otro = c.fila(id, c.e().otro());
			c.en(() -> c.convocatorias().desconvocar(c.admin(), id, otro.id(), new Desconvocatoria(0L, "Lesión"),
					SIN_DATOS));

			var todo = c.ver(id, null, false);
			assertThat(todo.totales()).isEqualTo(new TotalesConvocatoria(3, 1, 1, 1, 1));
			assertThat(todo.version()).isEqualTo(Long.toString(c.version(id)));
			assertThat(todo.filas().contenido()).extracting(FilaConsolidado::nombre).containsExactly("Zoe", "Bea", "Persona");

			var filtrado = c.ver(id, EstadoInscripcion.PARTICIPA, false);
			assertThat(filtrado.totales()).isEqualTo(todo.totales());
			assertThat(filtrado.filas().totalElementos()).isEqualTo(1);
			assertThat(filtrado.filas().contenido()).extracting(FilaConsolidado::deportistaId).containsExactly(zoe);
			assertThat(c.foto().execute(t -> c.consolidado().consolidado(c.admin(), id, null, false, Pagina.pedir(1, 2)))
					.filas().contenido()).extracting(FilaConsolidado::nombre).containsExactly("Persona");

			var fuera = c.ver(id, null, true).filas().contenido();
			assertThat(fuera).extracting(FilaConsolidado::deportistaId, FilaConsolidado::convocado,
					FilaConsolidado::motivoDesconvocatoria).containsExactly(tuple(c.e().otro(), false, "Lesión"));
			assertThat(c.ver(id, null, true).totales()).isEqualTo(todo.totales());

			// Otra escuela ve el mismo 404 que una competencia inexistente.
			UUID escuela = c.datos().escuela("f64-ajena");
			var ajeno = new UsuarioAutenticado(c.datos().admin(escuela, "f64@ajena.invalid", true), escuela, null, Rol.ADMIN);
			falla(() -> c.en(() -> c.consolidado().consolidado(ajeno, id, null, false, Pagina.pedir(0, 20))),
					"COMPETENCIA_NO_ENCONTRADA");
			falla(() -> c.en(() -> c.consolidado().historial(ajeno, id, otro.id(), Pagina.pedir(0, 20))),
					"COMPETENCIA_NO_ENCONTRADA");
		});
	}

	@Test
	void elListadoTraeLosTotalesDelConsolidadoEnUnaSolaConsultaYFiltraPorTipo() throws Exception {
		conRuntime(c -> {
			UUID zoe = c.atleta("32000001", "Zoe", "alvarez");
			UUID respondida = c.publicada(c.e().dep(), c.e().otro(), zoe);
			c.responder(respondida, c.fila(respondida, zoe), RespuestaFamilia.PARTICIPA, "Por teléfono");
			c.responder(respondida, c.fila(respondida, c.e().dep()), RespuestaFamilia.NO_PARTICIPA, "Por teléfono");
			var otro = c.fila(respondida, c.e().otro());
			c.en(() -> c.convocatorias().desconvocar(c.admin(), respondida, otro.id(), new Desconvocatoria(0L, "Lesión"),
					SIN_DATOS));
			UUID nacional = c.borrador(TipoCompetencia.NACIONAL, FECHA, c.e().dep());
			UUID vacia = c.en(() -> c.competencias().crear(c.admin(), new CompetenciaSolicitud(c.e().temporada(), "Copa",
					TipoCompetencia.APM, "San Pedro", FECHA, LIMITE, null), SIN_DATOS)).id();

			var filas = listar(c, null, true).contenido();
			assertThat(filas).extracting(CompetenciaRespuesta::id).containsExactlyInAnyOrder(respondida, nacional, vacia);
			for (CompetenciaRespuesta fila : filas) {
				assertThat(fila.convocatoria()).isEqualTo(c.ver(fila.id(), null, false).totales());
			}
			assertThat(filas).filteredOn(f -> f.id().equals(respondida)).singleElement().satisfies(
					f -> assertThat(f.convocatoria()).isEqualTo(new TotalesConvocatoria(2, 1, 1, 0, 1)));
			assertThat(listar(c, TipoCompetencia.NACIONAL, true)).satisfies(p -> {
				assertThat(p.totalElementos()).isEqualTo(1);
				assertThat(p.contenido()).extracting(CompetenciaRespuesta::id).containsExactly(nacional);
			});

			// Not asked for: no totals and not one query more. Asked for: a single one, however many rows.
			assertThat(listar(c, null, false).contenido()).allSatisfy(f -> assertThat(f.convocatoria()).isNull());
			assertThat(CompetenciaFamiliaRuntimeDbTest.sentencias(c.jdbc(), () -> listar(c, null, false))).isEqualTo(2);
			assertThat(CompetenciaFamiliaRuntimeDbTest.sentencias(c.jdbc(), () -> listar(c, null, true))).isEqualTo(3);
			assertThat(CompetenciaFamiliaRuntimeDbTest.sentencias(c.jdbc(),
					() -> listar(c, TipoCompetencia.NACIONAL, true))).isEqualTo(3);

			UUID escuela = c.datos().escuela("u10-ajena");
			var ajeno = new UsuarioAutenticado(c.datos().admin(escuela, "u10@ajena.invalid", true), escuela, null, Rol.ADMIN);
			assertThat(c.en(() -> c.competencias().listar(ajeno, null, null, null, true, Pagina.pedir(0, 20))).contenido())
					.isEmpty();
		});
	}

	private static Pagina<CompetenciaRespuesta> listar(Contexto c, TipoCompetencia tipo, boolean totales) {
		return c.en(() -> c.competencias().listar(c.admin(), null, null, tipo, totales, Pagina.pedir(0, 20)));
	}

	@Test
	void laFederativaSigueSirviendoSoloParaApmDuranteElCambioANacional() throws Exception {
		conRuntime(c -> {
			var e = c.e();
			UUID federativa = c.licenciaAprobada(e.dep(), "FEDERATIVA");
			c.licenciaAprobada(e.otro(), "NACIONAL");
			c.owner().sql("""
					INSERT INTO gestion_patin.licencia
					    (escuela_id, deportista_id, temporada_id, tipo, situacion, reemplaza_a, actualizado_por)
					VALUES (:e, :d, :t, 'NACIONAL', 'PENDIENTE_REEMPLAZO', :f, :a)
					""").param("e", e.escuela()).param("d", e.dep()).param("t", e.temporada())
					.param("f", federativa).param("a", e.admin()).update();

			UUID apm = c.borrador(FECHA, e.dep(), e.otro());
			UUID nacional = c.borrador(TipoCompetencia.NACIONAL, FECHA, e.dep(), e.otro());
			assertThat(c.fila(apm, e.dep()).advertencias()).doesNotContain(SIN_LICENCIA_VIGENTE);
			assertThat(c.fila(nacional, e.dep()).advertencias()).contains(SIN_LICENCIA_VIGENTE);
			assertThat(c.fila(apm, e.otro()).advertencias()).doesNotContain(SIN_LICENCIA_VIGENTE);
			assertThat(c.fila(nacional, e.otro()).advertencias()).doesNotContain(SIN_LICENCIA_VIGENTE);
		});
	}

	@Test
	void lasAdvertenciasSeVenEnElConsolidadoYEnLosCandidatosYNoBloquean() throws Exception {
		conRuntime(c -> {
			UUID enRegla = c.atleta("32000003", "Ana", "Regla");
			c.licenciaAprobada(enRegla, "FEDERATIVA");
			c.aptoAprobado(enRegla);
			// Licencia vigente pero sin aprobar.
			c.datos().licenciaVigente(c.e().escuela(), c.e().dep(), c.e().temporada(), "NACIONAL", c.e().admin());
			UUID id = c.publicada(enRegla, c.e().dep(), c.e().otro());

			assertThat(c.fila(id, enRegla).advertencias()).isEmpty();
			assertThat(c.fila(id, c.e().dep()).advertencias()).containsExactly(SIN_LICENCIA_VIGENTE, SIN_APTO_VIGENTE);

			// Después de convocado: baja, suspensión y pérdida de la fila de temporada avisan y no impiden responder.
			c.datos().desactivarDeportista(c.e().dep());
			c.owner().sql("UPDATE gestion_patin.deportista_temporada SET estado_deportivo = 'SUSPENDIDO' WHERE deportista_id = :d")
					.param("d", c.e().otro()).update();
			c.owner().sql("DELETE FROM gestion_patin.deportista_temporada WHERE deportista_id = :d").param("d", enRegla)
					.update();
			assertThat(c.fila(id, c.e().dep()).advertencias()).contains(DEPORTISTA_INACTIVO);
			assertThat(c.fila(id, c.e().otro()).advertencias()).contains(ESTADO_SUSPENDIDO);
			assertThat(c.fila(id, enRegla).advertencias()).containsExactly(SIN_TEMPORADA);
			assertThat(c.responder(id, c.fila(id, c.e().dep()), RespuestaFamilia.PARTICIPA, "Confirma").respuesta())
					.isEqualTo(EstadoInscripcion.PARTICIPA);

			var candidatos = c.en(() -> c.convocatorias().candidatos(c.admin(), id, Pagina.pedir(0, 100))).contenido();
			assertThat(candidatos).filteredOn(x -> x.deportistaId().equals(c.e().otro())).singleElement()
					.satisfies(x -> assertThat(x.advertencias())
							.containsExactly(SIN_LICENCIA_VIGENTE, SIN_APTO_VIGENTE, ESTADO_SUSPENDIDO));
			assertThat(candidatos).filteredOn(x -> x.deportistaId().equals(enRegla)).singleElement()
					.satisfies(x -> assertThat(x.advertencias()).containsExactly(SIN_TEMPORADA));

			// La vigencia se mira a la fecha de la competencia: la del año siguiente no la cubre el apto de esta temporada.
			c.temporada(enRegla);
			assertThat(c.fila(id, enRegla).advertencias()).isEmpty();
			UUID siguiente = c.borrador(LocalDate.of(V41CompetenciaDbTest.ANIO + 1, 1, 10), enRegla);
			assertThat(c.fila(siguiente, enRegla).advertencias()).containsExactly(SIN_APTO_VIGENTE);
		});
	}

	@Test
	void adminRegistraYCorrigeSoloEnAbiertaConHistorialYAuditoriaSinTexto() throws Exception {
		conRuntime(c -> {
			UUID borrador = c.borrador(FECHA, c.e().dep());
			falla(() -> c.responder(borrador, c.fila(borrador, c.e().dep()), RespuestaFamilia.PARTICIPA, "x"),
					"COMPETENCIA_NO_EDITABLE");

			UUID id = c.publicada(c.e().dep(), c.e().otro());
			var inicial = c.fila(id, c.e().dep());
			var primera = c.responder(id, inicial, RespuestaFamilia.PARTICIPA, "Aviso SECRETO");
			assertThat(primera.respuesta()).isEqualTo(EstadoInscripcion.PARTICIPA);
			assertThat(primera.respondidoPor()).isEqualTo(Rol.ADMIN);
			assertThat(primera.observacion()).isEqualTo("Aviso SECRETO");
			assertThat(primera.version()).isEqualTo("1");
			falla(() -> c.responder(id, inicial, RespuestaFamilia.NO_PARTICIPA, "otra"), "EDICION_DESACTUALIZADA");
			falla(() -> c.responder(id, primera, RespuestaFamilia.NO_PARTICIPA, "Aviso SECRETO"), "VALIDACION");

			// Pasado el límite (S4) ADMIN sigue pudiendo corregir.
			c.owner().sql("UPDATE gestion_patin.competencia SET fecha_limite_confirmacion = now() - interval '1 minute', "
					+ "version = version + 1 WHERE id = :id").param("id", id).update();
			var segunda = c.responder(id, primera, RespuestaFamilia.NO_PARTICIPA, "Cambió");
			assertThat(segunda.version()).isEqualTo("2");

			assertThat(c.historial(id, inicial.id()))
					.extracting(EntradaHistorialConvocatoria::evento, EntradaHistorialConvocatoria::estadoAnterior,
							EntradaHistorialConvocatoria::estadoNuevo, EntradaHistorialConvocatoria::actorId,
							EntradaHistorialConvocatoria::actorRol, EntradaHistorialConvocatoria::observacion)
					.containsExactly(
							tuple("RESPUESTA", EstadoInscripcion.PARTICIPA, EstadoInscripcion.NO_PARTICIPA, c.e().admin(),
									Rol.ADMIN, "Cambió"),
							tuple("RESPUESTA", EstadoInscripcion.SIN_RESPONDER, EstadoInscripcion.PARTICIPA, c.e().admin(),
									Rol.ADMIN, "Aviso SECRETO"),
							tuple("CONVOCADA", null, EstadoInscripcion.SIN_RESPONDER, c.e().admin(), Rol.ADMIN, null));
			var pagina = c.en(() -> c.consolidado().historial(c.admin(), id, inicial.id(), Pagina.pedir(1, 2)));
			assertThat(pagina.totalElementos()).isEqualTo(3);
			assertThat(pagina.contenido()).extracting(EntradaHistorialConvocatoria::evento).containsExactly("CONVOCADA");
			falla(() -> c.en(() -> c.consolidado().historial(c.admin(), borrador, inicial.id(), Pagina.pedir(0, 20))),
					"CONVOCATORIA_NO_ENCONTRADA");

			assertThat(c.owner().sql("SELECT count(*) || ':' || coalesce(bool_or(detalle::text LIKE '%SECRETO%'), false) "
					+ "FROM gestion_patin.auditoria WHERE recurso_id = :id AND accion = 'COMPETENCIA_RESPUESTA_ADMIN'")
					.param("id", id).query(String.class).single()).isEqualTo("2:false");

			var otra = c.fila(id, c.e().otro());
			c.en(() -> c.convocatorias().desconvocar(c.admin(), id, otra.id(), new Desconvocatoria(0L, "Lesión"),
					SIN_DATOS));
			var fuera = c.ver(id, null, true).filas().contenido().getFirst();
			falla(() -> c.responder(id, fuera, RespuestaFamilia.PARTICIPA, "x"), "CONVOCATORIA_NO_VIGENTE");

			// S5: cerrada, el listado se lee igual y no admite respuestas.
			var antes = c.ver(id, null, false);
			c.en(() -> c.competencias().cerrar(c.admin(), id, c.version(id), SIN_DATOS));
			falla(() -> c.responder(id, segunda, RespuestaFamilia.PARTICIPA, "tarde"), "COMPETENCIA_NO_EDITABLE");
			var despues = c.ver(id, null, false);
			assertThat(despues.totales()).isEqualTo(antes.totales());
			assertThat(despues.filas()).isEqualTo(antes.filas());
			assertThat(c.historial(id, inicial.id())).hasSize(3);
		});
	}
}
