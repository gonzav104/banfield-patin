package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.auditoria.ConsultaAuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** The audit read side as the restricted runtime role: filters, school isolation, self-audit and denied columns. */
@Tag("db")
class ConsultaAuditoriaRuntimeDbTest {

	@Test
	void adminReadsItsSchoolOnlyAndNeverSensitiveColumns() throws Exception {
		enBase(false, (url, owner, runtime, e) -> {
			conceder(url, "f9");
			var jdbc = JdbcClient.create(fuente(url, "banfield_runtime", "solo-en-testcontainers"));
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var servicio = new ConsultaAuditoriaService(jdbc, auditoria);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID recurso = UUID.randomUUID();
			auditoria.registrar(new EventoAuditoria(e.escuela(), e.admin(), AccionAuditoria.DOCUMENTO_DESCARGADO,
					"DOCUMENTO", recurso, java.util.Map.of(), new DatosSolicitud("203.0.113.9", "synthetic-agent")));
			var sinFiltros = new ConsultaAuditoriaService.Criterios(null, null, null, null, null);

			var porAccion = servicio.consultar(admin, new ConsultaAuditoriaService.Criterios(LocalDate.now().minusDays(1),
					LocalDate.now().plusDays(1), AccionAuditoria.DOCUMENTO_DESCARGADO, "DOCUMENTO", e.admin()),
					Pagina.pedir(0, 20), DatosSolicitud.NINGUNA);
			assertThat(porAccion.contenido()).singleElement().satisfies(evento -> {
				assertThat(evento.recursoId()).isEqualTo(recurso);
				assertThat(evento.usuario()).isNotBlank();
			});
			assertThat(servicio.consultar(admin, sinFiltros, Pagina.pedir(0, 20), DatosSolicitud.NINGUNA).contenido())
					.extracting(evento -> evento.accion()).contains("AUDITORIA_CONSULTADA");
			assertThat(servicio.filtros(admin).recursos()).contains("DOCUMENTO", "AUDITORIA");

			var otraEscuela = new UsuarioAutenticado(UUID.randomUUID(), UUID.randomUUID(), null, Rol.ADMIN);
			assertThat(jdbc.sql("SELECT count(id) FROM gestion_patin.auditoria WHERE escuela_id = :e")
					.param("e", otraEscuela.escuelaId()).query(Long.class).single()).isZero();
			var familia = new UsuarioAutenticado(UUID.randomUUID(), e.escuela(), UUID.randomUUID(), Rol.FAMILIA);
			assertThatThrownBy(() -> servicio.consultar(familia, sinFiltros, Pagina.pedir(0, 20), DatosSolicitud.NINGUNA))
					.isInstanceOf(ExcepcionNegocio.class);
			for (String prohibido : new String[] { "SELECT ip FROM gestion_patin.auditoria",
					"SELECT user_agent FROM gestion_patin.auditoria", "SELECT detalle FROM gestion_patin.auditoria",
					"DELETE FROM gestion_patin.auditoria", "UPDATE gestion_patin.auditoria SET accion = 'X'" }) {
				assertThatThrownBy(() -> jdbc.sql(prohibido).query().listOfRows()).as(prohibido)
						.rootCause().hasMessageContaining("permission denied");
			}
		});
	}
}
