package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.ChecklistDocumentalService;
import com.banfieldpatin.backend.documentos.apto.AptoFisicoService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.ficha.ResumenDeportistaService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** The athlete summary against PostgreSQL: season choice, block states, school isolation. */
@PruebaDb
@TestPropertySource(properties = { "banfield.competencias.habilitado=true", "banfield.empadronamiento.habilitado=true",
		"banfield.documentos.storage.habilitado=true" })
@EnableConfigurationProperties({ CompetenciasPropiedades.class, EmpadronamientoPropiedades.class })
@Import({ ConfigFamiliasAdminDb.class, ChecklistDocumentalService.class, AptoFisicoService.class,
		ResumenDeportistaService.class })
class ResumenDeportistaDbTest extends BaseVinculosDb {
	@Autowired
	ResumenDeportistaService resumen;
	@Autowired
	ChecklistDocumentalService checklist;
	@Autowired
	AptoFisicoService aptos;
	@Autowired
	PlatformTransactionManager transacciones;
	UUID deportista;
	UUID anterior;
	UUID activa;

	@BeforeEach
	void preparar() {
		anterior = datos.temporada(escuelaA, 2025, false);
		activa = datos.temporada(escuelaA, 2026, true);
		deportista = deportista("Lucia");
		datos.vinculo(escuelaA, datos.familia(escuelaA, "Familia resumen", true), deportista, "ACTIVO", false, adminId);
	}

	@AfterEach
	void limpiar() {
		for (UUID escuela : List.of(escuelaA, escuelaB)) {
			jdbc.sql("DELETE FROM gestion_patin.empadronamiento WHERE escuela_id = :e").param("e", escuela).update();
			jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
		}
	}

	@Test
	void withTheModulesOffOnlyTheHistoryThatExistsIsSummarised() {
		var apagado = apagado();
		var vacio = apagado.consultar(admin, deportista, null);
		assertThat(vacio.empadronamiento()).isNull();
		assertThat(vacio.participaciones()).isNull();

		// An enrolment keeps its history forever, so the rows are rolled back instead of deleted.
		new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
			estado.setRollbackOnly();
			sembrarHistoria();
			var conHistoria = apagado.consultar(admin, deportista, null);
			assertThat(conHistoria.empadronamiento()).isNotNull().isNotEqualTo("SIN_TRAMITE");
			assertThat(conHistoria.participaciones()).extracting(p -> p.nombre()).containsExactly("Copa Sintetica");
		});
	}

	@Test
	void withoutReadPermissionTheSwitchedOffBlocksAreLeftOutAndTheRestIsSummarised() {
		var apagado = apagado();
		new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
			// The role and its grants disappear with the rollback, like the history.
			estado.setRollbackOnly();
			sembrarHistoria();
			String rol = "resumen_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
			jdbc.sql("CREATE ROLE " + rol).update();
			jdbc.sql("GRANT USAGE ON SCHEMA gestion_patin TO " + rol).update();
			jdbc.sql("GRANT SELECT ON ALL TABLES IN SCHEMA gestion_patin TO " + rol).update();
			jdbc.sql("REVOKE SELECT ON gestion_patin.empadronamiento, gestion_patin.inscripcion_competencia FROM " + rol)
					.update();
			jdbc.sql("SET LOCAL ROLE " + rol).update();

			var vista = apagado.consultar(admin, deportista, null);

			assertThat(vista.empadronamiento()).isNull();
			assertThat(vista.participaciones()).isNull();
			// The read was not voided: what the role may read is still there.
			assertThat(vista.temporadaId()).isEqualTo(activa);
			assertThat(vista.temporadas()).isNotEmpty();
			assertThat(vista.documentacion()).isNotNull();
		});
	}

	@Test
	void theHistoryOfOneAthleteOrSchoolNeverShowsInAnother() {
		var apagado = apagado();
		UUID otro = datos.deportista(escuelaA, "38" + (100000 + new java.util.Random().nextInt(899999)), "Otra", "Sintetica");
		new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
			estado.setRollbackOnly();
			sembrarHistoria();

			var vista = apagado.consultar(admin, otro, null);

			assertThat(vista.empadronamiento()).isNull();
			assertThat(vista.participaciones()).isNull();
			assertNotFound(() -> apagado.consultar(adminDeB, deportista, null), "DEPORTISTA_NO_ENCONTRADO");
			var familiar = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, UUID.randomUUID(), Rol.FAMILIA);
			assertThatThrownBy(() -> apagado.consultar(familiar, deportista, null))
					.isInstanceOfSatisfying(ExcepcionNegocio.class, e -> assertThat(e.getEstado().value()).isEqualTo(403));
		});
	}

	private ResumenDeportistaService apagado() {
		return new ResumenDeportistaService(jdbc, checklist, aptos,
				new EmpadronamientoPropiedades(false, Duration.ofSeconds(3)),
				new CompetenciasPropiedades(false, Duration.ofSeconds(3)), true);
	}

	private void sembrarHistoria() {
		datos.licenciaVigente(escuelaA, deportista, activa, "FEDERATIVA", adminId);
		jdbc.sql("""
				INSERT INTO gestion_patin.empadronamiento (escuela_id, deportista_id, temporada_id, actualizado_por)
				VALUES (:e, :d, :t, :a)
				""").param("e", escuelaA).param("d", deportista).param("t", activa).param("a", adminId).update();
		UUID competencia = jdbc.sql("""
				INSERT INTO gestion_patin.competencia
				    (escuela_id, temporada_id, nombre, tipo, lugar, fecha, fecha_limite_confirmacion, creado_por, actualizado_por)
				VALUES (:e, :t, 'Copa Sintetica', 'APM', 'Lugar', DATE '2026-09-01', TIMESTAMPTZ '2026-08-01T00:00:00Z', :a, :a) RETURNING id
				""").param("e", escuelaA).param("t", activa).param("a", adminId).query(UUID.class).single();
		jdbc.sql("""
				INSERT INTO gestion_patin.inscripcion_competencia (escuela_id, competencia_id, deportista_id, actualizado_por)
				VALUES (:e, :c, :d, :a)
				""").param("e", escuelaA).param("c", competencia).param("d", deportista).param("a", adminId).update();
	}

	@Test
	void defaultsToTheActiveSeasonAndSummarisesEveryBlock() {
		var vista = resumen.consultar(admin, deportista, null);
		assertThat(vista.temporadaId()).isEqualTo(activa);
		assertThat(vista.temporadas()).extracting(t -> t.anio()).containsExactly(2026, 2025);
		assertThat(vista.familiasActivas()).isEqualTo(1);
		assertThat(vista.deportivo()).isNull();
		assertThat(vista.documentacion().faltantes()).isEqualTo(2);
		assertThat(vista.apto()).isEqualTo("FALTA");
		assertThat(vista.empadronamiento()).isEqualTo("SIN_TRAMITE");
		assertThat(vista.participaciones()).isEmpty();
		assertThat(resumen.consultar(admin, deportista, anterior).temporadaId()).isEqualTo(anterior);
	}

	@Test
	void anotherSchoolAndUnknownSeasonAreNotFoundAndFamiliesAreRejected() {
		UUID ajena = datos.temporada(escuelaB, 2026, true);
		assertNotFound(() -> resumen.consultar(adminDeB, deportista, null), "DEPORTISTA_NO_ENCONTRADO");
		assertNotFound(() -> resumen.consultar(admin, deportista, ajena), "TEMPORADA_NO_ENCONTRADA");
		var familiar = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, UUID.randomUUID(), Rol.FAMILIA);
		assertThatThrownBy(() -> resumen.consultar(familiar, deportista, null))
				.isInstanceOfSatisfying(ExcepcionNegocio.class, e -> assertThat(e.getEstado().value()).isEqualTo(403));
	}

	private void assertNotFound(Runnable lectura, String codigo) {
		assertThatThrownBy(lectura::run).isInstanceOfSatisfying(ExcepcionNegocio.class, e -> {
			assertThat(e.getEstado().value()).isEqualTo(404);
			assertThat(e.getCodigo()).isEqualTo(codigo);
		});
	}
}
