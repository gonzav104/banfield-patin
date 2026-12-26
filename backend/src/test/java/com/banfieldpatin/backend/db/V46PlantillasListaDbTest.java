package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** V46: lo que la base garantiza por sí sola sobre las plantillas, aunque el servicio fallara. */
@Tag("db")
class V46PlantillasListaDbTest {

	private record Clave(UUID escuela, UUID temporada, String tipo, UUID actor) {
	}

	@Test
	void sinLaConcesionElRuntimeNoAccede() throws Exception {
		enBase((url, owner, runtime, e) -> {
			var clave = new Clave(e.escuela(), e.temporada(), "NACIONAL", e.admin());
			assertThatThrownBy(() -> cargar(runtime, clave, 1, "a")).hasStackTraceContaining("permission denied");
			conceder(url, "f7", "u10bis");
			UUID id = cargar(runtime, clave, 1, "a");
			evento(runtime, clave, id, "PROBADA", null);
			// Repetir el archivo de concesiones no cambia nada.
			conceder(url, "u10bis");
			for (String tabla : List.of("lista_plantilla", "lista_plantilla_evento")) {
				for (String sql : List.of("UPDATE gestion_patin." + tabla + " SET creado_por = creado_por", "DELETE FROM gestion_patin." + tabla,
						"TRUNCATE gestion_patin." + tabla + " CASCADE")) {
					assertThatThrownBy(() -> runtime.sql(sql).update()).as(sql).hasStackTraceContaining("permission denied");
					// Ni siquiera el dueño de la tabla.
					assertThatThrownBy(() -> owner.sql(sql).update()).as(sql).hasStackTraceContaining("inmutable");
				}
			}
			// La fecha la pone la base: el runtime no puede elegirla.
			assertThatThrownBy(() -> runtime.sql("""
					INSERT INTO gestion_patin.lista_plantilla_evento (escuela_id, temporada_id, tipo, plantilla_id, evento, creado_por, creado_en)
					VALUES (:e, :t, 'NACIONAL', :p, 'PROBADA', :a, now() - interval '1 year')
					""").param("e", e.escuela()).param("t", e.temporada()).param("p", id).param("a", e.admin()).update())
					.hasStackTraceContaining("permission denied");
		});
	}

	@Test
	void aislaPorEscuelaTemporadaYTipo() throws Exception {
		enBase((url, owner, runtime, e) -> {
			conceder(url, "f7", "u10bis");
			var datos = new DatosDb(owner);
			UUID otraEscuela = datos.escuela("plantillas-otra");
			UUID otroAdmin = datos.admin(otraEscuela, "plantillas-otra@admin.invalid", true);
			UUID otraTemporada = datos.temporada(e.escuela(), 2028, false);
			var clave = new Clave(e.escuela(), e.temporada(), "NACIONAL", e.admin());
			UUID id = cargar(runtime, clave, 1, "a");

			// La temporada y el autor tienen que ser de la misma escuela.
			assertThatThrownBy(() -> cargar(runtime, new Clave(otraEscuela, e.temporada(), "NACIONAL", otroAdmin), 1, "b"))
					.hasStackTraceContaining("fk_lista_plantilla_temporada_misma_escuela");
			assertThatThrownBy(() -> cargar(runtime, new Clave(e.escuela(), e.temporada(), "NACIONAL", otroAdmin), 2, "b"))
					.hasStackTraceContaining("PLANTILLA_ACTOR_NO_ADMIN");
			// Un evento no puede apuntar a una plantilla de otra escuela, temporada o tipo.
			for (var ajena : List.of(new Clave(e.escuela(), otraTemporada, "NACIONAL", e.admin()), new Clave(e.escuela(), e.temporada(), "APM", e.admin()),
					new Clave(otraEscuela, datos.temporada(otraEscuela, 2027, true), "NACIONAL", otroAdmin))) {
				assertThatThrownBy(() -> evento(runtime, ajena, id, "PROBADA", null)).as("%s", ajena)
						.hasStackTraceContaining("fk_lista_plantilla_evento_plantilla");
			}
			// La misma plantilla puede servir para otra temporada: es otra revisión, con su propio historial.
			cargar(runtime, new Clave(e.escuela(), otraTemporada, "NACIONAL", e.admin()), 1, "a");
			assertThatThrownBy(() -> cargar(runtime, clave, 2, "a")).hasStackTraceContaining("uq_lista_plantilla_contenido");
			assertThatThrownBy(() -> cargar(runtime, clave, 1, "b")).hasStackTraceContaining("PLANTILLA_REVISION_INVALIDA");
			assertThatThrownBy(() -> cargar(runtime, clave, 3, "b")).hasStackTraceContaining("PLANTILLA_REVISION_INVALIDA");
		});
	}

	@Test
	void soloActivaLoProbadoYEnOrden() throws Exception {
		enBase((url, owner, runtime, e) -> {
			conceder(url, "f7", "u10bis");
			var clave = new Clave(e.escuela(), e.temporada(), "NACIONAL", e.admin());
			UUID primera = cargar(runtime, clave, 1, "a");
			UUID segunda = cargar(runtime, clave, 2, "b");

			assertThatThrownBy(() -> evento(runtime, clave, primera, "ACTIVADA", 1)).hasStackTraceContaining("PLANTILLA_SIN_PRUEBA");
			evento(runtime, clave, primera, "PROBADA", null);
			// La prueba de una revisión no habilita a otra.
			assertThatThrownBy(() -> evento(runtime, clave, segunda, "ACTIVADA", 1)).hasStackTraceContaining("PLANTILLA_SIN_PRUEBA");
			assertThatThrownBy(() -> evento(runtime, clave, primera, "RETIRADA", 1)).hasStackTraceContaining("PLANTILLA_NO_VIGENTE");
			for (Integer vigencia : new Integer[] { null, 0, 2 }) {
				assertThatThrownBy(() -> evento(runtime, clave, primera, "ACTIVADA", vigencia)).as("%s", vigencia)
						.hasStackTraceContaining("PLANTILLA_VIGENCIA_INVALIDA");
			}
			assertThatThrownBy(() -> evento(runtime, clave, primera, "PROBADA", 1)).hasStackTraceContaining("PLANTILLA_VIGENCIA_INVALIDA");
			evento(runtime, clave, primera, "ACTIVADA", 1);
			assertThatThrownBy(() -> evento(runtime, clave, primera, "ACTIVADA", 1)).hasStackTraceContaining("PLANTILLA_VIGENCIA_INVALIDA");
			assertThatThrownBy(() -> evento(runtime, clave, segunda, "RETIRADA", 2)).hasStackTraceContaining("PLANTILLA_NO_VIGENTE");
			evento(runtime, clave, primera, "RETIRADA", 2);
			assertThatThrownBy(() -> evento(runtime, clave, primera, "RETIRADA", 3)).hasStackTraceContaining("PLANTILLA_NO_VIGENTE");
			evento(runtime, clave, primera, "ACTIVADA", 3);
			for (UUID actor : List.of(e.inactivo(), e.cuenta())) {
				assertThatThrownBy(() -> evento(runtime, new Clave(e.escuela(), e.temporada(), "NACIONAL", actor), primera, "PROBADA", null))
						.hasStackTraceContaining("PLANTILLA_ACTOR_NO_ADMIN");
			}
		});
	}

	/** Sin el bloqueo del servicio: aunque las dos vean el mismo historial, la base acepta una sola. */
	@Test
	void dosCambiosALaVezNoDejanDosVigentes() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var clave = new Clave(e.escuela(), e.temporada(), "NACIONAL", e.admin());
			var origen = V41CompetenciaDbTest.fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE);
			var runtime = JdbcClient.create(origen);
			UUID primera = cargar(runtime, clave, 1, "a");
			UUID segunda = cargar(runtime, clave, 2, "b");
			evento(runtime, clave, primera, "PROBADA", null);
			evento(runtime, clave, segunda, "PROBADA", null);
			var tx = new TransactionTemplate(new DataSourceTransactionManager(origen));
			try (var hilo = Executors.newSingleThreadExecutor()) {
				var otra = tx.execute(t -> {
					evento(runtime, clave, primera, "ACTIVADA", 1);
					// Ya validó contra el mismo historial y queda esperando a que termine esta transacción.
					var espera = hilo.submit(() -> evento(JdbcClient.create(origen), clave, segunda, "ACTIVADA", 1));
					assertThatThrownBy(() -> espera.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
					return espera;
				});
				assertThatThrownBy(() -> otra.get(10, TimeUnit.SECONDS)).hasStackTraceContaining("uq_lista_plantilla_evento_vigencia");
			}
			assertThat(owner.sql("SELECT plantilla_id FROM gestion_patin.lista_plantilla_evento WHERE evento = 'ACTIVADA'").query(UUID.class).list())
					.containsExactly(primera);
		});
	}

	private static UUID cargar(JdbcClient jdbc, Clave c, int revision, String letra) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id,
				    tamanio_bytes, sha256, mapa, avisos, creado_por)
				VALUES (:id, :e, :t, :tipo, :revision, 'privado', :objeto, 10, :sha, '{}'::jsonb, '[]'::jsonb, :a)
				""").param("id", id).param("e", c.escuela()).param("t", c.temporada()).param("tipo", c.tipo()).param("revision", revision)
				.param("objeto", UUID.randomUUID()).param("sha", letra.repeat(64)).param("a", c.actor()).update();
		return id;
	}

	private static void evento(JdbcClient jdbc, Clave c, UUID plantilla, String evento, Integer vigencia) {
		jdbc.sql("""
				INSERT INTO gestion_patin.lista_plantilla_evento (escuela_id, temporada_id, tipo, plantilla_id, evento, vigencia, creado_por)
				VALUES (:e, :t, :tipo, :p, :evento, CAST(:vigencia AS integer), :a)
				""").param("e", c.escuela()).param("t", c.temporada()).param("tipo", c.tipo()).param("p", plantilla).param("evento", evento)
				.param("vigencia", vigencia).param("a", c.actor()).update();
	}
}
