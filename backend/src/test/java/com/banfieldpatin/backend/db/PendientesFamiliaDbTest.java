package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.ChecklistDocumentalService;
import com.banfieldpatin.backend.documentos.apto.AptoFisicoService;
import com.banfieldpatin.backend.inicio.PendientesFamilia;
import com.banfieldpatin.backend.inicio.PendientesFamiliaService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** FAMILIA tasks against PostgreSQL: only its own active athletes, only what it can act on. */
@PruebaDb
@TestPropertySource(properties = { "banfield.competencias.habilitado=true", "banfield.documentos.carga.habilitada=true" })
@EnableConfigurationProperties(CompetenciasPropiedades.class)
@Import({ ConfigFamiliasAdminDb.class, ChecklistDocumentalService.class, AptoFisicoService.class,
		PendientesFamiliaService.class })
class PendientesFamiliaDbTest extends BaseVinculosDb {
	@Autowired
	PendientesFamiliaService pendientes;

	@Test
	void listsOwnAthleteTasksAndNothingFromOtherFamilies() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia pendientes", true);
		UUID propio = deportista("Lucia");
		datos.vinculo(escuelaA, familia, propio, "ACTIVO", false, adminId);
		UUID ajeno = deportista("Ajena");
		datos.vinculo(escuelaA, datos.familia(escuelaA, "Otra familia", true), ajeno, "ACTIVO", false, adminId);
		var usuario = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA);

		// Without a sports row there is no upload for the family, so no apto task yet.
		assertThat(pendientes.consultar(usuario).deportistas()).singleElement()
				.satisfies(d -> assertThat(d.tareas()).extracting(PendientesFamilia.Tarea::tipo)
						.doesNotContain(PendientesFamilia.Tipo.APTO_PENDIENTE));
		jdbc.sql("""
				INSERT INTO gestion_patin.deportista_temporada(escuela_id, deportista_id, temporada_id) VALUES (:e, :d, :t)
				""").param("e", escuelaA).param("d", propio).param("t", temporada).update();

		var vista = pendientes.consultar(usuario);
		assertThat(vista.habilitado()).isTrue();
		assertThat(vista.deportistas()).singleElement().satisfies(d -> {
			assertThat(d.deportistaId()).isEqualTo(propio);
			assertThat(d.tareas()).extracting(PendientesFamilia.Tarea::tipo).containsExactly(
					PendientesFamilia.Tipo.DOCUMENTO_FALTANTE, PendientesFamilia.Tipo.DOCUMENTO_FALTANTE,
					PendientesFamilia.Tipo.APTO_PENDIENTE);
		});
	}

	@Test
	void adminsAreRejected() {
		assertThatThrownBy(() -> pendientes.consultar(admin)).isInstanceOf(ExcepcionNegocio.class);
	}
}
