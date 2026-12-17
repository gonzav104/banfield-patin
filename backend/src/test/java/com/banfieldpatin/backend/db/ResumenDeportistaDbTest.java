package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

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
