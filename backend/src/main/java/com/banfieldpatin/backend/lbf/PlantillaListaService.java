package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.lbf.PlantillasGuardadas.CLAVE;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.documentos.carga.CargaDocumentalService;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.lbf.PlantillasGuardadas.Registro;
import com.banfieldpatin.backend.lbf.PlantillasGuardadas.Vigencia;
import com.banfieldpatin.backend.lbf.dto.PlantillaDisponible;
import com.banfieldpatin.backend.lbf.dto.AvisoPlantilla;
import com.banfieldpatin.backend.lbf.dto.EventoPlantilla;
import com.banfieldpatin.backend.lbf.dto.PlantillaEnUso;
import com.banfieldpatin.backend.lbf.dto.PlantillaRespuesta;
import com.banfieldpatin.backend.lbf.dto.PlantillasPorTipo;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;

import tools.jackson.databind.json.JsonMapper;

/**
 * Plantillas oficiales de la lista (U10-BIS B2), por escuela, temporada y tipo de competencia.
 *
 * <ul>
 * <li><b>Solo ADMIN y con la bandera encendida</b>, también para leer. La escuela sale siempre de la sesión: una temporada o plantilla de
 * otra escuela es el mismo 404 que una inexistente.</li>
 * <li><b>Carga:</b> antivirus y {@link ValidadorPlantilla} antes de guardar nada. Volver a cargar el mismo archivo devuelve la revisión que
 * ya existe.</li>
 * <li><b>Historial:</b> V46 solo admite agregar. La vigente es la del último evento de activación o retiro.</li>
 * <li><b>Concurrencia:</b> las escrituras se ordenan con la fila de la temporada bloqueada, y activar o retirar exige la versión que ADMIN
 * observó. El archivo se transfiere fuera de la transacción: si el registro falla queda un objeto sin referencia, nunca una revisión a
 * medias.</li>
 * <li><b>Auditoría:</b> temporada, tipo, revisión y motivos de rechazo; nunca el nombre del archivo ni su contenido.</li>
 * </ul>
 */
@Service
@EnableConfigurationProperties(PlantillasPropiedades.class)
public class PlantillaListaService {

	private static final Logger LOG = LoggerFactory.getLogger(PlantillaListaService.class);
	private static final String COLUMNAS = """
			SELECT p.id, p.temporada_id, p.tipo, p.revision, p.tamanio_bytes, p.sha256, p.creado_en, p.mapa::text, p.avisos::text,
			       EXISTS (SELECT 1 FROM gestion_patin.lista_plantilla_evento e WHERE e.plantilla_id = p.id AND e.evento = 'PROBADA')
			FROM gestion_patin.lista_plantilla p
			""";

	/** {@code repetida}: el archivo ya estaba cargado. */
	public record Carga(PlantillaRespuesta plantilla, boolean repetida) {
	}

	/** Archivo entregable. El nombre lo arma el sistema. */
	public record Archivo(String nombre, byte[] bytes) {
	}

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final PlantillasPropiedades propiedades;
	private final CompetenciasPropiedades competencias;
	private final ObjectProvider<CargaDocumentalService> cargas;
	private final ArchivosPrivados archivos;
	private final PlantillasGuardadas guardadas;
	private final JsonMapper json;
	private final TransactionTemplate transaccion;
	private final LockTimeoutTransaccion lockTimeout;

	public PlantillaListaService(JdbcClient jdbc, AuditoriaService auditoria, PlantillasPropiedades propiedades, CompetenciasPropiedades competencias,
			ObjectProvider<CargaDocumentalService> cargas, ObjectProvider<AlmacenDocumentos> almacenes, JsonMapper json,
			PlatformTransactionManager transacciones) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.competencias = competencias;
		this.cargas = cargas;
		this.archivos = new ArchivosPrivados(almacenes);
		this.guardadas = new PlantillasGuardadas(jdbc, json);
		this.json = json;
		this.transaccion = new TransactionTemplate(transacciones);
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	public List<PlantillasPorTipo> listar(UsuarioAutenticado admin, UUID temporada) {
		exigir(admin);
		int anio = exigirTemporada(admin.escuelaId(), temporada, "");
		return Arrays.stream(TipoCompetencia.values()).map(tipo -> porTipo(admin.escuelaId(), temporada, anio, tipo)).toList();
	}

	/** En qué temporadas hay plantillas guardadas y de qué tipo, con una sola lectura. */
	public List<PlantillaDisponible> disponibles(UsuarioAutenticado admin) {
		exigir(admin);
		return jdbc.sql("SELECT DISTINCT temporada_id, tipo FROM gestion_patin.lista_plantilla WHERE escuela_id = :escuela")
				.param("escuela", admin.escuelaId())
				.query((rs, n) -> new PlantillaDisponible(rs.getObject(1, UUID.class), TipoCompetencia.valueOf(rs.getString(2)))).list();
	}

	public Carga cargar(UsuarioAutenticado admin, UUID temporada, TipoCompetencia tipo, byte[] contenido, DatosSolicitud solicitud) {
		exigir(admin);
		UUID escuela = admin.escuelaId();
		exigirTemporada(escuela, temporada, "");
		RevisionPlantilla revision = procesamiento().trasEscanear(contenido, () -> ValidadorPlantilla.revisar(contenido, tipo));
		if (!revision.admitida()) {
			var motivos = revision.rechazos().stream().map(h -> h.motivo().name()).distinct().toList();
			transaccion.executeWithoutResult(t -> auditar(admin, AccionAuditoria.LISTA_PLANTILLA_RECHAZADA, null, temporada, tipo,
					Map.of("motivos", motivos), solicitud));
			throw new ExcepcionNegocio(HttpStatus.UNPROCESSABLE_ENTITY, "PLANTILLA_RECHAZADA", "El archivo no sirve como plantilla.",
					revision.rechazos().stream().map(h -> new DetalleError(h.motivo().name(), h.mensaje())).toList());
		}
		String huella = ArchivosPrivados.sha256(contenido);
		var existente = conHuella(escuela, temporada, tipo, huella);
		if (existente.isPresent()) {
			return new Carga(existente.get(), true);
		}
		DestinoPreparado destino = archivos.guardar(contenido);
		return transaccion.execute(t -> {
			bloquear(escuela, temporada);
			var otra = conHuella(escuela, temporada, tipo, huella);
			if (otra.isPresent()) {
				return new Carga(otra.get(), true);
			}
			UUID id = UUID.randomUUID();
			int numero = jdbc.sql("SELECT coalesce(max(p.revision), 0) + 1 FROM gestion_patin.lista_plantilla p" + CLAVE)
					.param("escuela", escuela).param("temporada", temporada).param("tipo", tipo.name()).query(Integer.class).single();
			jdbc.sql("""
					INSERT INTO gestion_patin.lista_plantilla (id, escuela_id, temporada_id, tipo, revision, storage_bucket, objeto_id,
					    tamanio_bytes, sha256, mapa, avisos, creado_por)
					VALUES (:id, :escuela, :temporada, :tipo, :revision, :bucket, :objeto, :tamanio, :sha, CAST(:mapa AS jsonb),
					    CAST(:avisos AS jsonb), :actor)
					""").param("id", id).param("escuela", escuela).param("temporada", temporada).param("tipo", tipo.name())
					.param("revision", numero).param("bucket", destino.bucketInterno()).param("objeto", destino.objetoIdInterno())
					.param("tamanio", contenido.length).param("sha", huella).param("mapa", json.writeValueAsString(revision.mapa()))
					.param("avisos", json.writeValueAsString(revision.avisos().stream().map(a -> new AvisoPlantilla(a.motivo().name(), a.mensaje(), a.detalle())).toList()))
					.param("actor", admin.id()).update();
			auditar(admin, AccionAuditoria.LISTA_PLANTILLA_CARGADA, id, temporada, tipo, Map.of("revision", numero), solicitud);
			return new Carga(conHuella(escuela, temporada, tipo, huella).orElseThrow(), false);
		});
	}

	public Archivo original(UsuarioAutenticado admin, UUID id, DatosSolicitud solicitud) {
		exigir(admin);
		Registro r = registro(admin.escuelaId(), id);
		byte[] bytes = PlantillasGuardadas.leer(archivos, r);
		transaccion.executeWithoutResult(t -> auditar(admin, AccionAuditoria.LISTA_PLANTILLA_DESCARGADA, r, Map.of(), solicitud));
		return new Archivo(nombre(r, ""), bytes);
	}

	/** Entrega una lista inventada y deja constancia: sin esto la revisión no se puede activar. */
	public Archivo probar(UsuarioAutenticado admin, UUID id, DatosSolicitud solicitud) {
		exigir(admin);
		Registro r = registro(admin.escuelaId(), id);
		byte[] original = PlantillasGuardadas.leer(archivos, r);
		byte[] prueba;
		try {
			prueba = procesamiento().conCupo(() -> PruebaPlantilla.generar(original, r.mapa(), r.tipo()));
		}
		catch (PlantillaNoCompatibleException | IllegalArgumentException e) {
			// Se validó al cargarla: solo puede pasar si después cambiaron las reglas del sistema. El mensaje podría citar una celda.
			LOG.warn("La plantilla {} ya no se puede completar: {}", r.id(), e.getClass().getSimpleName());
			throw conflicto("PLANTILLA_NO_COMPATIBLE", "El sistema ya no puede completar esta plantilla. Hay que cargar una nueva.");
		}
		transaccion.executeWithoutResult(t -> {
			registrar(admin, r, "PROBADA", null);
			auditar(admin, AccionAuditoria.LISTA_PLANTILLA_PROBADA, r, Map.of(), solicitud);
		});
		return new Archivo(nombre(r, "-prueba"), prueba);
	}

	public PlantillasPorTipo activar(UsuarioAutenticado admin, UUID id, long versionEsperada, DatosSolicitud solicitud) {
		return cambiarVigencia(admin, id, versionEsperada, true, solicitud);
	}

	public PlantillasPorTipo retirar(UsuarioAutenticado admin, UUID id, long versionEsperada, DatosSolicitud solicitud) {
		return cambiarVigencia(admin, id, versionEsperada, false, solicitud);
	}

	private PlantillasPorTipo cambiarVigencia(UsuarioAutenticado admin, UUID id, long versionEsperada, boolean activar, DatosSolicitud solicitud) {
		exigir(admin);
		UUID escuela = admin.escuelaId();
		Registro r = registro(escuela, id);
		return transaccion.execute(t -> {
			int anio = bloquear(escuela, r.temporada());
			Vigencia actual = guardadas.vigencia(escuela, r.temporada(), r.tipo());
			if (actual.version() != versionEsperada) {
				throw FamiliaAdminService.edicionDesactualizada();
			}
			boolean vigente = id.equals(actual.plantilla());
			if (activar && vigente) {
				return porTipo(escuela, r.temporada(), anio, r.tipo());
			}
			if (!activar && !vigente) {
				throw conflicto("PLANTILLA_NO_VIGENTE", "Esa plantilla no es la vigente.");
			}
			if (activar && !probada(id)) {
				throw conflicto("PLANTILLA_SIN_PRUEBA", "Antes de activar esta plantilla hay que descargar su prueba.");
			}
			registrar(admin, r, activar ? "ACTIVADA" : "RETIRADA", actual.version() + 1);
			auditar(admin, activar ? AccionAuditoria.LISTA_PLANTILLA_ACTIVADA : AccionAuditoria.LISTA_PLANTILLA_RETIRADA, r,
					Map.of("vigencia", actual.version() + 1), solicitud);
			return porTipo(escuela, r.temporada(), anio, r.tipo());
		});
	}

	private void registrar(UsuarioAutenticado admin, Registro r, String evento, Long vigencia) {
		jdbc.sql("""
				INSERT INTO gestion_patin.lista_plantilla_evento (escuela_id, temporada_id, tipo, plantilla_id, evento, vigencia, creado_por)
				VALUES (:escuela, :temporada, :tipo, :plantilla, :evento, CAST(:vigencia AS integer), :actor)
				""").param("escuela", admin.escuelaId()).param("temporada", r.temporada()).param("tipo", r.tipo().name())
				.param("plantilla", r.id()).param("evento", evento).param("vigencia", vigencia).param("actor", admin.id()).update();
	}

	/** Ordena las escrituras de la temporada. Va primero en la transacción. */
	private int bloquear(UUID escuela, UUID temporada) {
		lockTimeout.aplicar(competencias.lockTimeout());
		return exigirTemporada(escuela, temporada, " FOR NO KEY UPDATE");
	}

	/** Devuelve su año. */
	private int exigirTemporada(UUID escuela, UUID temporada, String bloqueo) {
		return jdbc.sql("SELECT anio FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela" + bloqueo).param("id", temporada)
				.param("escuela", escuela).query(Integer.class).optional().orElseThrow(TemporadaAdminService::temporadaNoEncontrada);
	}

	private boolean probada(UUID plantilla) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.lista_plantilla_evento WHERE plantilla_id = :id AND evento = 'PROBADA')
				""").param("id", plantilla).query(Boolean.class).single();
	}

	private PlantillasPorTipo porTipo(UUID escuela, UUID temporada, int anio, TipoCompetencia tipo) {
		Vigencia vigencia = guardadas.vigencia(escuela, temporada, tipo);
		return new PlantillasPorTipo(tipo, Long.toString(vigencia.version()),
				consulta(escuela, temporada, tipo, vigencia, "ORDER BY p.revision DESC", null),
				vigencia.plantilla() != null ? PlantillaEnUso.CARGADA
						: SelectorPlantilla.usaLaCopia(vigencia.version(), anio) ? PlantillaEnUso.SISTEMA : PlantillaEnUso.NINGUNA,
				historial(escuela, temporada, tipo));
	}

	private List<EventoPlantilla> historial(UUID escuela, UUID temporada, TipoCompetencia tipo) {
		return jdbc.sql("""
				SELECT e.evento, p.revision, e.creado_en
				FROM gestion_patin.lista_plantilla p JOIN gestion_patin.lista_plantilla_evento e ON e.plantilla_id = p.id
				""" + CLAVE + "AND e.vigencia IS NOT NULL ORDER BY e.vigencia DESC").param("escuela", escuela).param("temporada", temporada)
				.param("tipo", tipo.name()).query((rs, n) -> new EventoPlantilla(EventoPlantilla.Tipo.valueOf(rs.getString(1)), rs.getInt(2),
						rs.getObject(3, OffsetDateTime.class))).list();
	}

	private Optional<PlantillaRespuesta> conHuella(UUID escuela, UUID temporada, TipoCompetencia tipo, String huella) {
		return consulta(escuela, temporada, tipo, guardadas.vigencia(escuela, temporada, tipo), "AND p.sha256 = :sha", huella).stream().findFirst();
	}

	private List<PlantillaRespuesta> consulta(UUID escuela, UUID temporada, TipoCompetencia tipo, Vigencia vigencia, String resto, String huella) {
		var consulta = jdbc.sql(COLUMNAS + CLAVE + resto).param("escuela", escuela).param("temporada", temporada).param("tipo", tipo.name());
		return (huella == null ? consulta : consulta.param("sha", huella)).query((rs, n) -> {
			UUID id = rs.getObject(1, UUID.class);
			return new PlantillaRespuesta(id, rs.getObject(2, UUID.class), TipoCompetencia.valueOf(rs.getString(3)), rs.getInt(4), rs.getLong(5),
					rs.getString(6), rs.getObject(7, OffsetDateTime.class), rs.getBoolean(10), id.equals(vigencia.plantilla()), guardadas.mapa(rs.getString(8)),
					List.of(json.readValue(rs.getString(9), AvisoPlantilla[].class)));
		}).list();
	}

	private Registro registro(UUID escuela, UUID id) {
		return guardadas.registro(escuela, id)
				.orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "PLANTILLA_NO_ENCONTRADA", "La plantilla no existe."));
	}

	private CargaDocumentalService procesamiento() {
		var carga = cargas.getIfAvailable();
		if (carga == null) {
			throw ArchivosPrivados.noDisponible();
		}
		return carga;
	}

	private static String nombre(Registro r, String sufijo) {
		return "plantilla-" + r.tipo().name().toLowerCase(java.util.Locale.ROOT) + "-r" + r.revision() + sufijo + ".xlsx";
	}

	private void exigir(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "PLANTILLAS_DESHABILITADAS", "Las plantillas no están habilitadas.");
		}
	}

	private static ExcepcionNegocio conflicto(String codigo, String mensaje) {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, codigo, mensaje);
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria accion, Registro r, Map<String, Object> resto, DatosSolicitud solicitud) {
		Map<String, Object> detalle = new LinkedHashMap<>(resto);
		detalle.put("revision", r.revision());
		auditar(admin, accion, r.id(), r.temporada(), r.tipo(), detalle, solicitud);
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria accion, UUID plantilla, UUID temporada, TipoCompetencia tipo,
			Map<String, Object> resto, DatosSolicitud solicitud) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("temporadaId", temporada);
		detalle.put("tipo", tipo);
		detalle.putAll(resto);
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, "LISTA_PLANTILLA", plantilla, detalle, solicitud));
	}
}
