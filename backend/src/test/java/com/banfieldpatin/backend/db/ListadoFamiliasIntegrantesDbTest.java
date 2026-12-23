package com.banfieldpatin.backend.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import com.banfieldpatin.backend.compartido.web.Busqueda;
import com.banfieldpatin.backend.compartido.web.FiltroEstado;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.familias.dto.FamiliaAdminResumen;
import com.banfieldpatin.backend.familias.dto.IntegranteFamilia;

/** El listado de familias con integrantes (9-BIS U8) contra PostgreSQL real: búsqueda, página, aislamiento y sentencias. */
@PruebaDb
@Import(ConfigFamiliasAdminDb.class)
@TestPropertySource(properties = { "spring.datasource.hikari.maximum-pool-size=3",
		"spring.datasource.hikari.minimum-idle=1", "spring.jpa.properties.hibernate.generate_statistics=true" })
class ListadoFamiliasIntegrantesDbTest extends BaseVinculosDb {

	@Autowired
	FamiliaAdminService listado;

	private int dni = 50000000;

	private Pagina<FamiliaAdminResumen> pagina(FiltroEstado estado, String busqueda, int numero, int tamanio) {
		return listado.listarConIntegrantes(admin, estado, Busqueda.patronLikeSinAcentos(busqueda),
				Pagina.pedir(numero, tamanio));
	}

	private List<String> buscar(String busqueda) {
		return pagina(FiltroEstado.TODOS, busqueda, 0, 50).contenido().stream().map(FamiliaAdminResumen::nombreReferencia)
				.toList();
	}

	private UUID vinculado(UUID familia, String nombre, String apellido) {
		UUID id = datos.deportista(escuelaA, String.valueOf(dni++), nombre, apellido, true);
		datos.vinculo(escuelaA, familia, id, "ACTIVO", false, adminId);
		return id;
	}

	private static List<String> nombres(List<IntegranteFamilia> integrantes) {
		return integrantes.stream().map(i -> i.nombre() + " " + i.apellido()).toList();
	}

	@Test
	void cadaFilaTraeSusTutoresActivosYSusDeportistasActivosVinculados() {
		UUID completa = datos.familia(escuelaA, "Completa", true);
		datos.tutor(escuelaA, completa, "Zoe", "Gómez");
		datos.tutor(escuelaA, completa, "Beto", "Álvarez");
		datos.desactivarTutor(datos.tutor(escuelaA, completa, "Baja", "Tutor"));
		vinculado(completa, "Lola", "Gómez");
		datos.desactivarDeportista(vinculado(completa, "Inactiva", "Gómez"));
		datos.vinculo(escuelaA, completa, deportista("Revocada"), "REVOCADO", false, adminId);
		datos.vinculo(escuelaA, completa, deportista("Pendiente"), "PENDIENTE", false, null);
		datos.familia(escuelaA, "Vacía", true);

		var filas = pagina(FiltroEstado.TODOS, "", 0, 20).contenido();

		assertThat(filas.get(0)).satisfies(f -> {
			assertThat(nombres(f.tutores())).containsExactlyInAnyOrder("Beto Álvarez", "Zoe Gómez");
			assertThat(nombres(f.deportistas())).containsExactly("Lola Gómez");
			// Las cantidades valen lo mismo que sin pedir integrantes: la de tutores cuenta también a los inactivos.
			assertThat(f.cantidadTutores()).isEqualTo(3);
			assertThat(f.cantidadDeportistasActivos()).isEqualTo(1);
		});
		assertThat(filas.get(1)).satisfies(f -> {
			assertThat(f.tutores()).isEmpty();
			assertThat(f.deportistas()).isEmpty();
		});
	}

	@Test
	void buscaPorFamiliaTutorODeportistaEnParteSinMayusculasNiAcentos() {
		UUID nunez = datos.familia(escuelaA, "Los Núñez", true);
		UUID sur = datos.familia(escuelaA, "Casa del Sur", true);
		datos.tutor(escuelaA, nunez, "José", "Güiraldes");
		vinculado(sur, "Martín", "Peña");

		assertThat(buscar("nunez")).containsExactly("Los Núñez");
		assertThat(buscar("NÚÑ")).containsExactly("Los Núñez");
		assertThat(buscar("guiral")).containsExactly("Los Núñez");
		assertThat(buscar("jose guiraldes")).containsExactly("Los Núñez");
		assertThat(buscar("Güiraldes  José")).containsExactly("Los Núñez");
		assertThat(buscar("martin")).containsExactly("Casa del Sur");
		assertThat(buscar("pena mar")).containsExactly("Casa del Sur");
		assertThat(buscar("zzz")).isEmpty();
		assertThat(buscar("%")).isEmpty();
		assertThat(buscar("_")).isEmpty();
	}

	@Test
	void unTextoGuardadoConElAcentoSeparadoTambienCoincide() {
		datos.tutor(escuelaA, datos.familia(escuelaA, "Descompuesta", true), "Jose\u0301", "Uno");

		assertThat(buscar("josé")).containsExactly("Descompuesta");
	}

	@Test
	void losEspaciosDeMasGuardadosNoEscondenANadie() {
		datos.tutor(escuelaA, datos.familia(escuelaA, "Doble  Espacio", true), "Ana  María", "De la  Cruz");

		assertThat(buscar("Doble  Espacio")).containsExactly("Doble  Espacio");
		assertThat(buscar("doble espacio")).containsExactly("Doble  Espacio");
		assertThat(buscar("ana maria de la cruz")).containsExactly("Doble  Espacio");
	}

	@Test
	void variasCoincidenciasNoRepitenLaFamiliaNiInflanElTotal() {
		UUID perez = datos.familia(escuelaA, "Pérez", true);
		datos.tutor(escuelaA, perez, "Ana", "Pérez");
		datos.tutor(escuelaA, perez, "Luis", "Perez");
		vinculado(perez, "Mora", "Pérez");
		vinculado(perez, "Tomás", "Pérez");

		var pagina = pagina(FiltroEstado.TODOS, "perez", 0, 20);

		assertThat(pagina.contenido()).hasSize(1);
		assertThat(pagina.totalElementos()).isEqualTo(1);
		// La fila muestra a todos sus integrantes, no solo a los que coincidieron.
		assertThat(pagina(FiltroEstado.TODOS, "mora", 0, 20).contenido().getFirst().tutores()).hasSize(2);
	}

	@Test
	void laBusquedaSeAplicaAntesDePaginarYConviveConElEstado() {
		for (int i = 0; i < 12; i++) {
			UUID f = datos.familia(escuelaA, String.format("Familia %02d", i), i % 2 == 0);
			datos.tutor(escuelaA, f, "Tutor", i < 7 ? "Buscado" : "Otro");
		}

		var primera = pagina(FiltroEstado.TODOS, "buscado", 0, 3);
		var ultima = pagina(FiltroEstado.TODOS, "buscado", 2, 3);

		assertThat(primera.totalElementos()).isEqualTo(7);
		assertThat(primera.contenido()).extracting(FamiliaAdminResumen::nombreReferencia)
				.containsExactly("Familia 00", "Familia 01", "Familia 02");
		assertThat(ultima.contenido()).extracting(FamiliaAdminResumen::nombreReferencia).containsExactly("Familia 06");
		assertThat(pagina(FiltroEstado.ACTIVOS, "buscado", 0, 20).totalElementos()).isEqualTo(4);
		assertThat(pagina(FiltroEstado.INACTIVOS, "buscado", 0, 20).totalElementos()).isEqualTo(3);
	}

	@Test
	void noSeEncuentraUnaFamiliaPorQuienElListadoNoMuestra() {
		UUID f = datos.familia(escuelaA, "Discreta", true);
		datos.desactivarTutor(datos.tutor(escuelaA, f, "Tutorbaja", "Uno"));
		datos.desactivarDeportista(vinculado(f, "Atletabaja", "Uno"));
		datos.vinculo(escuelaA, f, deportista("Revocada"), "REVOCADO", false, adminId);

		assertThat(buscar("tutorbaja")).isEmpty();
		assertThat(buscar("atletabaja")).isEmpty();
		assertThat(buscar("revocada")).isEmpty();
		assertThat(buscar("discreta")).containsExactly("Discreta");
	}

	@Test
	void nadieDeOtraEscuelaApareceNiCoincide() {
		datos.tutor(escuelaA, datos.familia(escuelaA, "Propia", true), "Ana", "Compartido");
		UUID ajena = datos.familia(escuelaB, "Ajena", true);
		datos.tutor(escuelaB, ajena, "Beto", "Compartido");
		UUID atletaAjena = datos.deportista(escuelaB, "49999999", "Lola", "Compartido", true);
		datos.vinculo(escuelaB, ajena, atletaAjena, "ACTIVO", false, adminDeB.id());

		assertThat(buscar("compartido")).containsExactly("Propia");
		assertThat(buscar("beto")).isEmpty();
		assertThat(buscar("")).containsExactly("Propia");
		assertThat(listado.listarConIntegrantes(adminDeB, FiltroEstado.TODOS, "compartido", Pagina.pedir(0, 20)).contenido())
				.singleElement().satisfies(fila -> {
					assertThat(nombres(fila.tutores())).containsExactly("Beto Compartido");
					assertThat(nombres(fila.deportistas())).containsExactly("Lola Compartido");
				});
	}

	@Test
	void sonCuatroSentenciasSinImportarCuantasFamiliasOIntegrantesHay() {
		for (int i = 0; i < 6; i++) {
			UUID f = datos.familia(escuelaA, "Familia " + i, true);
			datos.tutor(escuelaA, f, "Tutor", "Uno");
			vinculado(f, "Atleta", "Uno");
		}
		long conSeis = sentencias(() -> pagina(FiltroEstado.TODOS, "uno", 0, 5));
		for (int i = 6; i < 25; i++) {
			UUID f = datos.familia(escuelaA, "Familia " + i, true);
			for (int t = 0; t < 4; t++) {
				datos.tutor(escuelaA, f, "Tutor" + t, "Uno");
				vinculado(f, "Atleta" + t, "Uno");
			}
		}

		assertThat(conSeis).isEqualTo(4);
		assertThat(sentencias(() -> pagina(FiltroEstado.TODOS, "uno", 0, 20))).isEqualTo(4);
	}

	@Test
	void sinPedirIntegrantesElListadoNiLosTraeNiBuscaPorEllos() {
		datos.tutor(escuelaA, datos.familia(escuelaA, "Núñez", true), "Ana", "Oculta");

		var sin = listado.listar(admin, FiltroEstado.TODOS, "", Pagina.pedir(0, 20)).contenido();

		assertThat(sin).singleElement().satisfies(f -> {
			assertThat(f.tutores()).isNull();
			assertThat(f.deportistas()).isNull();
			assertThat(f.cantidadTutores()).isEqualTo(1);
		});
		assertThat(listado.listar(admin, FiltroEstado.TODOS, "oculta", Pagina.pedir(0, 20)).contenido()).isEmpty();
		assertThat(listado.listar(admin, FiltroEstado.TODOS, "nunez", Pagina.pedir(0, 20)).contenido()).isEmpty();
	}
}
