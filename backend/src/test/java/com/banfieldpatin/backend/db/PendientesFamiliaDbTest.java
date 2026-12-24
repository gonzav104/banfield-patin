package com.banfieldpatin.backend.db;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.banfieldpatin.backend.documentos.EstadoRequisito;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.portal.empadronamiento.EstadoTramiteDeFamilia;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.inicio.PendientesFamilia;
import com.banfieldpatin.backend.inicio.PendientesFamiliaService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/** FAMILIA tasks against PostgreSQL: only its own active athletes, only what it can act on. */
@PruebaDb
@TestPropertySource(properties = { "banfield.competencias.habilitado=true", "banfield.documentos.carga.habilitada=true",
		"banfield.empadronamiento.habilitado=true" })
@EnableConfigurationProperties({ CompetenciasPropiedades.class, EmpadronamientoPropiedades.class })
@Import({ ConfigFamiliasAdminDb.class, PendientesFamiliaService.class })
class PendientesFamiliaDbTest extends BaseVinculosDb {
	@Autowired
	PendientesFamiliaService pendientes;
	@MockitoSpyBean
	JdbcClient consultas;

	@AfterEach
	void limpiar() {
		for (UUID escuela : List.of(escuelaA, escuelaB)) {
			jdbc.sql("DELETE FROM gestion_patin.documento WHERE escuela_id = :e").param("e", escuela).update();
			jdbc.sql("DELETE FROM gestion_patin.deportista_temporada WHERE escuela_id = :e").param("e", escuela).update();
		}
	}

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
	void reportsTheStateOfEveryOwnAthleteAndOnlyOwnOnes() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia estados", true);
		UUID conDatos = vinculado(familia, "Ana", "ACTIVO");
		UUID sinTemporada = vinculado(familia, "Bea", "ACTIVO");
		vinculado(familia, "Revocada", "REVOCADO");
		inscribir(temporada, conDatos);
		var usuario = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA);

		assertThat(pendientes.consultar(usuario).estados()).containsExactly(
				new PendientesFamilia.EstadoDeportista(conDatos, EstadoRequisito.FALTA, EstadoApto.FALTA,
						EstadoTramiteDeFamilia.SIN_INICIAR),
				// No sports row in the active season: not available, never «nothing missing».
				new PendientesFamilia.EstadoDeportista(sinTemporada, EstadoRequisito.FALTA, null, null));
		var deOtraEscuela = new UsuarioAutenticado(UUID.randomUUID(), escuelaB, familia, Rol.FAMILIA);
		assertThat(pendientes.consultar(deOtraEscuela).estados()).isEmpty();
		assertThat(pendientes.consultar(deOtraEscuela).deportistas()).isEmpty();
	}

	@Test
	void existingDocumentsDecideTheStatesAndTheTasks() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia documentos", true);
		UUID hijo = vinculado(familia, "Ana", "ACTIVO");
		inscribir(temporada, hijo);
		documento(hijo, "DNI_DEPORTISTA_FRENTE", "APROBADO", null);
		documento(hijo, "DNI_DEPORTISTA_DORSO", "OBSERVADO", null);
		documento(hijo, "APTO_FISICO", "CARGADO", temporada);

		var vista = pendientes.consultar(new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA));

		// The observed side wins over the approved one; an apto under review waits for the club.
		assertThat(vista.estados()).containsExactly(new PendientesFamilia.EstadoDeportista(hijo,
				EstadoRequisito.OBSERVADO, EstadoApto.EN_REVISION, EstadoTramiteDeFamilia.SIN_INICIAR));
		assertThat(vista.deportistas()).singleElement().satisfies(d -> assertThat(d.tareas()).containsExactly(
				new PendientesFamilia.Tarea(PendientesFamilia.Tipo.DOCUMENTO_OBSERVADO, "DNI_DEPORTISTA_DORSO")));
	}

	@Test
	void anInactiveAthleteOwesNoDocumentsAndHasNoState() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia con baja", true);
		UUID baja = vinculado(familia, "Baja", "ACTIVO");
		inscribir(temporada, baja);
		jdbc.sql("UPDATE gestion_patin.deportista SET activo = false WHERE id = :d").param("d", baja).update();
		var usuario = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA);

		assertThat(pendientes.consultar(usuario).estados()).isEmpty();
		assertThat(pendientes.consultar(usuario).deportistas()).isEmpty();
		UUID activo = vinculado(familia, "Activa", "ACTIVO");
		assertThat(pendientes.consultar(usuario).estados()).extracting(PendientesFamilia.EstadoDeportista::deportistaId)
				.containsExactly(activo);
		assertThat(pendientes.consultar(usuario).deportistas()).extracting(PendientesFamilia.DeportistaPendiente::deportistaId)
				.containsExactly(activo);
	}

	private void documento(UUID deportista, String tipo, String estado, UUID temporada) {
		boolean apto = temporada != null;
		jdbc.sql("""
				INSERT INTO gestion_patin.documento(escuela_id, deportista_id, temporada_id, tipo, nombre_original, storage_key,
				  mime_type, tamanio_bytes, estado, vigente, cargado_por, motivo_observacion, fecha_emision, medico_nombre,
				  medico_matricula)
				VALUES (:e, :d, CAST(:t AS uuid), :tipo, 'x.pdf', :key, 'application/pdf', 100, :estado, true, :a,
				  CASE WHEN :estado = 'OBSERVADO' THEN 'MOTIVO_FICTICIO' END, CAST(:f AS date), :medico, :matricula)
				""").param("e", escuelaA).param("d", deportista).param("t", temporada).param("tipo", tipo)
				.param("key", UUID.randomUUID().toString()).param("estado", estado).param("a", adminId)
				.param("f", apto ? "2026-03-01" : null).param("medico", apto ? "Medico Sintetico" : null)
				.param("matricula", apto ? "MP 1" : null).update();
	}

	@Test
	void theAnswerIsAClosedContractWithoutPersonalData() {
		datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia privacidad", true);
		UUID hijo = vinculado(familia, "Ana", "ACTIVO");
		documento(hijo, "DNI_DEPORTISTA_FRENTE", "APROBADO", null);
		String numero = jdbc.sql("SELECT dni FROM gestion_patin.deportista WHERE id = :d").param("d", hijo).query(String.class)
				.single();

		var json = JsonMapper.builder().build();
		String cuerpo = json.writeValueAsString(
				pendientes.consultar(new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA)));
		JsonNode estado = json.readTree(cuerpo).get("estados").get(0);

		// Ids, two names already shown on screen and closed enums: no number, address or document data.
		assertThat(estado.propertyNames()).containsExactly("deportistaId", "estadoDni", "apto", "empadronamiento");
		assertThat(json.readTree(cuerpo).get("deportistas").get(0).propertyNames()).containsExactly("deportistaId", "nombre",
				"apellido", "tareas");
		assertThat(estado.get("estadoDni").asText()).isEqualTo("FALTA"); // one side approved, the other missing
		assertThat(EstadoRequisito.values()).extracting(Enum::name).containsExactly("CUMPLIDO", "EN_REVISION", "OBSERVADO",
				"FALTA");
		assertThat(cuerpo).doesNotContain(numero).doesNotContain("x.pdf");
	}

	@Test
	void modulesThatAreOffReportNothingInsteadOfZero() {
		datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia banderas", true);
		UUID hijo = vinculado(familia, "Ana", "ACTIVO");
		var usuario = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA);

		var apagado = servicio(false).consultar(usuario);
		assertThat(apagado.habilitado()).isFalse();
		assertThat(apagado.estados()).isEmpty();

		// Documents can be read but not uploaded: states, and no task the family could not carry out.
		var soloLectura = servicio(true).consultar(usuario);
		assertThat(soloLectura.habilitado()).isFalse();
		assertThat(soloLectura.deportistas()).isEmpty();
		assertThat(soloLectura.estados())
				.containsExactly(new PendientesFamilia.EstadoDeportista(hijo, EstadoRequisito.FALTA, null, null));
	}

	private PendientesFamiliaService servicio(boolean almacenamiento) {
		return new PendientesFamiliaService(consultas, new CompetenciasPropiedades(false, Duration.ofSeconds(3)),
				new EmpadronamientoPropiedades(false, Duration.ofSeconds(3)), false, almacenamiento, Clock.systemUTC());
	}

	@Test
	void theNumberOfQueriesDoesNotGrowWithTheAthletes() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID familia = datos.familia(escuelaA, "Familia numerosa", true);
		inscribir(temporada, vinculado(familia, "Uno", "ACTIVO"));
		var usuario = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, familia, Rol.FAMILIA);

		long conUno = sentenciasSql(usuario);
		for (int i = 0; i < 9; i++) {
			inscribir(temporada, vinculado(familia, "Hijo" + i, "ACTIVO"));
		}

		assertThat(sentenciasSql(usuario)).isEqualTo(conUno);
		assertThat(pendientes.consultar(usuario).estados()).hasSize(10);
	}

	private UUID vinculado(UUID familia, String nombre, String estado) {
		UUID id = deportista(nombre);
		datos.vinculo(escuelaA, familia, id, estado, false, adminId);
		return id;
	}

	private void inscribir(UUID temporada, UUID deportista) {
		jdbc.sql("INSERT INTO gestion_patin.deportista_temporada(escuela_id, deportista_id, temporada_id) VALUES (:e, :d, :t)")
				.param("e", escuelaA).param("d", deportista).param("t", temporada).update();
	}

	private long sentenciasSql(UsuarioAutenticado usuario) {
		clearInvocations(consultas);
		pendientes.consultar(usuario);
		return mockingDetails(consultas).getInvocations().stream().filter(i -> i.getMethod().getName().equals("sql")).count();
	}

	@Test
	void adminsAreRejected() {
		assertThatThrownBy(() -> pendientes.consultar(admin)).isInstanceOf(ExcepcionNegocio.class);
	}
}
