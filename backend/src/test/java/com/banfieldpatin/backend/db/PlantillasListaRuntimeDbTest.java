package com.banfieldpatin.backend.db;

import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.conceder;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.enBase;
import static com.banfieldpatin.backend.db.V41CompetenciaDbTest.fuente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.ContenidoLeido;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.documentos.carga.CargaDocumentalService;
import com.banfieldpatin.backend.lbf.ListaVersionService;
import com.banfieldpatin.backend.lbf.PlantillaListaService;
import com.banfieldpatin.backend.lbf.PlantillasDePrueba;
import com.banfieldpatin.backend.lbf.PlantillasPropiedades;
import com.banfieldpatin.backend.lbf.dto.EventoPlantilla;
import com.banfieldpatin.backend.lbf.dto.EventoPlantilla.Tipo;
import com.banfieldpatin.backend.lbf.dto.PlantillaEnUso;
import com.banfieldpatin.backend.lbf.dto.PlantillaRespuesta;
import com.banfieldpatin.backend.lbf.dto.PlantillasPorTipo;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** Plantillas (U10-BIS B2) con los permisos del runtime: historial, vigencia, aislamiento, concurrencia y auditoría. */
@Tag("db")
class PlantillasListaRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;
	private static final TipoCompetencia NACIONAL = TipoCompetencia.NACIONAL;

	/** Objetos guardados y el servicio que los usa. */
	private record Entorno(PlantillaListaService servicio, Map<UUID, byte[]> objetos, JdbcClient jdbc) {

		static Entorno de(String url, boolean habilitado) {
			var origen = fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE);
			var jdbc = JdbcClient.create(origen);
			Map<UUID, byte[]> objetos = new ConcurrentHashMap<>();
			AlmacenDocumentos almacen = mock(AlmacenDocumentos.class);
			when(almacen.prepararDestino()).thenAnswer(i -> DestinoPreparado.desdeRegistro("privado", UUID.randomUUID()));
			doAnswer(i -> objetos.put(i.<DestinoPreparado>getArgument(0).objetoIdInterno(), ((InputStream) i.getArgument(1)).readAllBytes()))
					.when(almacen).crear(any(DestinoPreparado.class), any(), anyLong(), anyString());
			when(almacen.leer(any(), anyLong())).thenAnswer(i -> new ContenidoLeido(objetos.get(i.<DestinoPreparado>getArgument(0).objetoIdInterno()),
					ListaVersionService.TIPO_XLSX));
			CargaDocumentalService carga = mock(CargaDocumentalService.class);
			when(carga.trasEscanear(any(), any())).thenAnswer(i -> i.<Supplier<?>>getArgument(1).get());
			when(carga.conCupo(any())).thenAnswer(i -> i.<Supplier<?>>getArgument(0).get());
			var json = JsonMapper.builder().build();
			return new Entorno(new PlantillaListaService(jdbc, new AuditoriaService(jdbc, json), new PlantillasPropiedades(habilitado),
					new CompetenciasPropiedades(true, Duration.ofSeconds(1)), proveedor(carga), proveedor(almacen), json,
					new DataSourceTransactionManager(origen)), objetos, jdbc);
		}

		@SuppressWarnings("unchecked")
		private static <T> ObjectProvider<T> proveedor(T bean) {
			ObjectProvider<T> proveedor = mock(ObjectProvider.class);
			when(proveedor.getIfAvailable()).thenReturn(bean);
			return proveedor;
		}
	}

	@Test
	void cargaPruebaActivaYRetiraConHistorialCompleto() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = Entorno.de(url, true);
			var servicio = entorno.servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			byte[] oficial = PlantillasDePrueba.oficial();

			var primera = servicio.cargar(admin, e.temporada(), NACIONAL, oficial, SIN_DATOS);
			assertThat(primera.repetida()).isFalse();
			assertThat(primera.plantilla()).extracting(PlantillaRespuesta::revision, PlantillaRespuesta::probada, PlantillaRespuesta::vigente,
					p -> p.mapa().primeraFila(), p -> p.mapa().columnas().nombre()).containsExactly(1, false, false, 13, "E");
			UUID id = primera.plantilla().id();
			// El mismo archivo no crea otra revisión ni otro objeto.
			assertThat(servicio.cargar(admin, e.temporada(), NACIONAL, oficial, SIN_DATOS)).isEqualTo(new PlantillaListaService.Carga(primera.plantilla(), true));
			assertThat(entorno.objetos()).hasSize(1);
			var original = servicio.original(admin, id, SIN_DATOS);
			assertThat(original.nombre()).isEqualTo("plantilla-nacional-r1.xlsx");
			assertThat(original.bytes()).isEqualTo(oficial);

			falla("PLANTILLA_SIN_PRUEBA", () -> servicio.activar(admin, id, 0, SIN_DATOS));
			assertThat(servicio.probar(admin, id, SIN_DATOS).nombre()).isEqualTo("plantilla-nacional-r1-prueba.xlsx");
			falla("PLANTILLA_NO_VIGENTE", () -> servicio.retirar(admin, id, 0, SIN_DATOS));
			assertThat(vigentes(servicio.activar(admin, id, 0, SIN_DATOS))).containsExactly(tuple("1", 1));
			// Activar la que ya es vigente no agrega nada.
			assertThat(servicio.activar(admin, id, 1, SIN_DATOS).version()).isEqualTo("1");

			UUID otra = servicio.cargar(admin, e.temporada(), NACIONAL, PlantillasDePrueba.sintetica(12), SIN_DATOS).plantilla().id();
			servicio.probar(admin, otra, SIN_DATOS);
			falla("EDICION_DESACTUALIZADA", () -> servicio.activar(admin, otra, 0, SIN_DATOS));
			assertThat(vigentes(servicio.activar(admin, otra, 1, SIN_DATOS))).containsExactly(tuple("2", 2));
			falla("PLANTILLA_NO_VIGENTE", () -> servicio.retirar(admin, id, 2, SIN_DATOS));
			var retirada = servicio.retirar(admin, otra, 2, SIN_DATOS);
			assertThat(retirada.version()).isEqualTo("3");
			assertThat(retirada.revisiones()).extracting(PlantillaRespuesta::revision, PlantillaRespuesta::probada, PlantillaRespuesta::vigente)
					.containsExactly(tuple(2, true, false), tuple(1, true, false));
			// Una revisión anterior se puede volver a activar sin otra prueba.
			assertThat(vigentes(servicio.activar(admin, id, 3, SIN_DATOS))).containsExactly(tuple("4", 1));

			var lista = servicio.listar(admin, e.temporada());
			assertThat(lista).extracting(PlantillasPorTipo::tipo, PlantillasPorTipo::version, p -> p.revisiones().size())
					.containsExactly(tuple(TipoCompetencia.APM, "0", 0), tuple(NACIONAL, "4", 2));

			assertThat(lista.get(1).historial()).extracting(EventoPlantilla::evento, EventoPlantilla::revision).containsExactly(
					tuple(Tipo.ACTIVADA, 1), tuple(Tipo.RETIRADA, 2), tuple(Tipo.ACTIVADA, 2), tuple(Tipo.ACTIVADA, 1));
			assertThat(lista.get(1).historial()).extracting(EventoPlantilla::ocurridoEn).doesNotContainNull();

			// Un objeto alterado no se entrega ni se prueba.
			entorno.objetos().values().forEach(b -> b[10] ^= 1);
			falla("PLANTILLA_DANIADA", () -> servicio.original(admin, id, SIN_DATOS));
			falla("PLANTILLA_DANIADA", () -> servicio.probar(admin, id, SIN_DATOS));

			assertThat(owner.sql("""
					SELECT accion || ' ' || (detalle->>'tipo') || ' ' || coalesce(detalle->>'revision', '-') || ' ' || coalesce(detalle->>'vigencia', '-')
					FROM gestion_patin.auditoria WHERE accion LIKE 'LISTA_PLANTILLA%' ORDER BY id
					""").query(String.class).list()).containsExactly("LISTA_PLANTILLA_CARGADA NACIONAL 1 -", "LISTA_PLANTILLA_DESCARGADA NACIONAL 1 -",
							"LISTA_PLANTILLA_PROBADA NACIONAL 1 -", "LISTA_PLANTILLA_ACTIVADA NACIONAL 1 1", "LISTA_PLANTILLA_CARGADA NACIONAL 2 -",
							"LISTA_PLANTILLA_PROBADA NACIONAL 2 -", "LISTA_PLANTILLA_ACTIVADA NACIONAL 2 2", "LISTA_PLANTILLA_RETIRADA NACIONAL 2 3",
							"LISTA_PLANTILLA_ACTIVADA NACIONAL 1 4");
		});
	}

	/** Las dos numeran sus revisiones y su vigencia por separado. */
	@Test
	void apmTieneSusPropiasRevisionesYSuVigencia() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var servicio = Entorno.de(url, true).servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID nacional = servicio.cargar(admin, e.temporada(), NACIONAL, PlantillasDePrueba.oficial(), SIN_DATOS).plantilla().id();
			servicio.probar(admin, nacional, SIN_DATOS);
			servicio.activar(admin, nacional, 0, SIN_DATOS);

			var primera = servicio.cargar(admin, e.temporada(), TipoCompetencia.APM, PlantillasDePrueba.apmOficial(), SIN_DATOS);
			assertThat(primera.plantilla()).extracting(PlantillaRespuesta::tipo, PlantillaRespuesta::revision, p -> p.mapa().institucion(), p -> p.mapa().categoria(),
					p -> p.mapa().columnas().club()).containsExactly(TipoCompetencia.APM, 1, null, null, "F");
			assertThat(servicio.cargar(admin, e.temporada(), TipoCompetencia.APM, PlantillasDePrueba.apmOficial(), SIN_DATOS).repetida()).isTrue();
			UUID id = primera.plantilla().id();
			falla("PLANTILLA_SIN_PRUEBA", () -> servicio.activar(admin, id, 0, SIN_DATOS));
			assertThat(servicio.probar(admin, id, SIN_DATOS).nombre()).isEqualTo("plantilla-apm-r1-prueba.xlsx");
			servicio.activar(admin, id, 0, SIN_DATOS);
			UUID otra = servicio.cargar(admin, e.temporada(), TipoCompetencia.APM, PlantillasDePrueba.apm(12), SIN_DATOS).plantilla().id();
			servicio.probar(admin, otra, SIN_DATOS);
			falla("EDICION_DESACTUALIZADA", () -> servicio.activar(admin, otra, 0, SIN_DATOS));
			servicio.activar(admin, otra, 1, SIN_DATOS);
			servicio.retirar(admin, otra, 2, SIN_DATOS);

			assertThat(servicio.listar(admin, e.temporada())).extracting(PlantillasPorTipo::tipo, PlantillasPorTipo::version, p -> p.revisiones().size(),
					PlantillasPorTipo::enUso).containsExactly(tuple(TipoCompetencia.APM, "3", 2, PlantillaEnUso.NINGUNA), tuple(NACIONAL, "1", 1, PlantillaEnUso.CARGADA));
		});
	}

	/** Lo mismo que decide el generador: la copia de 2026 deja de usarse con la primera activación y un retiro no la recupera. */
	@Test
	void informaConQuePlantillaSalenLasListas() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var servicio = Entorno.de(url, true).servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID de2026 = owner.sql("SELECT id FROM gestion_patin.temporada WHERE escuela_id = :e AND anio = 2026").param("e", e.escuela()).query(UUID.class)
					.optional().orElseGet(() -> new DatosDb(owner).temporada(e.escuela(), 2026, false));
			UUID de2028 = new DatosDb(owner).temporada(e.escuela(), 2028, false);
			assertThat(servicio.listar(admin, de2026)).extracting(PlantillasPorTipo::enUso).containsExactly(PlantillaEnUso.SISTEMA, PlantillaEnUso.SISTEMA);
			assertThat(servicio.listar(admin, de2028)).extracting(PlantillasPorTipo::enUso).containsExactly(PlantillaEnUso.NINGUNA, PlantillaEnUso.NINGUNA);
			assertThat(servicio.listar(admin, de2028)).allSatisfy(p -> assertThat(p.historial()).isEmpty());
			for (UUID temporada : List.of(de2026, de2028)) {
				UUID id = servicio.cargar(admin, temporada, NACIONAL, PlantillasDePrueba.oficial(), SIN_DATOS).plantilla().id();
				servicio.probar(admin, id, SIN_DATOS);
				// Cargar y probar no cambia con qué salen las listas.
				assertThat(servicio.listar(admin, temporada).get(1).enUso()).isEqualTo(temporada.equals(de2026) ? PlantillaEnUso.SISTEMA : PlantillaEnUso.NINGUNA);
				assertThat(servicio.listar(admin, temporada).get(1).historial()).isEmpty();
				assertThat(servicio.activar(admin, id, 0, SIN_DATOS).enUso()).isEqualTo(PlantillaEnUso.CARGADA);
				assertThat(servicio.retirar(admin, id, 1, SIN_DATOS).enUso()).isEqualTo(PlantillaEnUso.NINGUNA);
			}
			// El otro tipo de competencia no cambia.
			assertThat(servicio.listar(admin, de2026).get(0).enUso()).isEqualTo(PlantillaEnUso.SISTEMA);
		});
	}

	@Test
	void loRechazadoNoSeGuardaNiSeRepite() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = Entorno.de(url, true);
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			for (var caso : List.of(Map.entry(NACIONAL, PlantillasDePrueba.conDatos()), Map.entry(TipoCompetencia.APM, PlantillasDePrueba.oficial()),
					Map.entry(NACIONAL, PlantillasDePrueba.apmOficial()),
					Map.entry(NACIONAL, new byte[0]))) {
				assertThatThrownBy(() -> entorno.servicio().cargar(admin, e.temporada(), caso.getKey(), caso.getValue(), SIN_DATOS))
						.isInstanceOfSatisfying(ExcepcionNegocio.class, x -> {
							assertThat(x.getCodigo()).isEqualTo("PLANTILLA_RECHAZADA");
							assertThat(x.getDetalles()).isNotEmpty();
							assertThat(x.getMessage() + x.getDetalles()).doesNotContain("Inventada");
						});
			}
			assertThat(entorno.objetos()).isEmpty();
			assertThat(owner.sql("SELECT count(*) FROM gestion_patin.lista_plantilla").query(Integer.class).single()).isZero();
			assertThat(owner.sql("SELECT accion || detalle::text FROM gestion_patin.auditoria WHERE accion LIKE 'LISTA_PLANTILLA%' ORDER BY id")
					.query(String.class).list()).hasSize(4).allMatch(t -> t.startsWith("LISTA_PLANTILLA_RECHAZADA") && !t.contains("Inventada"))
					.first().asString().contains("DATOS_PERSONALES");
		});
	}

	@Test
	void otraEscuelaOtroRolYLaBanderaApagadaNoAccedenANada() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var servicio = Entorno.de(url, true).servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			byte[] oficial = PlantillasDePrueba.oficial();
			UUID id = servicio.cargar(admin, e.temporada(), NACIONAL, oficial, SIN_DATOS).plantilla().id();
			servicio.probar(admin, id, SIN_DATOS);

			var datos = new DatosDb(owner);
			UUID otraEscuela = datos.escuela("plantillas-ajena");
			UUID temporadaAjena = datos.temporada(otraEscuela, 2027, true);
			var ajeno = new UsuarioAutenticado(datos.admin(otraEscuela, "plantillas-ajena@admin.invalid", true), otraEscuela, null, Rol.ADMIN);
			var familia = new UsuarioAutenticado(e.cuenta(), e.escuela(), UUID.randomUUID(), Rol.FAMILIA);
			var apagado = Entorno.de(url, false).servicio();
			int auditados = auditados(owner);
			for (var caso : List.of(Map.entry("ajeno", ajeno), Map.entry("familia", familia), Map.entry("apagado", admin))) {
				var s = caso.getKey().equals("apagado") ? apagado : servicio;
				var quien = caso.getValue();
				String errorTemporada = Map.of("ajeno", "TEMPORADA_NO_ENCONTRADA", "familia", "ACCESO_DENEGADO", "apagado", "PLANTILLAS_DESHABILITADAS").get(caso.getKey());
				String errorPlantilla = caso.getKey().equals("ajeno") ? "PLANTILLA_NO_ENCONTRADA" : errorTemporada;
				falla(errorTemporada, () -> s.listar(quien, e.temporada()));
				if (caso.getKey().equals("ajeno")) {
					assertThat(s.disponibles(quien)).isEmpty();
				} else {
					falla(errorTemporada, () -> s.disponibles(quien));
				}
				falla(errorTemporada, () -> s.cargar(quien, e.temporada(), NACIONAL, oficial, SIN_DATOS));
				falla(errorPlantilla, () -> s.original(quien, id, SIN_DATOS));
				falla(errorPlantilla, () -> s.probar(quien, id, SIN_DATOS));
				falla(errorPlantilla, () -> s.activar(quien, id, 0, SIN_DATOS));
				falla(errorPlantilla, () -> s.retirar(quien, id, 0, SIN_DATOS));
			}
			assertThat(auditados(owner)).isEqualTo(auditados);
			// El mismo archivo en otra escuela es otra plantilla, que no ve ni altera la primera.
			var propia = servicio.cargar(ajeno, temporadaAjena, NACIONAL, oficial, SIN_DATOS);
			assertThat(propia.repetida()).isFalse();
			servicio.probar(ajeno, propia.plantilla().id(), SIN_DATOS);
			servicio.activar(ajeno, propia.plantilla().id(), 0, SIN_DATOS);
			assertThat(servicio.listar(admin, e.temporada()).get(1)).satisfies(p -> {
				assertThat(p.version()).isEqualTo("0");
				assertThat(p.revisiones()).extracting(PlantillaRespuesta::id, PlantillaRespuesta::vigente).containsExactly(tuple(id, false));
			});
			// Y en otra temporada de la misma escuela, también.
			assertThat(servicio.cargar(admin, datos.temporada(e.escuela(), 2028, false), NACIONAL, oficial, SIN_DATOS).plantilla())
					.extracting(PlantillaRespuesta::revision, PlantillaRespuesta::probada).containsExactly(1, false);
		});
	}

	@Test
	void lasOperacionesSimultaneasNoSePisan() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = Entorno.de(url, true);
			var servicio = entorno.servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			byte[] oficial = PlantillasDePrueba.oficial();

			// El mismo archivo cuatro veces a la vez: una sola revisión.
			var iguales = aLaVez(4, i -> servicio.cargar(admin, e.temporada(), NACIONAL, oficial, SIN_DATOS));
			assertThat(iguales).allMatch(r -> r instanceof PlantillaListaService.Carga);
			assertThat(iguales.stream().map(r -> ((PlantillaListaService.Carga) r).plantilla().id()).distinct()).hasSize(1);
			assertThat(iguales.stream().filter(r -> !((PlantillaListaService.Carga) r).repetida())).hasSize(1);
			// Archivos distintos a la vez: revisiones consecutivas.
			byte[][] distintos = { PlantillasDePrueba.sintetica(5), PlantillasDePrueba.sintetica(6), PlantillasDePrueba.sintetica(7) };
			assertThat(aLaVez(3, i -> servicio.cargar(admin, e.temporada(), NACIONAL, distintos[i], SIN_DATOS).plantilla().revision()))
					.containsExactlyInAnyOrder(2, 3, 4);

			// Cuatro activaciones con la misma versión observada: gana una y las demás se enteran.
			var ids = servicio.listar(admin, e.temporada()).get(1).revisiones().stream().map(PlantillaRespuesta::id).toList();
			for (UUID id : ids) {
				servicio.probar(admin, id, SIN_DATOS);
			}
			assertThat(aLaVez(4, i -> servicio.activar(admin, ids.get(i), 0, SIN_DATOS).version()))
					.containsExactlyInAnyOrder("1", "EDICION_DESACTUALIZADA", "EDICION_DESACTUALIZADA", "EDICION_DESACTUALIZADA");
			assertThat(vigentes(servicio.listar(admin, e.temporada()).get(1))).hasSize(1);

			// Si otra operación retiene la temporada, se avisa en lugar de esperar sin límite.
			var ajena = new TransactionTemplate(new DataSourceTransactionManager(fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE)));
			var retenida = JdbcClient.create(((DataSourceTransactionManager) ajena.getTransactionManager()).getDataSource());
			ajena.executeWithoutResult(t -> {
				retenida.sql("SELECT id FROM gestion_patin.temporada WHERE id = :id FOR NO KEY UPDATE").param("id", e.temporada()).query(UUID.class).single();
				assertThat(aLaVez(1, i -> servicio.activar(admin, ids.get(0), 1, SIN_DATOS)).getFirst().toString()).contains("55P03");
			});
			assertThat(servicio.listar(admin, e.temporada()).get(1).version()).isEqualTo("1");
		});
	}

	/** Una revisión guardada que el sistema ya no sabe completar: aquí, con el mapa de otra plantilla. */
	@Test
	void unaRevisionQueYaNoSePuedeCompletarNoQuedaProbada() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var entorno = Entorno.de(url, true);
			var servicio = entorno.servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			servicio.cargar(admin, e.temporada(), NACIONAL, PlantillasDePrueba.oficial(), SIN_DATOS);
			UUID otra = UUID.randomUUID();
			UUID objeto = UUID.randomUUID();
			entorno.objetos().put(objeto, PlantillasDePrueba.oficial());
			owner.sql("""
					INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id,
					    tamanio_bytes, sha256, mapa, avisos, creado_por)
					SELECT :id, escuela_id, :temporada, tipo, 1, storage_bucket, :objeto, tamanio_bytes, sha256,
					       jsonb_set(mapa, '{hoja}', '"Hoja que no existe"'), avisos, creado_por
					FROM gestion_patin.lista_plantilla
					""").param("id", otra).param("objeto", objeto).param("temporada", new DatosDb(owner).temporada(e.escuela(), 2028, false)).update();
			falla("PLANTILLA_NO_COMPATIBLE", () -> servicio.probar(admin, otra, SIN_DATOS));
			assertThat(owner.sql("SELECT count(*) FROM gestion_patin.lista_plantilla_evento").query(Integer.class).single()).isZero();
			assertThat(owner.sql("SELECT count(*) FROM gestion_patin.auditoria WHERE accion = 'LISTA_PLANTILLA_PROBADA'").query(Integer.class).single())
					.isZero();
		});
	}

	/** Lo que no se puede auditar no se hace ni se entrega. */
	@Test
	void sinAuditoriaNoHayCambiosNiDescargas() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7", "u10bis");
			var servicio = Entorno.de(url, true).servicio();
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);
			UUID id = servicio.cargar(admin, e.temporada(), NACIONAL, PlantillasDePrueba.oficial(), SIN_DATOS).plantilla().id();
			servicio.probar(admin, id, SIN_DATOS);
			var antes = servicio.listar(admin, e.temporada());
			String eventos = "SELECT count(*) FROM gestion_patin.lista_plantilla_evento";
			int cantidad = owner.sql(eventos).query(Integer.class).single();
			owner.sql("REVOKE INSERT ON gestion_patin.auditoria FROM " + V41CompetenciaDbTest.RUNTIME).update();
			for (ThrowingCallable accion : List.<ThrowingCallable>of(() -> servicio.activar(admin, id, 0, SIN_DATOS), () -> servicio.probar(admin, id, SIN_DATOS),
					() -> servicio.original(admin, id, SIN_DATOS),
					() -> servicio.cargar(admin, e.temporada(), NACIONAL, PlantillasDePrueba.sintetica(5), SIN_DATOS))) {
				assertThatThrownBy(accion).hasStackTraceContaining("auditoria");
			}
			assertThat(servicio.listar(admin, e.temporada())).isEqualTo(antes);
			assertThat(owner.sql(eventos).query(Integer.class).single()).isEqualTo(cantidad);
		});
	}

	private interface Tarea {
		Object hacer(int i) throws Exception;
	}

	/** El resultado de cada tarea, su código de error o, si no es un error de negocio, el estado de la base. */
	private static List<Object> aLaVez(int cuantas, Tarea tarea) {
		var salida = new CyclicBarrier(cuantas);
		try (var hilos = Executors.newFixedThreadPool(cuantas)) {
			List<Callable<Object>> tareas = new ArrayList<>();
			for (int i = 0; i < cuantas; i++) {
				int cual = i;
				tareas.add(() -> {
					salida.await();
					try {
						return tarea.hacer(cual);
					} catch (ExcepcionNegocio x) {
						return x.getCodigo();
					} catch (org.springframework.dao.DataAccessException x) {
						return x.getMostSpecificCause() instanceof java.sql.SQLException s ? s.getSQLState() : x.toString();
					}
				});
			}
			var resultados = new ArrayList<Object>();
			for (var f : hilos.invokeAll(tareas)) {
				resultados.add(f.get());
			}
			return resultados;
		} catch (Exception x) {
			throw new IllegalStateException(x);
		}
	}

	private static List<org.assertj.core.groups.Tuple> vigentes(PlantillasPorTipo p) {
		return p.revisiones().stream().filter(PlantillaRespuesta::vigente).map(r -> tuple(p.version(), r.revision())).toList();
	}

	private static int auditados(JdbcClient owner) {
		return owner.sql("SELECT count(*) FROM gestion_patin.auditoria").query(Integer.class).single();
	}

	private static void falla(String codigo, ThrowingCallable accion) {
		assertThatThrownBy(accion).isInstanceOfSatisfying(ExcepcionNegocio.class, x -> assertThat(x.getCodigo()).isEqualTo(codigo));
	}
}
