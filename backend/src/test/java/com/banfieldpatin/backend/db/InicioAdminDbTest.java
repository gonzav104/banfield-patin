package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.DocumentoPendienteService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.empadronamiento.panel.PanelEmpadronamientoService;
import com.banfieldpatin.backend.familias.solicitudes.PendientesSolicitudesAdmin;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesCorreccionesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesResponsabilidadesPropiedades;
import com.banfieldpatin.backend.inicio.InicioAdmin;
import com.banfieldpatin.backend.inicio.InicioAdminService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** ADMIN indicators against PostgreSQL: each number matches the list it opens, and another school counts apart. */
@PruebaDb
@TestPropertySource(properties = { "banfield.competencias.habilitado=true", "banfield.empadronamiento.habilitado=true",
		"banfield.documentos.storage.habilitado=true" })
@EnableConfigurationProperties({ CompetenciasPropiedades.class, EmpadronamientoPropiedades.class })
@Import({ ConfigFamiliasAdminDb.class, DocumentoPendienteService.class, PanelEmpadronamientoService.class,
		InicioAdminService.class, InicioAdminDbTest.SolicitudesPendientes.class })
class InicioAdminDbTest extends BaseVinculosDb {

	/** The pending-request counter and its repository, with every request module off (the default). */
	@TestConfiguration
	@EnableConfigurationProperties({ SolicitudesFamiliaPropiedades.class, SolicitudesResponsabilidadesPropiedades.class,
			SolicitudesCorreccionesPropiedades.class })
	@ComponentScan(basePackageClasses = PendientesSolicitudesAdmin.class, useDefaultFilters = false,
			includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
					pattern = ".*\\.(PendientesSolicitudesAdmin|SolicitudesAdminRepository)"))
	static class SolicitudesPendientes {
	}

	@Autowired
	InicioAdminService inicio;
	@Autowired
	PanelEmpadronamientoService panel;

	@AfterEach
	void limpiar() {
		for (UUID escuela : List.of(escuelaA, escuelaB)) {
			jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
		}
	}

	@Test
	void indicatorsMatchTheirListsPerSchool() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID deportista = deportista("Lucia");
		jdbc.sql("""
				INSERT INTO gestion_patin.deportista_temporada(escuela_id, deportista_id, temporada_id)
				VALUES (:e, :d, :t)
				""").param("e", escuelaA).param("d", deportista).param("t", temporada).update();

		var vista = inicio.consultar(admin);
		assertThat(vista.deportistasActivos()).isEqualTo(1);
		assertThat(vista.documentosPorRevisar()).isZero();
		assertThat(vista.aptosPendientes()).isEqualTo(1);
		assertThat(vista.empadronamientosSinTerminar()).isEqualTo(1);
		assertThat(vista.competencias().proxima()).isNull();
		assertThat(vista.familias()).isZero();
		assertThat(vista.empadronamientosPorEstado())
				.isEqualTo(new InicioAdmin.EmpadronamientosPorEstado(1, 0, 0, 0, 0, 0));
		assertThat(vista.solicitudesFamiliaresPendientes()).isNull(); // every request module is off
		assertThat(inicio.aptosPendientes(admin, PageRequest.of(0, 20)).contenido()).singleElement()
				.satisfies(a -> assertThat(a.estado()).isEqualTo("FALTA"));
		assertThat(panel.consultar(admin, temporada, "SIN_TERMINAR", "", PageRequest.of(0, 20)).deportistas()
				.totalElementos()).isEqualTo(1);
		assertThat(inicio.consultar(adminDeB).deportistasActivos()).isZero();
		assertThat(inicio.consultar(adminDeB).temporada()).isNull();
		assertThat(inicio.consultar(adminDeB).aptosPendientes()).isNull();
		assertThat(inicio.consultar(adminDeB).empadronamientosPorEstado()).isNull();
		datos.familia(escuelaA, "Activa", true);
		datos.familia(escuelaA, "Inactiva", false);
		datos.familia(escuelaB, "Ajena", true);
		assertThat(inicio.consultar(admin).familias()).isEqualTo(1);
	}

	@Test
	void familiesAreRejected() {
		var familiar = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, UUID.randomUUID(), Rol.FAMILIA);
		assertThatThrownBy(() -> inicio.consultar(familiar)).isInstanceOf(ExcepcionNegocio.class);
		assertThatThrownBy(() -> inicio.aptosPendientes(familiar, PageRequest.of(0, 20)))
				.isInstanceOf(ExcepcionNegocio.class);
	}
}
