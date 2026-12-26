package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.documentos.almacen.AlmacenDocumentos;
import com.banfieldpatin.backend.documentos.almacen.DestinoPreparado;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.lbf.ListaBuenaFeService.Preparada;
import com.banfieldpatin.backend.lbf.dto.VersionLista;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Archivo Excel de la lista (F7-6): borrador para preparar y versiones definitivas inmutables. La generación y las
 * transferencias ocurren fuera de toda transacción; el número de versión se asigna con la competencia bloqueada. Si el
 * registro falla después de subir el archivo queda un objeto sin referencia, nunca una versión a medias.
 */
@Service
public class ListaVersionService {

	private static final Logger LOG = LoggerFactory.getLogger(ListaVersionService.class);
	public static final String TIPO_XLSX = ArchivosPrivados.TIPO_XLSX;
	private static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");

	/** Archivo entregable. El nombre no lleva datos personales. */
	public record Archivo(String nombre, byte[] bytes) {
	}

	private final JdbcClient jdbc;
	private final ListaBuenaFeService listas;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final ArchivosPrivados archivos;
	private final Clock reloj;
	private final TransactionTemplate transaccion;
	private final LockTimeoutTransaccion lockTimeout;

	public ListaVersionService(JdbcClient jdbc, ListaBuenaFeService listas, AuditoriaService auditoria,
			CompetenciasPropiedades propiedades, ObjectProvider<AlmacenDocumentos> almacenes, Clock reloj,
			PlatformTransactionManager transacciones) {
		this.jdbc = jdbc;
		this.listas = listas;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.archivos = new ArchivosPrivados(almacenes);
		this.reloj = reloj;
		this.transaccion = new TransactionTemplate(transacciones);
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	/** Archivo para revisar: no confirma ni guarda nada, pero queda auditado antes de entregarse. */
	public Archivo borrador(UsuarioAutenticado admin, UUID competencia, DatosSolicitud solicitud) {
		Preparada preparada = completa(admin, competencia);
		VistaPreviaLista lista = preparada.lista();
		byte[] bytes = generar(preparada);
		transaccion.executeWithoutResult(t -> auditar(admin, competencia, AccionAuditoria.LISTA_GENERADA,
				lista.revision(), lista.participantes().size(), null, preparada.plantilla().guardada(), solicitud));
		return new Archivo("lista-buena-fe-" + lista.formato().name().toLowerCase() + "-borrador.xlsx", bytes);
	}

	public VersionLista confirmar(UsuarioAutenticado admin, UUID competencia, String revision,
			DatosSolicitud solicitud) {
		exigirEscritura(admin, propiedades);
		Preparada preparada = completa(admin, competencia);
		VistaPreviaLista lista = preparada.lista();
		if (!lista.revision().equals(revision)) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		// Repetir la confirmación de la última revisión devuelve esa misma versión.
		Optional<VersionLista> ultima = ultima(admin.escuelaId(), competencia);
		if (ultima.isPresent() && ultima.get().revision().equals(revision)) {
			return ultima.get();
		}
		byte[] bytes = generar(preparada);
		String huella = ArchivosPrivados.sha256(bytes);
		DestinoPreparado destino = archivos.guardar(bytes);
		return transaccion.execute(t -> {
			lockTimeout.aplicar(propiedades.lockTimeout());
			bloquear(jdbc, admin.escuelaId(), competencia);
			if (!listas.vistaPrevia(admin, competencia).revision().equals(revision)) {
				throw FamiliaAdminService.edicionDesactualizada();
			}
			var vigente = ultima(admin.escuelaId(), competencia);
			if (vigente.isPresent() && vigente.get().revision().equals(revision)) {
				return vigente.get();
			}
			int numero = vigente.map(VersionLista::numero).orElse(0) + 1;
			jdbc.sql("""
					INSERT INTO gestion_patin.lista_version (id, escuela_id, competencia_id, numero, revision,
					    participantes, plantilla_sha256, storage_bucket, objeto_id, tamanio_bytes, sha256, confirmada_por)
					VALUES (:id, :escuela, :competencia, :numero, :revision, :participantes, :plantilla, :bucket,
					    :objeto, :tamanio, :sha, :actor)
					""").param("id", UUID.randomUUID()).param("escuela", admin.escuelaId())
					.param("competencia", competencia).param("numero", numero).param("revision", revision)
					.param("participantes", lista.participantes().size()).param("plantilla", preparada.plantilla().huella())
					.param("bucket", destino.bucketInterno()).param("objeto", destino.objetoIdInterno())
					.param("tamanio", bytes.length).param("sha", huella).param("actor", admin.id()).update();
			auditar(admin, competencia, AccionAuditoria.LISTA_VERSION_CONFIRMADA, revision, lista.participantes().size(),
					numero, preparada.plantilla().guardada(), solicitud);
			return ultima(admin.escuelaId(), competencia).orElseThrow();
		});
	}

	public List<VersionLista> versiones(UsuarioAutenticado admin, UUID competencia) {
		exigirAdmin(admin);
		exigirCompetencia(admin.escuelaId(), competencia);
		return consulta(admin.escuelaId(), competencia, "ORDER BY numero DESC");
	}

	/** Entrega los bytes exactos que se confirmaron, o nada si no coinciden con su huella. */
	public Archivo descargar(UsuarioAutenticado admin, UUID competencia, int numero, DatosSolicitud solicitud) {
		exigirAdmin(admin);
		record Registro(String bucket, UUID objeto, long tamanio, String sha, String revision, int participantes) {
		}
		Registro r = jdbc.sql("""
				SELECT storage_bucket, objeto_id, tamanio_bytes, sha256, revision, participantes
				FROM gestion_patin.lista_version
				WHERE escuela_id = :escuela AND competencia_id = :competencia AND numero = :numero
				""").param("escuela", admin.escuelaId()).param("competencia", competencia).param("numero", numero)
				.query((rs, n) -> new Registro(rs.getString(1), rs.getObject(2, UUID.class), rs.getLong(3),
						rs.getString(4), rs.getString(5), rs.getInt(6)))
				.optional().orElseThrow(() -> new ExcepcionNegocio(HttpStatus.NOT_FOUND, "VERSION_NO_ENCONTRADA",
						"La versión no existe."));
		byte[] bytes = archivos.leer(r.bucket(), r.objeto(), r.tamanio(), r.sha());
		transaccion.executeWithoutResult(t -> auditar(admin, competencia, AccionAuditoria.LISTA_VERSION_DESCARGADA,
				r.revision(), r.participantes(), numero, null, solicitud));
		return new Archivo("lista-buena-fe-v" + numero + ".xlsx", bytes);
	}

	private Preparada completa(UsuarioAutenticado admin, UUID competencia) {
		Preparada preparada = listas.preparar(admin, competencia);
		if (!preparada.lista().exportable()) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "LISTA_INCOMPLETA",
					"Faltan datos: revisá la vista previa.");
		}
		return preparada;
	}

	private byte[] generar(Preparada preparada) {
		LocalDate emision = LocalDate.now(reloj.withZone(ARGENTINA));
		var guardada = preparada.plantilla().guardada();
		if (guardada != null) {
			return generar(guardada, preparada.lista(), emision);
		}
		try {
			return ListaExcel.escribir(preparada.lista(), emision);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Si la plantilla vigente no se puede usar, no se entrega nada: nunca se cambia por otra. */
	private byte[] generar(PlantillasGuardadas.Registro plantilla, VistaPreviaLista lista, LocalDate emision) {
		byte[] original = PlantillasGuardadas.leer(archivos, plantilla);
		try {
			return ListaExcel.escribir(original, plantilla.mapa(), lista, emision);
		}
		catch (PlantillaNoCompatibleException | IllegalArgumentException e) {
			// Sin el mensaje: podría citar una celda.
			LOG.warn("La lista no se puede escribir en la plantilla {}: {}", plantilla.id(), e.getClass().getSimpleName());
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "PLANTILLA_NO_COMPATIBLE", "El sistema no puede completar la plantilla vigente.");
		}
	}

	private Optional<VersionLista> ultima(UUID escuela, UUID competencia) {
		return consulta(escuela, competencia, "ORDER BY numero DESC LIMIT 1").stream().findFirst();
	}

	private List<VersionLista> consulta(UUID escuela, UUID competencia, String orden) {
		return jdbc.sql("""
				SELECT numero, revision, participantes, confirmada_en FROM gestion_patin.lista_version
				WHERE escuela_id = :escuela AND competencia_id = :competencia
				""" + orden).param("escuela", escuela).param("competencia", competencia)
				.query((rs, n) -> new VersionLista(rs.getInt(1), rs.getString(2), rs.getInt(3),
						rs.getObject(4, OffsetDateTime.class)))
				.list();
	}

	private void exigirCompetencia(UUID escuela, UUID competencia) {
		if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.competencia WHERE escuela_id = :e AND id = :id)")
				.param("e", escuela).param("id", competencia).query(Boolean.class).single()) {
			throw com.banfieldpatin.backend.competencias.CompetenciaAdminService.noEncontrada();
		}
	}

	private void auditar(UsuarioAutenticado admin, UUID competencia, AccionAuditoria accion, String revision,
			int participantes, Integer version, PlantillasGuardadas.Registro plantilla, DatosSolicitud solicitud) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("revision", revision);
		detalle.put("participantes", participantes);
		if (version != null) {
			detalle.put("version", version);
		}
		if (plantilla != null) {
			detalle.put("plantillaId", plantilla.id());
			detalle.put("plantillaRevision", plantilla.revision());
		}
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, "LISTA_BUENA_FE", competencia,
				detalle, solicitud));
	}
}
