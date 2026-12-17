package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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
import com.banfieldpatin.backend.documentos.almacen.FalloAlmacenDocumentos;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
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

	public static final String TIPO_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
	private static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");

	/** Archivo entregable. El nombre no lleva datos personales. */
	public record Archivo(String nombre, byte[] bytes) {
	}

	private final JdbcClient jdbc;
	private final ListaBuenaFeService listas;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final ObjectProvider<AlmacenDocumentos> almacenes;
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
		this.almacenes = almacenes;
		this.reloj = reloj;
		this.transaccion = new TransactionTemplate(transacciones);
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	/** Archivo para revisar: no confirma ni guarda nada, pero queda auditado antes de entregarse. */
	public Archivo borrador(UsuarioAutenticado admin, UUID competencia, DatosSolicitud solicitud) {
		VistaPreviaLista lista = completa(admin, competencia);
		byte[] bytes = generar(lista);
		transaccion.executeWithoutResult(t -> auditar(admin, competencia, AccionAuditoria.LISTA_GENERADA,
				lista.revision(), lista.participantes().size(), null, solicitud));
		return new Archivo("lista-buena-fe-" + lista.formato().name().toLowerCase() + "-borrador.xlsx", bytes);
	}

	public VersionLista confirmar(UsuarioAutenticado admin, UUID competencia, String revision,
			DatosSolicitud solicitud) {
		exigirEscritura(admin, propiedades);
		VistaPreviaLista lista = completa(admin, competencia);
		if (!lista.revision().equals(revision)) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
		// Repetir la confirmación de la última revisión devuelve esa misma versión.
		Optional<VersionLista> ultima = ultima(admin.escuelaId(), competencia);
		if (ultima.isPresent() && ultima.get().revision().equals(revision)) {
			return ultima.get();
		}
		byte[] bytes = generar(lista);
		String huella = sha256(bytes);
		AlmacenDocumentos almacen = almacen();
		DestinoPreparado destino;
		try {
			destino = almacen.prepararDestino();
			almacen.crear(destino, new ByteArrayInputStream(bytes), bytes.length, TIPO_XLSX);
			if (!huella.equals(sha256(almacen.leer(destino, bytes.length).contenido()))) {
				throw noDisponible();
			}
		}
		catch (FalloAlmacenDocumentos fallo) {
			throw noDisponible();
		}
		String plantilla = PlantillaAnual.para(lista.temporada(), lista.formato()).huella;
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
					.param("participantes", lista.participantes().size()).param("plantilla", plantilla)
					.param("bucket", destino.bucketInterno()).param("objeto", destino.objetoIdInterno())
					.param("tamanio", bytes.length).param("sha", huella).param("actor", admin.id()).update();
			auditar(admin, competencia, AccionAuditoria.LISTA_VERSION_CONFIRMADA, revision, lista.participantes().size(),
					numero, solicitud);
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
		byte[] bytes;
		try {
			bytes = almacen().leer(DestinoPreparado.desdeRegistro(r.bucket(), r.objeto()), r.tamanio()).contenido();
		}
		catch (FalloAlmacenDocumentos fallo) {
			throw noDisponible();
		}
		if (bytes.length != r.tamanio() || !sha256(bytes).equals(r.sha())) {
			throw noDisponible();
		}
		transaccion.executeWithoutResult(t -> auditar(admin, competencia, AccionAuditoria.LISTA_VERSION_DESCARGADA,
				r.revision(), r.participantes(), numero, solicitud));
		return new Archivo("lista-buena-fe-v" + numero + ".xlsx", bytes);
	}

	private VistaPreviaLista completa(UsuarioAutenticado admin, UUID competencia) {
		VistaPreviaLista lista = listas.vistaPrevia(admin, competencia);
		if (!lista.exportable()) {
			throw new ExcepcionNegocio(HttpStatus.CONFLICT, "LISTA_INCOMPLETA",
					"Faltan datos: revisá la vista previa.");
		}
		return lista;
	}

	private byte[] generar(VistaPreviaLista lista) {
		try {
			return ListaExcel.escribir(lista, LocalDate.now(reloj.withZone(ARGENTINA)));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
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
			int participantes, Integer version, DatosSolicitud solicitud) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("revision", revision);
		detalle.put("participantes", participantes);
		if (version != null) {
			detalle.put("version", version);
		}
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, "LISTA_BUENA_FE", competencia,
				detalle, solicitud));
	}

	private AlmacenDocumentos almacen() {
		AlmacenDocumentos almacen = almacenes.getIfAvailable();
		if (almacen == null) {
			throw noDisponible();
		}
		return almacen;
	}

	private static ExcepcionNegocio noDisponible() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "ALMACEN_NO_DISPONIBLE",
				"El archivo de listas no está disponible.");
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
