package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.FiltroEstado;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.deportistas.dto.DeportistaResumen;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.ficha.FiltroDeportivo;
import com.banfieldpatin.backend.ficha.ListadoDeportistas;
import com.banfieldpatin.backend.ficha.ListadoDeportistasService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

@PruebaDb
@TestPropertySource(properties = { "banfield.documentos.storage.habilitado=true", "banfield.empadronamiento.habilitado=true" })
@EnableConfigurationProperties(EmpadronamientoPropiedades.class)
@Import({ ConfigFamiliasAdminDb.class, ListadoDeportistasService.class })
class ListadoDeportistasDbTest extends BaseVinculosDb {
	@Autowired
	ListadoDeportistasService listado;
	@Autowired
	DeportistaAdminService deportistas;
	@MockitoSpyBean
	JdbcClient consultas;

	@AfterEach
	void limpiar() {
		for (UUID escuela : List.of(escuelaA, escuelaB)) {
			for (String tabla : List.of("documento", "empadronamiento", "deportista_temporada")) {
				jdbc.sql("DELETE FROM gestion_patin." + tabla + " WHERE escuela_id = :e").param("e", escuela).update();
			}
		}
	}

	/** El numero de corredor es unico por temporada. */
	private int numero = 6;

	private ListadoDeportistas listar(FiltroDeportivo filtro) {
		return listado.listar(admin, FiltroEstado.ACTIVOS, "", filtro, true, Pagina.pedir(0, 20));
	}

	private static FiltroDeportivo sinFiltro() {
		return new FiltroDeportivo(null, "", "");
	}

	private DeportistaResumen fila(ListadoDeportistas pagina, UUID id) {
		return pagina.contenido().stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
	}

	private void deporte(UUID temporada, UUID deportista, String categoria, String divisional) {
		jdbc.sql("""
				INSERT INTO gestion_patin.deportista_temporada(escuela_id, deportista_id, temporada_id, categoria, rama,
				  divisional, numero_corredor)
				VALUES (:e, :d, :t, :c, 'Femenina', :v, :n)
				""").param("e", escuelaA).param("d", deportista).param("t", temporada).param("c", categoria)
				.param("v", divisional).param("n", String.valueOf(++numero)).update();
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
	void eachRowCarriesTheDataOfTheAppliedSeasonOnlyAndNobodyIsHiddenForHavingNone() {
		UUID actual = datos.temporada(escuelaA, 2026, true);
		UUID anterior = datos.temporada(escuelaA, 2025, false);
		UUID conDatos = deportista("Ana");
		UUID sinDatos = deportista("Bea");
		deporte(actual, conDatos, "Infantil", "A");
		deporte(anterior, conDatos, "Mini", "B");
		documento(conDatos, "DNI_DEPORTISTA_FRENTE", "APROBADO", null);
		documento(conDatos, "DNI_DEPORTISTA_DORSO", "CARGADO", null);
		documento(conDatos, "APTO_FISICO", "CARGADO", anterior);

		var activa = listar(sinFiltro());
		assertThat(activa.temporadaId()).isEqualTo(actual);
		assertThat(activa.categorias()).containsExactly("Infantil");
		assertThat(activa.divisionales()).containsExactly("A");
		assertThat(activa.modulos()).isEqualTo(new ListadoDeportistas.Modulos(true, true));
		assertThat(fila(activa, conDatos).deportivo())
				.isEqualTo(new DeportistaResumen.DeporteDeTemporada("Infantil", "Femenina", "A", "7"));
		assertThat(fila(activa, conDatos).estadoDni()).isEqualTo("EN_REVISION");
		// The apto under review belongs to 2025: it must not show in 2026.
		assertThat(fila(activa, conDatos).apto()).isEqualTo("FALTA");
		assertThat(fila(activa, conDatos).empadronamiento()).isEqualTo("SIN_TRAMITE");
		assertThat(fila(activa, sinDatos).deportivo()).isNull();
		assertThat(fila(activa, sinDatos).estadoDni()).isEqualTo("FALTA");

		var pasada = listar(new FiltroDeportivo(anterior, "", ""));
		assertThat(fila(pasada, conDatos).deportivo().categoria()).isEqualTo("Mini");
		assertThat(fila(pasada, conDatos).apto()).isEqualTo("EN_REVISION");
		assertThat(pasada.totalElementos()).isEqualTo(activa.totalElementos());
	}

	@Test
	void categoryAndDivisionFilterTogetherBeforePaginating() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID una = deportista("Ana");
		UUID dos = deportista("Bea");
		UUID otraDivisional = deportista("Cora");
		deportista("Dana"); // no sports data: excluded only when a sports filter asks for something
		deporte(temporada, una, "Infantil", "A");
		deporte(temporada, dos, "Infantil", "A");
		deporte(temporada, otraDivisional, "Infantil", "B");

		var filtro = new FiltroDeportivo(null, " infantil ", "a");
		var primera = listado.listar(admin, FiltroEstado.ACTIVOS, "", filtro, true, Pagina.pedir(0, 1));
		var segunda = listado.listar(admin, FiltroEstado.ACTIVOS, "", filtro, true, Pagina.pedir(1, 1));

		assertThat(primera.totalElementos()).isEqualTo(2);
		assertThat(List.of(primera.contenido().get(0).id(), segunda.contenido().get(0).id())).containsExactlyInAnyOrder(una,
				dos);
		assertThat(listar(sinFiltro()).totalElementos()).isEqualTo(4);
		assertThat(listado.listar(admin, FiltroEstado.ACTIVOS, "bea", filtro, true, Pagina.pedir(0, 20)).contenido())
				.extracting(DeportistaResumen::id).containsExactly(dos);
		assertThat(listado.listar(admin, FiltroEstado.INACTIVOS, "", filtro, true, Pagina.pedir(0, 20)).contenido()).isEmpty();
	}

	@Test
	void theOptionsAreThoseOfTheChosenStateAndSeason() {
		UUID actual = datos.temporada(escuelaA, 2026, true);
		UUID anterior = datos.temporada(escuelaA, 2025, false);
		UUID activa = deportista("Ana");
		UUID inactiva = deportista("Bea");
		deporte(actual, activa, "Infantil", "A");
		deporte(actual, inactiva, "Mayores", "C");
		deporte(anterior, activa, "Mini", "B");
		datos.desactivarDeportista(inactiva);

		assertThat(opciones(FiltroEstado.ACTIVOS, null)).containsExactly(List.of("Infantil"), List.of("A"));
		assertThat(opciones(FiltroEstado.INACTIVOS, null)).containsExactly(List.of("Mayores"), List.of("C"));
		assertThat(opciones(FiltroEstado.TODOS, null)).containsExactly(List.of("Infantil", "Mayores"), List.of("A", "C"));
		assertThat(opciones(FiltroEstado.ACTIVOS, anterior)).containsExactly(List.of("Mini"), List.of("B"));
		assertThat(opciones(FiltroEstado.INACTIVOS, anterior)).containsExactly(List.of(), List.of());

		// Every option offered finds somebody, and the total agrees with the page.
		for (FiltroEstado estado : FiltroEstado.values()) {
			for (String categoria : opciones(estado, null).get(0)) {
				var pagina = listado.listar(admin, estado, "", new FiltroDeportivo(null, categoria, ""), true,
						Pagina.pedir(0, 20));
				assertThat(pagina.contenido()).isNotEmpty().hasSize((int) pagina.totalElementos());
			}
		}
	}

	private List<List<String>> opciones(FiltroEstado estado, UUID temporada) {
		var pagina = listado.listar(admin, estado, "", new FiltroDeportivo(temporada, "", ""), true, Pagina.pedir(0, 20));
		return List.of(pagina.categorias(), pagina.divisionales());
	}

	@Test
	void withoutAskingForTheStatesOnlyThePageIsReadAndTheFiltersStillApply() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		UUID ana = deportista("Ana");
		deporte(temporada, ana, "Infantil", "A");
		deportista("Bea");

		clearInvocations(consultas);
		var simple = listado.listar(admin, FiltroEstado.ACTIVOS, "", sinFiltro(), false, Pagina.pedir(0, 20));
		assertThat(consultasSql()).as("ninguna consulta ademas de la pagina").isZero();
		assertThat(simple.totalElementos()).isEqualTo(2);
		assertThat(simple.modulos()).isNull();
		assertThat(simple.categorias()).isNull();
		assertThat(fila(simple, ana)).isEqualTo(new DeportistaResumen(ana, fila(simple, ana).nombre(),
				fila(simple, ana).apellido(), fila(simple, ana).dniEnmascarado(), true, null, null, null, null));

		assertThat(listado.listar(admin, FiltroEstado.ACTIVOS, "", new FiltroDeportivo(null, "Infantil", ""), false,
				Pagina.pedir(0, 20)).contenido()).extracting(DeportistaResumen::id).containsExactly(ana);
		assertThatThrownBy(() -> listado.listar(admin, FiltroEstado.ACTIVOS, "",
				new FiltroDeportivo(UUID.randomUUID(), "", ""), false, Pagina.pedir(0, 20)))
				.isInstanceOf(ExcepcionNegocio.class);
	}

	@Test
	void anotherSchoolNeitherSeesTheAthletesNorCanBeAskedForItsSeason() {
		UUID propia = datos.temporada(escuelaA, 2026, true);
		UUID ajena = datos.temporada(escuelaB, 2026, true);
		deporte(propia, deportista("Ana"), "Infantil", "A");
		var otra = new UsuarioAutenticado(UUID.randomUUID(), escuelaB, null, Rol.ADMIN);

		var vista = listado.listar(otra, FiltroEstado.TODOS, "", sinFiltro(), true, Pagina.pedir(0, 20));
		assertThat(vista.contenido()).isEmpty();
		assertThat(vista.categorias()).isEmpty();
		assertThatThrownBy(() -> listar(new FiltroDeportivo(ajena, "", ""))).isInstanceOf(ExcepcionNegocio.class);
		var familia = new UsuarioAutenticado(UUID.randomUUID(), escuelaA, UUID.randomUUID(), Rol.FAMILIA);
		assertThatThrownBy(
				() -> listado.listar(familia, FiltroEstado.TODOS, "", sinFiltro(), true, Pagina.pedir(0, 20)))
				.isInstanceOf(ExcepcionNegocio.class);
	}

	@Test
	void modulesThatAreOffAndAMissingSeasonAreNotPendingRequirements() {
		UUID ana = deportista("Ana");

		var sinTemporada = listar(sinFiltro());
		assertThat(sinTemporada.temporadaId()).isNull();
		assertThat(fila(sinTemporada, ana).apto()).isNull();
		assertThat(fila(sinTemporada, ana).empadronamiento()).isNull();
		assertThat(fila(sinTemporada, ana).estadoDni()).isEqualTo("FALTA");
		assertThat(listar(new FiltroDeportivo(null, "Infantil", "")).contenido()).isEmpty();

		datos.temporada(escuelaA, 2026, true);
		var apagado = new ListadoDeportistasService(consultas, deportistas,
				new EmpadronamientoPropiedades(false, Duration.ofSeconds(3)), false, Clock.systemUTC())
				.listar(admin, FiltroEstado.ACTIVOS, "", sinFiltro(), true, Pagina.pedir(0, 20));
		assertThat(apagado.modulos()).isEqualTo(new ListadoDeportistas.Modulos(false, false));
		assertThat(fila(apagado, ana).estadoDni()).isNull();
		assertThat(fila(apagado, ana).apto()).isNull();
		assertThat(fila(apagado, ana).empadronamiento()).isNull();
	}

	@Test
	void theNumberOfQueriesDoesNotGrowWithTheAthletes() {
		UUID temporada = datos.temporada(escuelaA, 2026, true);
		deporte(temporada, deportista("Uno"), "Infantil", "A");
		long conUno = sentenciasSql();
		for (int i = 0; i < 9; i++) {
			deporte(temporada, deportista("Otra" + i), "Infantil", "A");
		}

		assertThat(sentenciasSql()).isEqualTo(conUno);
		assertThat(listar(sinFiltro()).contenido()).hasSize(10);
	}

	private long sentenciasSql() {
		clearInvocations(consultas);
		listar(sinFiltro());
		return consultasSql();
	}

	private long consultasSql() {
		return mockingDetails(consultas).getInvocations().stream().filter(i -> i.getMethod().getName().equals("sql")).count();
	}

	@Test
	void theRowNeverCarriesTheFullDocumentNumber() {
		datos.temporada(escuelaA, 2026, true);
		UUID ana = deportista("Ana");
		documento(ana, "DNI_DEPORTISTA_FRENTE", "OBSERVADO", null);
		String numero = jdbc.sql("SELECT dni FROM gestion_patin.deportista WHERE id = :d").param("d", ana).query(String.class)
				.single();

		String cuerpo = JsonMapper.builder().build().writeValueAsString(listar(sinFiltro()));

		assertThat(cuerpo).doesNotContain(numero).doesNotContain("fechaNacimiento").doesNotContain("x.pdf").doesNotContain("MOTIVO_FICTICIO");
	}
}
