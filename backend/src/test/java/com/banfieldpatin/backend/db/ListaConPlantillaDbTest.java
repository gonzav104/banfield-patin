package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.ContenidoLeido;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.documentos.almacen.FalloAlmacenDocumentos;
import com.banfieldpatin.backend.documentos.carga.CargaDocumentalService;
import com.banfieldpatin.backend.lbf.DatosListaAdminService;
import com.banfieldpatin.backend.lbf.ListaBuenaFeService;
import com.banfieldpatin.backend.lbf.ListaVersionService;
import com.banfieldpatin.backend.lbf.PlantillaListaService;
import com.banfieldpatin.backend.lbf.PlantillasDePrueba;
import com.banfieldpatin.backend.lbf.PlantillasPropiedades;
import com.banfieldpatin.backend.lbf.SelectorPlantilla;
import com.banfieldpatin.backend.lbf.dto.Faltante;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** U10-BIS B3 como runtime restringido: qué plantilla usa cada lista, qué pasa si no se puede usar y el historial intacto. */
@Tag("db")
class ListaConPlantillaDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;
	private static final TipoCompetencia NACIONAL = TipoCompetencia.NACIONAL;
	private static final TipoCompetencia APM = TipoCompetencia.APM;

	/** Los servicios con un almacenamiento en memoria. {@code alLeer} y {@code alGuardar} permiten intercalar otra operación. */
	private static final class Entorno {

		final DataSource origen;
		final JdbcClient owner;
		final Map<UUID, byte[]> objetos = new ConcurrentHashMap<>();
		final PlantillaListaService plantillas;
		private final AlmacenDocumentos almacen = mock(AlmacenDocumentos.class);
		private final JsonMapper json = JsonMapper.builder().build();
		Runnable alLeer = () -> { };
		Runnable alGuardar = () -> { };
		boolean caido;

		Entorno(String url, JdbcClient owner) {
			this.owner = owner;
			origen = fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE);
			when(almacen.prepararDestino()).thenAnswer(i -> DestinoPreparado.desdeRegistro("privado", UUID.randomUUID()));
			doAnswer(i -> {
				objetos.put(i.<DestinoPreparado>getArgument(0).objetoIdInterno(), ((InputStream) i.getArgument(1)).readAllBytes());
				una(alGuardar, () -> alGuardar = () -> { });
				return null;
			}).when(almacen).crear(any(DestinoPreparado.class), any(), anyLong(), anyString());
			when(almacen.leer(any(), anyLong())).thenAnswer(i -> {
				byte[] bytes = objetos.get(i.<DestinoPreparado>getArgument(0).objetoIdInterno());
				// Como el almacenamiento real: no lee más de lo que se le pide.
				if (caido || bytes == null || bytes.length > i.<Long>getArgument(1)) {
					throw mock(FalloAlmacenDocumentos.class);
				}
				una(alLeer, () -> alLeer = () -> { });
				return new ContenidoLeido(bytes, ListaVersionService.TIPO_XLSX);
			});
			CargaDocumentalService carga = mock(CargaDocumentalService.class);
			when(carga.trasEscanear(any(), any())).thenAnswer(i -> i.<Supplier<?>>getArgument(1).get());
			when(carga.conCupo(any())).thenAnswer(i -> i.<Supplier<?>>getArgument(0).get());
			var jdbc = JdbcClient.create(origen);
			plantillas = new PlantillaListaService(jdbc, new AuditoriaService(jdbc, json), new PlantillasPropiedades(true),
					new CompetenciasPropiedades(true, Duration.ofSeconds(3)), proveedor(carga), proveedor(almacen), json,
					new DataSourceTransactionManager(origen));
		}

		/** Primero se desarma: lo intercalado también usa el almacenamiento. */
		private static void una(Runnable accion, Runnable desarmar) {
			desarmar.run();
			accion.run();
		}

		ListaBuenaFeService lista(boolean conPlantillas) {
			var jdbc = JdbcClient.create(origen);
			var auditoria = new AuditoriaService(jdbc, json);
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(3));
			return new ListaBuenaFeService(jdbc, auditoria, propiedades, new DatosListaAdminService(jdbc, auditoria, propiedades),
					new SelectorPlantilla(jdbc, new PlantillasPropiedades(conPlantillas), json));
		}

		ListaVersionService versiones(boolean conPlantillas) {
			var jdbc = JdbcClient.create(origen);
			return new ListaVersionService(jdbc, lista(conPlantillas), new AuditoriaService(jdbc, json),
					new CompetenciasPropiedades(true, Duration.ofSeconds(3)), proveedor(almacen), Clock.systemUTC(), new DataSourceTransactionManager(origen));
		}

		String revision(UsuarioAutenticado admin, UUID competencia) {
			return lista(true).vistaPrevia(admin, competencia).revision();
		}

		UUID activar(UsuarioAutenticado admin, UUID temporada, byte[] plantilla) {
			return activar(admin, temporada, NACIONAL, plantilla);
		}

		/** Carga, prueba y activa. */
		UUID activar(UsuarioAutenticado admin, UUID temporada, TipoCompetencia tipo, byte[] plantilla) {
			UUID id = plantillas.cargar(admin, temporada, tipo, plantilla, SIN_DATOS).plantilla().id();
			plantillas.probar(admin, id, SIN_DATOS);
			plantillas.activar(admin, id, vigencia(admin, temporada, tipo), SIN_DATOS);
			return id;
		}

		long vigencia(UsuarioAutenticado admin, UUID temporada) {
			return vigencia(admin, temporada, NACIONAL);
		}

		long vigencia(UsuarioAutenticado admin, UUID temporada, TipoCompetencia tipo) {
			return Long.parseLong(plantillas.listar(admin, temporada).stream().filter(p -> p.tipo() == tipo).findFirst().orElseThrow().version());
		}

		/** Todo lo que el historial guarda de cada versión. */
		List<String> historial(UUID competencia) {
			return owner.sql("SELECT v::text FROM gestion_patin.lista_version v WHERE competencia_id = :c ORDER BY numero").param("c", competencia)
					.query(String.class).list();
		}

		List<String> huellas(UUID competencia) {
			return owner.sql("SELECT plantilla_sha256 FROM gestion_patin.lista_version WHERE competencia_id = :c ORDER BY numero").param("c", competencia)
					.query(String.class).list();
		}

		int auditados() {
			return owner.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE accion LIKE 'LISTA%'").query(Integer.class).single();
		}

		@SuppressWarnings("unchecked")
		private static <T> ObjectProvider<T> proveedor(T bean) {
			ObjectProvider<T> proveedor = mock(ObjectProvider.class);
			when(proveedor.getIfAvailable()).thenReturn(bean);
			return proveedor;
		}
	}

	@Test
	void conLaBanderaApagadaNadaCambia() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			// Sin permisos sobre las tablas de plantillas: consultarlas sería un error.
			conceder(url, "f7");
			var entorno = new Entorno(url, owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada = new DatosDb(owner).temporada(e.escuela(), 2026, false);
			UUID competencia = ListaExportable.crear(entorno.origen, owner, admin, temporada, NACIONAL, 3);
			UUID futura = ListaExportable.crear(entorno.origen, owner, admin, e.temporada(), NACIONAL, 1);
			var servicio = entorno.versiones(false);
			var previa = entorno.lista(false).vistaPrevia(admin, competencia);
			byte[] borrador = servicio.borrador(admin, competencia, SIN_DATOS).bytes();
			assertThat(celda(borrador, "E7")).isEqualTo("Club de Prueba");
			assertThat(entorno.lista(false).vistaPrevia(admin, futura).faltantes()).extracting(Faltante::campo).containsExactly("temporada");

			conceder(url, "u10bis");
			entorno.activar(admin, temporada, PlantillasDePrueba.sintetica(5));
			entorno.activar(admin, e.temporada(), PlantillasDePrueba.sintetica(5));
			assertThat(entorno.lista(false).vistaPrevia(admin, competencia)).isEqualTo(previa);
			assertThat(servicio.borrador(admin, competencia, SIN_DATOS).bytes()).isEqualTo(borrador);
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(admin, futura, SIN_DATOS));
			servicio.confirmar(admin, competencia, previa.revision(), SIN_DATOS);
			assertThat(entorno.huellas(competencia)).containsExactly(sha(PlantillasDePrueba.oficial()));
			assertThat(owner.sql("SELECT detalle::text FROM gestion_patin.auditoria WHERE accion IN ('LISTA_GENERADA', 'LISTA_VERSION_CONFIRMADA')")
					.query(String.class).list()).hasSize(3).noneMatch(d -> d.contains("plantilla"));
		});
	}

	@Test
	void usaLaVigenteYConservaCadaVersionConfirmada() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = new Entorno(url, owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada = new DatosDb(owner).temporada(e.escuela(), 2026, false);
			UUID competencia = ListaExportable.crear(entorno.origen, owner, admin, temporada, NACIONAL, 7);
			var servicio = entorno.versiones(true);
			byte[] oficial = PlantillasDePrueba.oficial();
			byte[] sintetica = PlantillasDePrueba.sintetica(5);

			// 2026 sigue con la copia del sistema hasta la primera activación.
			String conLaCopia = entorno.revision(admin, competencia);
			assertThat(conLaCopia).isEqualTo(entorno.lista(false).vistaPrevia(admin, competencia).revision());
			servicio.confirmar(admin, competencia, conLaCopia, SIN_DATOS);
			byte[] primera = servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes();

			// Cargar y probar no cambia nada; activar, sí: lo que ADMIN había revisado ya no se puede confirmar.
			UUID id = entorno.plantillas.cargar(admin, temporada, NACIONAL, sintetica, SIN_DATOS).plantilla().id();
			entorno.plantillas.probar(admin, id, SIN_DATOS);
			assertThat(entorno.revision(admin, competencia)).isEqualTo(conLaCopia);
			entorno.plantillas.activar(admin, id, 0, SIN_DATOS);
			String conLaNueva = entorno.revision(admin, competencia);
			assertThat(conLaNueva).isNotEqualTo(conLaCopia);
			falla("EDICION_DESACTUALIZADA", () -> servicio.confirmar(admin, competencia, conLaCopia, SIN_DATOS));
			byte[] borrador = servicio.borrador(admin, competencia, SIN_DATOS).bytes();
			assertThat(celda(borrador, "F9")).isEqualTo("Club de Prueba");
			assertThat(celda(borrador, "F20")).isEqualTo("Apellido6 Nombre");
			servicio.confirmar(admin, competencia, conLaNueva, SIN_DATOS);
			byte[] segunda = servicio.descargar(admin, competencia, 2, SIN_DATOS).bytes();
			assertThat(segunda).isEqualTo(borrador);
			assertThat(entorno.huellas(competencia)).containsExactly(sha(oficial), sha(sintetica));
			assertThat(owner.sql("""
					SELECT accion || ' ' || coalesce(detalle->>'plantillaId', '-') || ' ' || coalesce(detalle->>'plantillaRevision', '-')
					FROM gestion_patin.auditoria WHERE accion IN ('LISTA_GENERADA', 'LISTA_VERSION_CONFIRMADA') ORDER BY id
					""").query(String.class).list()).containsExactly("LISTA_VERSION_CONFIRMADA - -", "LISTA_GENERADA " + id + " 1",
							"LISTA_VERSION_CONFIRMADA " + id + " 1");
			var historial = entorno.historial(competencia);

			// Retirada sin reemplazo: no se vuelve a la copia en silencio.
			entorno.plantillas.retirar(admin, id, 1, SIN_DATOS);
			assertThat(entorno.lista(true).vistaPrevia(admin, competencia).faltantes()).extracting(Faltante::alcance, Faltante::campo)
					.containsExactly(org.assertj.core.groups.Tuple.tuple(Faltante.Alcance.PLANTILLA, "temporada"));
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(admin, competencia, SIN_DATOS));
			falla("LISTA_INCOMPLETA", () -> servicio.confirmar(admin, competencia, conLaNueva, SIN_DATOS));

			// La plantilla de 2026 cargada por ADMIN da la misma lista que la copia.
			entorno.activar(admin, temporada, oficial);
			assertThat(entorno.revision(admin, competencia)).isEqualTo(conLaCopia);
			assertThat(servicio.borrador(admin, competencia, SIN_DATOS).bytes()).isEqualTo(primera);

			// Pase lo que pase con las plantillas, también si se pierden, cada versión sigue siendo la que se confirmó.
			assertThat(entorno.historial(competencia)).isEqualTo(historial);
			entorno.objetos.values().removeIf(b -> List.of(sha(oficial), sha(sintetica)).contains(sha(b)));
			assertThat(servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes()).isEqualTo(primera);
			assertThat(servicio.descargar(admin, competencia, 2, SIN_DATOS).bytes()).isEqualTo(segunda);
		});
	}

	@Test
	void cadaEscuelaTemporadaYTipoUsaLaSuya() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = new Entorno(url, owner);
			var datos = new DatosDb(owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada2026 = datos.temporada(e.escuela(), 2026, false);
			UUID nacional2026 = ListaExportable.crear(entorno.origen, owner, admin, temporada2026, NACIONAL, 2);
			UUID apm2026 = ListaExportable.crear(entorno.origen, owner, admin, temporada2026, APM, 2);
			UUID nacionalSiguiente = ListaExportable.crear(entorno.origen, owner, admin, e.temporada(), NACIONAL, 2);
			UUID apmSiguiente = ListaExportable.crear(entorno.origen, owner, admin, e.temporada(), APM, 2);
			UUID otraEscuela = datos.escuela("lista-ajena");
			var ajeno = new UsuarioAutenticado(datos.admin(otraEscuela, "lista-ajena@admin.invalid", true), otraEscuela, null, Rol.ADMIN);
			UUID temporadaAjena = datos.temporada(otraEscuela, V41CompetenciaDbTest.ANIO, true);
			UUID ajena = ListaExportable.crear(entorno.origen, owner, ajeno, temporadaAjena, NACIONAL, 2);
			var servicio = entorno.versiones(true);
			byte[] conLaCopia = servicio.borrador(admin, nacional2026, SIN_DATOS).bytes();

			// La de otra escuela no alcanza a esta, aunque sea del mismo año y tipo.
			entorno.activar(ajeno, temporadaAjena, PlantillasDePrueba.sintetica(5));
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(admin, nacionalSiguiente, SIN_DATOS));
			assertThat(servicio.borrador(admin, nacional2026, SIN_DATOS).bytes()).isEqualTo(conLaCopia);
			falla("COMPETENCIA_NO_ENCONTRADA", () -> servicio.borrador(ajeno, nacional2026, SIN_DATOS));

			// La de la otra temporada no alcanza a 2026 ni a APM.
			entorno.activar(admin, e.temporada(), PlantillasDePrueba.sintetica(6));
			assertThat(celda(servicio.borrador(admin, nacionalSiguiente, SIN_DATOS).bytes(), "E21")).isEqualTo("TECNICO/A");
			assertThat(celda(servicio.borrador(ajeno, ajena, SIN_DATOS).bytes(), "E20")).isEqualTo("TECNICO/A");
			assertThat(servicio.borrador(admin, nacional2026, SIN_DATOS).bytes()).isEqualTo(conLaCopia);
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(admin, apmSiguiente, SIN_DATOS));

			// La Nacional de 2026 no alcanza a la APM de 2026, que sigue con la copia.
			entorno.activar(admin, temporada2026, PlantillasDePrueba.sintetica(7));
			assertThat(celda(servicio.borrador(admin, nacional2026, SIN_DATOS).bytes(), "E22")).isEqualTo("TECNICO/A");
			byte[] apmConLaCopia = servicio.borrador(admin, apm2026, SIN_DATOS).bytes();
			assertThat(celda(apmConLaCopia, "D8")).isEqualTo("Liga de Prueba");

			// Tampoco al revés: la APM de una escuela y una temporada no alcanza a otra escuela, a otra temporada ni a Nacional.
			byte[] nacionalAntes = servicio.borrador(admin, nacionalSiguiente, SIN_DATOS).bytes();
			UUID apmAjena = ListaExportable.crear(entorno.origen, owner, ajeno, temporadaAjena, APM, 2);
			entorno.activar(admin, e.temporada(), APM, PlantillasDePrueba.apm(6));
			assertThat(celda(servicio.borrador(admin, apmSiguiente, SIN_DATOS).bytes(), "F19")).isEqualTo("DELEG");
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(ajeno, apmAjena, SIN_DATOS));
			assertThat(servicio.borrador(admin, apm2026, SIN_DATOS).bytes()).isEqualTo(apmConLaCopia);
			assertThat(servicio.borrador(admin, nacionalSiguiente, SIN_DATOS).bytes()).isEqualTo(nacionalAntes);
			entorno.activar(ajeno, temporadaAjena, APM, PlantillasDePrueba.apm(5));
			assertThat(celda(servicio.borrador(ajeno, apmAjena, SIN_DATOS).bytes(), "F18")).isEqualTo("DELEG");
			assertThat(celda(servicio.borrador(admin, apmSiguiente, SIN_DATOS).bytes(), "F19")).isEqualTo("DELEG");
		});
	}

	/** El mismo ciclo que Nacional: copia, reemplazo, retiro que impide exportar también en 2026, y versiones que no cambian. */
	@Test
	void apmUsaLaVigenteYConservaCadaVersionConfirmada() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = new Entorno(url, owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada = new DatosDb(owner).temporada(e.escuela(), 2026, false);
			UUID competencia = ListaExportable.crear(entorno.origen, owner, admin, temporada, APM, 7);
			var servicio = entorno.versiones(true);
			String conLaCopia = entorno.revision(admin, competencia);
			servicio.confirmar(admin, competencia, conLaCopia, SIN_DATOS);
			byte[] primera = servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes();

			// Con lugar para cinco: se agregan dos filas.
			byte[] nueva = PlantillasDePrueba.apm(5); // una sola vez: el archivo guarda la hora en que se armó
			UUID id = entorno.activar(admin, temporada, APM, nueva);
			String conLaNueva = entorno.revision(admin, competencia);
			falla("EDICION_DESACTUALIZADA", () -> servicio.confirmar(admin, competencia, conLaCopia, SIN_DATOS));
			servicio.confirmar(admin, competencia, conLaNueva, SIN_DATOS);
			byte[] segunda = servicio.descargar(admin, competencia, 2, SIN_DATOS).bytes();
			assertThat(List.of(celda(segunda, "E10"), celda(segunda, "E19"), celda(segunda, "F20"), celda(segunda, "F21"), celda(segunda, "F22")))
					.containsExactly("Liga de Prueba", "Apellido7 Nombre", "DELEG", "SUB DELEG", "TECN");
			assertThat(entorno.huellas(competencia)).containsExactly(sha(PlantillasDePrueba.apmOficial()), sha(nueva));

			entorno.plantillas.retirar(admin, id, 1, SIN_DATOS);
			falla("LISTA_INCOMPLETA", () -> servicio.borrador(admin, competencia, SIN_DATOS));
			falla("LISTA_INCOMPLETA", () -> servicio.confirmar(admin, competencia, conLaNueva, SIN_DATOS));

			// La oficial cargada por ADMIN da la misma lista que la copia del sistema.
			entorno.activar(admin, temporada, APM, PlantillasDePrueba.apmOficial());
			assertThat(servicio.borrador(admin, competencia, SIN_DATOS).bytes()).isEqualTo(primera);
			assertThat(servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes()).isEqualTo(primera);
			assertThat(servicio.descargar(admin, competencia, 2, SIN_DATOS).bytes()).isEqualTo(segunda);
		});
	}

	/** Nada se entrega, se guarda ni se audita, y nunca se usa otra plantilla. */
	@Test
	void unaPlantillaQueNoSePuedeUsarSeInforma() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = new Entorno(url, owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada = new DatosDb(owner).temporada(e.escuela(), 2026, false);
			UUID competencia = ListaExportable.crear(entorno.origen, owner, admin, temporada, NACIONAL, 2);
			UUID apm = ListaExportable.crear(entorno.origen, owner, admin, temporada, APM, 2);
			var servicio = entorno.versiones(true);
			UUID id = entorno.activar(admin, temporada, PlantillasDePrueba.sintetica(5));
			String revision = entorno.revision(admin, competencia);
			UUID objeto = entorno.objetos.keySet().iterator().next();
			byte[] sano = entorno.objetos.get(objeto);
			int auditados = entorno.auditados();
			interface Rechazo {
				void es(String codigo, UUID cual) throws Exception;
			}
			Rechazo rechazo = (codigo, cual) -> {
				int objetos = entorno.objetos.size();
				String actual = entorno.revision(admin, cual);
				falla(codigo, () -> servicio.borrador(admin, cual, SIN_DATOS));
				falla(codigo, () -> servicio.confirmar(admin, cual, actual, SIN_DATOS));
				assertThat(entorno.objetos).hasSize(objetos);
			};

			byte[] alterado = sano.clone();
			alterado[10] ^= 1;
			entorno.objetos.put(objeto, alterado);
			rechazo.es("PLANTILLA_DANIADA", competencia);
			entorno.objetos.put(objeto, java.util.Arrays.copyOf(sano, sano.length - 1));
			rechazo.es("PLANTILLA_DANIADA", competencia);
			entorno.objetos.put(objeto, java.util.Arrays.copyOf(sano, sano.length + 1000));
			rechazo.es("PLANTILLA_DANIADA", competencia);
			entorno.objetos.remove(objeto);
			rechazo.es("ALMACEN_NO_DISPONIBLE", competencia);
			entorno.objetos.put(objeto, sano);
			entorno.caido = true;
			rechazo.es("ALMACEN_NO_DISPONIBLE", competencia);
			entorno.caido = false;

			// El validador no las deja entrar: aquí, con el mapa de otra plantilla y como APM.
			registrarVigente(entorno, admin, id, PlantillasDePrueba.sintetica(6), "NACIONAL", 2, "jsonb_set(mapa, '{hoja}', '\"Hoja que no existe\"')");
			rechazo.es("PLANTILLA_NO_COMPATIBLE", competencia);
			registrarVigente(entorno, admin, id, PlantillasDePrueba.sintetica(7), "APM", 1, "mapa");
			rechazo.es("PLANTILLA_NO_COMPATIBLE", apm);

			assertThat(entorno.auditados()).isEqualTo(auditados);
			assertThat(entorno.historial(competencia)).isEmpty();
			// Vuelta a activar la sana, la lista sale con la misma revisión.
			entorno.plantillas.activar(admin, id, 2, SIN_DATOS);
			assertThat(servicio.confirmar(admin, competencia, revision, SIN_DATOS).numero()).isEqualTo(1);
		});
	}

	/** Activar otra plantilla mientras se confirma nunca deja una versión con una plantilla distinta de la que registra. */
	@Test
	void unaActivacionSimultaneaNoMezclaPlantillas() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = new Entorno(url, owner);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID temporada = new DatosDb(owner).temporada(e.escuela(), 2026, false);
			UUID competencia = ListaExportable.crear(entorno.origen, owner, admin, temporada, NACIONAL, 2);
			var servicio = entorno.versiones(true);
			byte[] primera = PlantillasDePrueba.sintetica(5);
			UUID a = entorno.activar(admin, temporada, primera);
			UUID b = entorno.activar(admin, temporada, PlantillasDePrueba.sintetica(6));
			entorno.plantillas.activar(admin, a, 2, SIN_DATOS);
			String revision = entorno.revision(admin, competencia);

			// Se activa otra después de generar el archivo.
			entorno.alGuardar = () -> entorno.plantillas.activar(admin, b, 3, SIN_DATOS);
			falla("EDICION_DESACTUALIZADA", () -> servicio.confirmar(admin, competencia, revision, SIN_DATOS));
			assertThat(entorno.historial(competencia)).isEmpty();

			// Se activa otra y se vuelve a la primera mientras se genera: la lista y su registro son de la misma.
			entorno.plantillas.activar(admin, a, 4, SIN_DATOS);
			entorno.alLeer = () -> entorno.plantillas.activar(admin, b, 5, SIN_DATOS);
			entorno.alGuardar = () -> entorno.plantillas.activar(admin, a, 6, SIN_DATOS);
			servicio.confirmar(admin, competencia, revision, SIN_DATOS);
			assertThat(entorno.vigencia(admin, temporada)).isEqualTo(7);
			assertThat(entorno.huellas(competencia)).containsExactly(sha(primera));
			assertThat(celda(servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes(), "E20")).isEqualTo("TECNICO/A");
		});
	}

	/** Una revisión que el validador no habría aceptado, ya vigente. {@code mapa}: el de la plantilla {@code modelo}, cambiado o no. */
	private static void registrarVigente(Entorno entorno, UsuarioAutenticado admin, UUID modelo, byte[] archivo, String tipo, int vigencia, String mapa) {
		UUID id = UUID.randomUUID();
		UUID objeto = UUID.randomUUID();
		entorno.objetos.put(objeto, archivo);
		entorno.owner.sql("""
				INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id,
				    tamanio_bytes, sha256, mapa, avisos, creado_por)
				SELECT :id, escuela_id, temporada_id, :tipo, CASE WHEN tipo = :tipo THEN 2 ELSE 1 END, storage_bucket, :objeto, :tamanio, :sha, MAPA, avisos, creado_por
				FROM gestion_patin.lista_plantilla WHERE id = :modelo
				""".replace("MAPA", mapa)).param("id", id).param("tipo", tipo).param("objeto", objeto).param("tamanio", archivo.length)
				.param("sha", sha(archivo)).param("modelo", modelo).update();
		for (String evento : List.of("PROBADA", "ACTIVADA")) {
			entorno.owner.sql("""
					INSERT INTO gestion_patin.lista_plantilla_evento (escuela_id, temporada_id, tipo, plantilla_id, evento, vigencia, creado_por)
					SELECT escuela_id, temporada_id, tipo, id, :evento, CAST(:vigencia AS integer), :actor FROM gestion_patin.lista_plantilla WHERE id = :id
					""").param("evento", evento).param("vigencia", evento.equals("ACTIVADA") ? vigencia : null).param("actor", admin.id())
					.param("id", id).update();
		}
	}

	private static String celda(byte[] bytes, String referencia) throws Exception {
		try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
			var r = new org.apache.poi.ss.util.CellReference(referencia);
			return libro.getSheetAt(libro.getActiveSheetIndex()).getRow(r.getRow()).getCell(r.getCol()).getStringCellValue();
		}
	}

	private static String sha(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void falla(String codigo, ThrowingCallable accion) {
		assertThatThrownBy(accion).isInstanceOfSatisfying(ExcepcionNegocio.class, x -> assertThat(x.getCodigo()).isEqualTo(codigo));
	}
}
