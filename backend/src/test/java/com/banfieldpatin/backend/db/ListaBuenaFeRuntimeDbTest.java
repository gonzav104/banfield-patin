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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.ConsolidadoAdminService;
import com.banfieldpatin.backend.competencias.ConvocatoriaAdminService;
import com.banfieldpatin.backend.competencias.EstadoInscripcion;
import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.ContenidoLeido;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.lbf.CategoriaCompetencia;
import com.banfieldpatin.backend.lbf.DatosListaAdminService;
import com.banfieldpatin.backend.lbf.FuncionResponsable;
import com.banfieldpatin.backend.lbf.ListaBuenaFeService;
import com.banfieldpatin.backend.lbf.LibroVerificado;
import com.banfieldpatin.backend.lbf.ListaVersionService;
import com.banfieldpatin.backend.lbf.PlantillasPropiedades;
import com.banfieldpatin.backend.lbf.SelectorPlantilla;
import com.banfieldpatin.backend.lbf.dto.AjusteCategoriaSolicitud;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.Faltante;
import com.banfieldpatin.backend.lbf.dto.ParticipanteLista;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

import tools.jackson.databind.json.JsonMapper;

/** F7-3 como runtime restringido: conjunto confirmado, faltantes, categoría, orden y revisión. */
@Tag("db")
class ListaBuenaFeRuntimeDbTest {

	private static final DatosSolicitud SIN_DATOS = DatosSolicitud.NINGUNA;

	@Test
	void vistaPreviaConFaltantesAjusteYOrden() throws Exception {
		enBase((url, owner, sinUso, e) -> {
			conceder(url, "f7");
			var origen = fuente(url, V41CompetenciaDbTest.RUNTIME, V41CompetenciaDbTest.CLAVE);
			var jdbc = JdbcClient.create(origen);
			var tx = new TransactionTemplate(new DataSourceTransactionManager(origen));
			var auditoria = new AuditoriaService(jdbc, JsonMapper.builder().build());
			var propiedades = new CompetenciasPropiedades(true, Duration.ofSeconds(3));
			var competencias = new CompetenciaAdminService(jdbc, auditoria, propiedades, Clock.systemUTC());
			var convocatorias = new ConvocatoriaAdminService(jdbc, auditoria, propiedades);
			var consolidado = new ConsolidadoAdminService(jdbc, auditoria, propiedades);
			var datos = new DatosListaAdminService(jdbc, auditoria, propiedades);
			var lista = new ListaBuenaFeService(jdbc, auditoria, propiedades, datos,
					new SelectorPlantilla(jdbc, new PlantillasPropiedades(false), JsonMapper.builder().build()));
			var admin = new UsuarioAutenticado(e.admin(), e.escuela(), null, Rol.ADMIN);

			int anio = owner.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :id").param("id", e.temporada())
					.query(Integer.class).single();
			var semillas = new DatosDb(owner);
			UUID zeta = semillas.deportista(e.escuela(), "40000001", "Ana", "Zeta");
			UUID alvarez = semillas.deportista(e.escuela(), "40000002", "Bea", "Álvarez");
			UUID bravo = semillas.deportista(e.escuela(), "40000003", "Cora", "Bravo");
			UUID ausente = semillas.deportista(e.escuela(), "40000004", "Dana", "Ausente");
			List<UUID> todos = List.of(zeta, alvarez, bravo, ausente);
			for (UUID id : todos) {
				owner.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento = :n WHERE id = :id")
						.param("n", LocalDate.of(anio - 12, 5, 1)).param("id", id).update();
				owner.sql("""
						INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id, rama, divisional,
						    numero_corredor)
						VALUES (:e, :d, :t, 'Damas', :div, :num)
						ON CONFLICT (deportista_id, temporada_id)
						DO UPDATE SET rama = 'Damas', divisional = excluded.divisional, numero_corredor = excluded.numero_corredor
						""").param("e", e.escuela()).param("d", id).param("t", e.temporada())
						.param("div", id.equals(bravo) ? null : "Transicion").param("num", Integer.toString(todos.indexOf(id) + 1)).update();
			}

			UUID competencia = tx.execute(t -> competencias.crear(admin, new CompetenciaSolicitud(e.temporada(), "Copa",
					TipoCompetencia.NACIONAL, "San Pedro", LocalDate.of(anio, 12, 15),
					Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS), null), SIN_DATOS)).id();
			tx.execute(t -> convocatorias.convocar(admin, competencia, todos, SIN_DATOS));
			tx.execute(t -> competencias.publicar(admin, competencia, 0, SIN_DATOS));
			assertThatThrownBy(() -> tx.execute(t -> lista.vistaPrevia(admin, competencia)))
					.isInstanceOfSatisfying(ExcepcionNegocio.class,
							x -> assertThat(x.getCodigo()).isEqualTo("COMPETENCIA_NO_CERRADA"));
			var filas = tx.execute(t -> consolidado.consolidado(admin, competencia, (EstadoInscripcion) null, false,
					Pagina.pedir(0, 100))).filas().contenido();
			for (var fila : filas) {
				var respuesta = fila.deportistaId().equals(ausente) ? RespuestaFamilia.NO_PARTICIPA
						: RespuestaFamilia.PARTICIPA;
				tx.execute(t -> consolidado.responder(admin, competencia, fila.id(),
						new RespuestaAdminSolicitud(respuesta, "Avisó", Long.parseLong(fila.version())), SIN_DATOS));
			}
			tx.execute(t -> competencias.cerrar(admin, competencia, 1, SIN_DATOS));

			VistaPreviaLista inicial = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(inicial.participantes()).extracting(ParticipanteLista::apellido, ParticipanteLista::categoria)
					.containsExactly(tuple("Álvarez", CategoriaCompetencia.QUINTA),
							tuple("Bravo", CategoriaCompetencia.QUINTA), tuple("Zeta", CategoriaCompetencia.QUINTA));
			assertThat(inicial.exportable()).isFalse();
			assertThat(inicial.faltantes()).extracting(Faltante::campo).contains("organizador", "entrenador", "delegado",
					"divisional");

			var zetaFila = inicial.participantes().get(2);
			tx.executeWithoutResult(t -> lista.ajustarCategoria(admin, competencia, zetaFila.convocatoriaId(),
					new AjusteCategoriaSolicitud("CUARTA", 0L), SIN_DATOS));
			assertThatThrownBy(() -> tx.executeWithoutResult(t -> lista.ajustarCategoria(admin, competencia,
					zetaFila.convocatoriaId(), new AjusteCategoriaSolicitud(null, 0L), SIN_DATOS)))
					.isInstanceOfSatisfying(ExcepcionNegocio.class,
							x -> assertThat(x.getCodigo()).isEqualTo("EDICION_DESACTUALIZADA"));
			// Quien no confirmó no está en la lista: no admite ajuste.
			UUID noVa = filas.stream().filter(f -> f.deportistaId().equals(ausente)).findFirst().orElseThrow().id();
			assertThatThrownBy(() -> tx.executeWithoutResult(t -> lista.ajustarCategoria(admin, competencia, noVa,
					new AjusteCategoriaSolicitud("MAYOR", 0L), SIN_DATOS)))
					.isInstanceOfSatisfying(ExcepcionNegocio.class,
							x -> assertThat(x.getCodigo()).isEqualTo("CONVOCATORIA_NO_ENCONTRADA"));
			assertThat(zetaFila.dniEnmascarado()).isEqualTo("•••••001");
			assertThat(zetaFila.toString()).doesNotContain("40000001", "Zeta");
			VistaPreviaLista ajustada = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(ajustada.participantes().getFirst()).extracting(ParticipanteLista::apellido,
					ParticipanteLista::categoriaCalculada, ParticipanteLista::categoria, ParticipanteLista::version)
					.containsExactly("Zeta", CategoriaCompetencia.QUINTA, CategoriaCompetencia.CUARTA, "1");
			assertThat(ajustada.revision()).isNotEqualTo(inicial.revision());

			// Completados los faltantes, la lista queda exportable.
			owner.sql("UPDATE gestion_patin.deportista_temporada SET divisional = 'Intermedia' WHERE deportista_id = :id")
					.param("id", bravo).update();
			owner.sql("UPDATE gestion_patin.escuela SET nombre_federativo = 'Club de prueba' WHERE id = :id")
					.param("id", e.escuela()).update();
			for (FuncionResponsable funcion : FuncionResponsable.values()) {
				tx.execute(t -> datos.guardarPredeterminado(admin, funcion,
						new ResponsableSolicitud("Prueba", "Persona", "20111222", LocalDate.of(1990, 1, 1), 0L), SIN_DATOS));
			}
			tx.execute(t -> datos.guardarCabecera(admin, competencia, new CabeceraListaSolicitud("Liga", null, 0L),
					SIN_DATOS));
			VistaPreviaLista completa = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			// Una temporada sin plantilla aprobada no exporta, aunque los datos estén completos.
			assertThat(completa.faltantes()).extracting(Faltante::campo).containsExactly("temporada");
			assertThat(completa.exportable()).isFalse();
			owner.sql("UPDATE gestion_patin.temporada SET anio = 2026 WHERE id = :id").param("id", e.temporada()).update();
			LocalDate nacimiento = LocalDate.of(2015, 5, 1);
			owner.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento = :n WHERE escuela_id = :e").param("n", nacimiento)
					.param("e", e.escuela()).update();
			completa = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(completa.faltantes()).isEmpty();
			assertThat(completa.exportable()).isTrue();
			// Una fecha guardada que Excel no puede mostrar se pide de nuevo, con nombre y apellido, en vez de frenar la exportación.
			for (var caso : Map.of(LocalDate.of(213, 5, 1), 1, LocalDate.of(1900, 2, 28), 1, LocalDate.of(1900, 3, 1), 0).entrySet()) {
				owner.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento = :n WHERE id = :id").param("n", caso.getKey())
						.param("id", bravo).update();
				owner.sql("UPDATE gestion_patin.lista_responsable SET fecha_nacimiento = :n WHERE funcion = 'DELEGADO'")
						.param("n", caso.getKey()).update();
				var revisada = tx.execute(t -> lista.vistaPrevia(admin, competencia));
				assertThat(revisada.faltantes()).as("%s", caso.getKey()).extracting(Faltante::campo).containsExactlyElementsOf(
						caso.getValue() == 0 ? List.of() : List.of("delegado.fechaNacimiento", "fechaNacimiento"));
				assertThat(revisada.exportable()).isEqualTo(caso.getValue() == 0);
			}
			owner.sql("UPDATE gestion_patin.deportista SET fecha_nacimiento = :n WHERE id = :id")
					.param("n", nacimiento).param("id", bravo).update();
			owner.sql("UPDATE gestion_patin.lista_responsable SET fecha_nacimiento = DATE '1990-01-01'").update();
			var repetida = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(tx.execute(t -> lista.vistaPrevia(admin, competencia)).revision()).isEqualTo(repetida.revision());
			var servicio = versiones(owner, jdbc, origen, lista, admin, competencia, completa.revision());
			// El número de deportista es obligatorio en APM (RF-18) y no en Nacional.
			owner.sql("UPDATE gestion_patin.deportista_temporada SET numero_corredor = NULL WHERE deportista_id = :id")
					.param("id", bravo).update();
			var sinNumero = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(sinNumero.faltantes()).isEmpty();
			owner.sql("ALTER TABLE gestion_patin.competencia DISABLE TRIGGER trg_competencia_validar").update();
			owner.sql("UPDATE gestion_patin.competencia SET tipo = 'APM' WHERE id = :id").param("id", competencia).update();
			assertThat(tx.execute(t -> lista.vistaPrevia(admin, competencia)).faltantes()).extracting(Faltante::campo)
					.containsExactly("numeroCorredor");
			// En APM la categoría va abreviada: una rama o una divisional que no se conoce impide exportar, sin repetir su valor.
			owner.sql("UPDATE gestion_patin.deportista_temporada SET numero_corredor = '3', rama = 'Mixta', divisional = 'Iniciacion' WHERE deportista_id = :id")
					.param("id", bravo).update();
			var desconocida = tx.execute(t -> lista.vistaPrevia(admin, competencia));
			assertThat(desconocida.faltantes()).extracting(Faltante::campo).containsExactly("rama.desconocida", "divisional.desconocida");
			assertThat(desconocida.faltantes()).extracting(Faltante::id).containsOnly(
					desconocida.participantes().stream().filter(p -> "Mixta".equals(p.rama())).findFirst().orElseThrow().convocatoriaId());
			assertThat(desconocida.exportable()).isFalse();
			// Nacional escribe el texto como está.
			owner.sql("UPDATE gestion_patin.competencia SET tipo = 'NACIONAL' WHERE id = :id").param("id", competencia).update();
			assertThat(tx.execute(t -> lista.vistaPrevia(admin, competencia)).faltantes()).isEmpty();
			owner.sql("UPDATE gestion_patin.competencia SET tipo = 'APM' WHERE id = :id").param("id", competencia).update();
			// Un dato vacío se informa una sola vez, como faltante.
			owner.sql("UPDATE gestion_patin.deportista_temporada SET rama = NULL, divisional = 'transición' WHERE deportista_id = :id")
					.param("id", bravo).update();
			assertThat(tx.execute(t -> lista.vistaPrevia(admin, competencia)).faltantes()).extracting(Faltante::campo).containsExactly("rama");
			// Con los datos cargados, la misma competencia sale en el formato APM: borrador y versión definitiva.
			owner.sql("UPDATE gestion_patin.deportista_temporada SET rama = 'Femenino' WHERE deportista_id = :id").param("id", bravo).update();
			LibroVerificado.comprobar(servicio.borrador(admin, competencia, SIN_DATOS).bytes(), TipoCompetencia.APM, 3);
			var apm = servicio.confirmar(admin, competencia, tx.execute(t -> lista.vistaPrevia(admin, competencia)).revision(),
					SIN_DATOS);
			LibroVerificado.comprobar(servicio.descargar(admin, competencia, apm.numero(), SIN_DATOS).bytes(),
					TipoCompetencia.APM, 3);
		});
	}
	/** F7-6: borrador, confirmación idempotente, versiones inmutables y descarga verificada por huella. */
	private static ListaVersionService versiones(JdbcClient owner, JdbcClient jdbc, javax.sql.DataSource origen,
			ListaBuenaFeService lista, UsuarioAutenticado admin, UUID competencia, String revision) throws Exception {
		var guardados = new java.util.HashMap<UUID, byte[]>();
		AlmacenDocumentos almacen = mock(AlmacenDocumentos.class);
		when(almacen.prepararDestino())
				.thenAnswer(i -> DestinoPreparado.desdeRegistro("listas", UUID.randomUUID()));
		doAnswer(i -> {
			DestinoPreparado destino = i.getArgument(0);
			guardados.put(destino.objetoIdInterno(), ((java.io.InputStream) i.getArgument(1)).readAllBytes());
			return null;
		}).when(almacen).crear(any(DestinoPreparado.class), any(), anyLong(), anyString());
		when(almacen.leer(any(), anyLong())).thenAnswer(i -> new ContenidoLeido(
				guardados.get(i.<DestinoPreparado>getArgument(0).objetoIdInterno()), ListaVersionService.TIPO_XLSX));
		@SuppressWarnings("unchecked")
		ObjectProvider<AlmacenDocumentos> proveedor = mock(ObjectProvider.class);
		var servicio = new ListaVersionService(jdbc, lista, new AuditoriaService(jdbc, JsonMapper.builder().build()),
				new CompetenciasPropiedades(true, Duration.ofSeconds(3)), proveedor, Clock.systemUTC(),
				new DataSourceTransactionManager(origen));

		var borrador = servicio.borrador(admin, competencia, SIN_DATOS);
		assertThat(borrador.nombre()).isEqualTo("lista-buena-fe-nacional-borrador.xlsx");
		LibroVerificado.comprobar(borrador.bytes(), TipoCompetencia.NACIONAL, 3);
		// Sin almacenamiento configurado no se confirma nada.
		assertThatThrownBy(() -> servicio.confirmar(admin, competencia, revision, SIN_DATOS))
				.isInstanceOfSatisfying(ExcepcionNegocio.class,
						x -> assertThat(x.getCodigo()).isEqualTo("ALMACEN_NO_DISPONIBLE"));
		when(proveedor.getIfAvailable()).thenReturn(almacen);
		assertThatThrownBy(() -> servicio.confirmar(admin, competencia, "0".repeat(64), SIN_DATOS))
				.isInstanceOfSatisfying(ExcepcionNegocio.class,
						x -> assertThat(x.getCodigo()).isEqualTo("EDICION_DESACTUALIZADA"));
		var primera = servicio.confirmar(admin, competencia, revision, SIN_DATOS);
		assertThat(primera.numero()).isEqualTo(1);
		assertThat(servicio.confirmar(admin, competencia, revision, SIN_DATOS)).isEqualTo(primera);
		assertThat(guardados).hasSize(1);
		assertThat(servicio.versiones(admin, competencia)).containsExactly(primera);
		byte[] archivado = guardados.values().iterator().next().clone();
		assertThat(servicio.descargar(admin, competencia, 1, SIN_DATOS).bytes()).isEqualTo(archivado);
		LibroVerificado.comprobar(archivado, TipoCompetencia.NACIONAL, 3);
		// Un objeto alterado no se entrega.
		guardados.values().iterator().next()[10] ^= 1;
		assertThatThrownBy(() -> servicio.descargar(admin, competencia, 1, SIN_DATOS))
				.isInstanceOf(ExcepcionNegocio.class);
		var ajena = new UsuarioAutenticado(admin.id(), UUID.randomUUID(), null, Rol.ADMIN);
		assertThatThrownBy(() -> servicio.descargar(ajena, competencia, 1, SIN_DATOS))
				.isInstanceOfSatisfying(ExcepcionNegocio.class,
						x -> assertThat(x.getCodigo()).isEqualTo("VERSION_NO_ENCONTRADA"));
		// El runtime no puede reescribir ni borrar el historial.
		assertThatThrownBy(() -> jdbc.sql("UPDATE gestion_patin.lista_version SET numero = 9").update());
		assertThatThrownBy(() -> jdbc.sql("DELETE FROM gestion_patin.lista_version").update());
		// Ni siquiera el dueño de la tabla.
		assertThatThrownBy(() -> owner.sql("UPDATE gestion_patin.lista_version SET numero = 9").update())
				.hasStackTraceContaining("inmutables");
		assertThat(owner.sql("""
				SELECT count(*) FROM gestion_patin.auditoria WHERE accion LIKE 'LISTA_%' AND accion <> 'LISTA_CATEGORIA_AJUSTADA'
				  AND recurso_id = :id
				""").param("id", competencia).query(Integer.class).single()).isGreaterThanOrEqualTo(3);
		return servicio;
	}

}
