package com.banfieldpatin.backend.lbf;

import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.bloquear;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirAdmin;
import static com.banfieldpatin.backend.competencias.CompetenciaAdminService.exigirEscritura;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.CompetenciaAdminService;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.competencias.EstadoCompetencia;
import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.DatosListaRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta.Origen;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Datos propios de la lista de buena fe (F7-2): encabezado y responsables.
 *
 * <ul>
 * <li>Solo ADMIN; la escuela sale de la sesión. Las escrituras comparten la bandera de competencias.</li>
 * <li>El predeterminado del club vale para todas las competencias sin reemplazo propio.</li>
 * <li>Una competencia {@code CANCELADA} no admite cambios. CAS por {@code versionEsperada}; 0 es un alta.</li>
 * <li>Auditoría: función, alcance e ids; nunca nombres ni documentos.</li>
 * </ul>
 */
@Service
public class DatosListaAdminService {

	private static final String RESPONSABLES = """
			SELECT competencia_id, funcion, apellido, nombre, dni, fecha_nacimiento, version
			FROM gestion_patin.lista_responsable
			WHERE escuela_id = :escuela AND (competencia_id IS NULL OR competencia_id = CAST(:competencia AS uuid))
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final CompetenciasPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public DatosListaAdminService(JdbcClient jdbc, AuditoriaService auditoria, CompetenciasPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	@Transactional(readOnly = true)
	public List<ResponsableRespuesta> predeterminados(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		return vigentes(admin.escuelaId(), null);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public DatosListaRespuesta datos(UsuarioAutenticado admin, UUID competencia) {
		exigirAdmin(admin);
		exigirCompetencia(admin.escuelaId(), competencia);
		return leer(admin.escuelaId(), competencia);
	}

	@Transactional
	public DatosListaRespuesta guardarCabecera(UsuarioAutenticado admin, UUID competencia, CabeceraListaSolicitud pedido,
			DatosSolicitud datos) {
		UUID escuela = prepararCompetencia(admin, competencia);
		int filas = pedido.versionEsperada() == 0
				? jdbc.sql("""
						INSERT INTO gestion_patin.lista_cabecera (competencia_id, escuela_id, organizador, categoria_encabezado,
						    actualizado_por)
						VALUES (:competencia, :escuela, :organizador, :categoria, :actor)
						ON CONFLICT DO NOTHING
						""").param("competencia", competencia).param("escuela", escuela)
						.param("organizador", pedido.organizador()).param("categoria", pedido.categoriaEncabezado())
						.param("actor", admin.id()).update()
				: jdbc.sql("""
						UPDATE gestion_patin.lista_cabecera
						SET organizador = :organizador, categoria_encabezado = :categoria, version = version + 1,
						    actualizado_por = :actor, actualizado_en = now()
						WHERE escuela_id = :escuela AND competencia_id = :competencia AND version = :version
						""").param("competencia", competencia).param("escuela", escuela)
						.param("organizador", pedido.organizador()).param("categoria", pedido.categoriaEncabezado())
						.param("actor", admin.id()).param("version", pedido.versionEsperada()).update();
		exigirEscrito(filas);
		auditar(admin, AccionAuditoria.LISTA_CABECERA_CONFIGURADA, competencia, Map.of(), datos);
		return leer(escuela, competencia);
	}

	@Transactional
	public List<ResponsableRespuesta> guardarPredeterminado(UsuarioAutenticado admin, FuncionResponsable funcion,
			ResponsableSolicitud pedido, DatosSolicitud datos) {
		exigirEscritura(admin, propiedades);
		lockTimeout.aplicar(propiedades.lockTimeout());
		guardar(admin, null, funcion, pedido);
		auditar(admin, AccionAuditoria.LISTA_RESPONSABLE_CONFIGURADO, admin.escuelaId(),
				Map.of("funcion", funcion.name(), "alcance", Origen.CLUB.name()), datos);
		return vigentes(admin.escuelaId(), null);
	}

	@Transactional
	public DatosListaRespuesta guardarReemplazo(UsuarioAutenticado admin, UUID competencia, FuncionResponsable funcion,
			ResponsableSolicitud pedido, DatosSolicitud datos) {
		UUID escuela = prepararCompetencia(admin, competencia);
		guardar(admin, competencia, funcion, pedido);
		auditar(admin, AccionAuditoria.LISTA_RESPONSABLE_CONFIGURADO, competencia,
				Map.of("funcion", funcion.name(), "alcance", Origen.COMPETENCIA.name()), datos);
		return leer(escuela, competencia);
	}

	/** Vuelve al predeterminado del club. */
	@Transactional
	public DatosListaRespuesta quitarReemplazo(UsuarioAutenticado admin, UUID competencia, FuncionResponsable funcion,
			long versionEsperada, DatosSolicitud datos) {
		UUID escuela = prepararCompetencia(admin, competencia);
		exigirEscrito(jdbc.sql("""
				DELETE FROM gestion_patin.lista_responsable
				WHERE escuela_id = :escuela AND competencia_id = :competencia AND funcion = :funcion AND version = :version
				""").param("escuela", escuela).param("competencia", competencia).param("funcion", funcion.name())
				.param("version", versionEsperada).update());
		auditar(admin, AccionAuditoria.LISTA_RESPONSABLE_QUITADO, competencia, Map.of("funcion", funcion.name()), datos);
		return leer(escuela, competencia);
	}

	private UUID prepararCompetencia(UsuarioAutenticado admin, UUID competencia) {
		exigirEscritura(admin, propiedades);
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		var actual = bloquear(jdbc, escuela, competencia);
		if (actual.estado() == EstadoCompetencia.CANCELADA) {
			throw CompetenciaAdminService.noEditable(actual.estado());
		}
		return escuela;
	}

	private void guardar(UsuarioAutenticado admin, UUID competencia, FuncionResponsable funcion,
			ResponsableSolicitud pedido) {
		String sql = pedido.versionEsperada() == 0 ? """
				INSERT INTO gestion_patin.lista_responsable (escuela_id, competencia_id, funcion, apellido, nombre, dni,
				    fecha_nacimiento, actualizado_por)
				VALUES (:escuela, CAST(:competencia AS uuid), :funcion, :apellido, :nombre, :dni,
				    CAST(:nacimiento AS date), :actor)
				ON CONFLICT DO NOTHING
				""" : """
				UPDATE gestion_patin.lista_responsable
				SET apellido = :apellido, nombre = :nombre, dni = :dni, fecha_nacimiento = CAST(:nacimiento AS date),
				    version = nextval('gestion_patin.lista_responsable_version_seq'), actualizado_por = :actor,
				    actualizado_en = now()
				WHERE escuela_id = :escuela AND competencia_id IS NOT DISTINCT FROM CAST(:competencia AS uuid)
				  AND funcion = :funcion AND version = :version
				""";
		var consulta = jdbc.sql(sql).param("escuela", admin.escuelaId()).param("competencia", competencia)
				.param("funcion", funcion.name()).param("apellido", pedido.apellido()).param("nombre", pedido.nombre())
				.param("dni", pedido.dniNormalizado()).param("nacimiento", pedido.fechaNacimiento())
				.param("actor", admin.id());
		exigirEscrito((pedido.versionEsperada() == 0 ? consulta : consulta.param("version", pedido.versionEsperada()))
				.update());
	}

	/** Ninguna fila escrita: otro cambio llegó antes. */
	private static void exigirEscrito(int filas) {
		if (filas == 0) {
			throw FamiliaAdminService.edicionDesactualizada();
		}
	}

	private void exigirCompetencia(UUID escuela, UUID competencia) {
		boolean existe = jdbc.sql(
				"SELECT EXISTS (SELECT 1 FROM gestion_patin.competencia WHERE escuela_id = :escuela AND id = :id)")
				.param("escuela", escuela).param("id", competencia).query(Boolean.class).single();
		if (!existe) {
			throw CompetenciaAdminService.noEncontrada();
		}
	}

	private DatosListaRespuesta leer(UUID escuela, UUID competencia) {
		List<ResponsableRespuesta> responsables = vigentes(escuela, competencia);
		return jdbc.sql("""
				SELECT organizador, categoria_encabezado, version FROM gestion_patin.lista_cabecera
				WHERE escuela_id = :escuela AND competencia_id = :competencia
				""").param("escuela", escuela).param("competencia", competencia)
				.query((rs, n) -> new DatosListaRespuesta(competencia, rs.getString("organizador"),
						rs.getString("categoria_encabezado"), Long.toString(rs.getLong("version")), responsables))
				.optional().orElseGet(() -> new DatosListaRespuesta(competencia, null, null, "0", responsables));
	}

	/** Uno por función: el reemplazo de la competencia tapa al predeterminado del club. */
	private List<ResponsableRespuesta> vigentes(UUID escuela, UUID competencia) {
		List<ResponsableRespuesta> filas = jdbc.sql(RESPONSABLES).param("escuela", escuela)
				.param("competencia", competencia).query((rs, n) -> responsable(rs)).list();
		return java.util.Arrays.stream(FuncionResponsable.values())
				.flatMap(funcion -> filas.stream().filter(f -> f.funcion() == funcion)
						.max(java.util.Comparator.comparing(ResponsableRespuesta::origen)).stream())
				.toList();
	}

	private static ResponsableRespuesta responsable(ResultSet rs) throws SQLException {
		return new ResponsableRespuesta(FuncionResponsable.valueOf(rs.getString("funcion")),
				rs.getObject("competencia_id") == null ? Origen.CLUB : Origen.COMPETENCIA, rs.getString("apellido"),
				rs.getString("nombre"), rs.getString("dni"), rs.getObject("fecha_nacimiento", LocalDate.class),
				Long.toString(rs.getLong("version")));
	}

	private void auditar(UsuarioAutenticado admin, AccionAuditoria accion, UUID recurso, Map<String, Object> detalle,
			DatosSolicitud datos) {
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, "LISTA_BUENA_FE", recurso, detalle,
				datos));
	}
}
