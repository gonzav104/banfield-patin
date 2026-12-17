package com.banfieldpatin.backend.auditoria;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Read side of the audit trail (RNF-05), ADMIN of its own school only. Each query is itself audited. Events are never purged
 * here: the retention policy is still to be defined.
 */
@Service
public class ConsultaAuditoriaService {

	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");

	private static final String CONDICIONES = """
			 FROM gestion_patin.auditoria a
			 WHERE a.escuela_id = :e
			   AND (CAST(:desde AS timestamptz) IS NULL OR a.creado_en >= CAST(:desde AS timestamptz))
			   AND (CAST(:hasta AS timestamptz) IS NULL OR a.creado_en < CAST(:hasta AS timestamptz))
			   AND (CAST(:accion AS text) IS NULL OR a.accion = CAST(:accion AS text))
			   AND (CAST(:recurso AS text) IS NULL OR a.recurso_tipo = CAST(:recurso AS text))
			   AND (CAST(:usuario AS uuid) IS NULL OR a.usuario_id = CAST(:usuario AS uuid))
			   AND (CAST(:hastaId AS bigint) IS NULL OR a.id <= CAST(:hastaId AS bigint))
			""";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;

	public ConsultaAuditoriaService(JdbcClient jdbc, AuditoriaService auditoria) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
	}

	public record Criterios(LocalDate desde, LocalDate hasta, String accion, String recurso, UUID usuarioId,
			Long hastaId) {
	}

	@Transactional
	public Pagina<EventoConsultado> consultar(UsuarioAutenticado admin, Criterios criterios, Pageable pagina,
			DatosSolicitud datos) {
		exigirAdmin(admin);
		if (fueraDeRango(criterios.desde()) || fueraDeRango(criterios.hasta())
				|| criterios.desde() != null && criterios.hasta() != null && criterios.desde().isAfter(criterios.hasta())) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "La solicitud no es válida.");
		}
		Map<String, Object> parametros = new LinkedHashMap<>();
		parametros.put("e", admin.escuelaId());
		parametros.put("desde", inicioDe(criterios.desde()));
		parametros.put("hasta", criterios.hasta() == null ? null : inicioDe(criterios.hasta().plusDays(1)));
		parametros.put("accion", criterios.accion() == null || criterios.accion().isBlank() ? null : criterios.accion());
		parametros.put("recurso", criterios.recurso() == null || criterios.recurso().isBlank() ? null : criterios.recurso());
		parametros.put("usuario", criterios.usuarioId());
		parametros.put("hastaId", criterios.hastaId());

		long total = jdbc.sql("SELECT count(*)" + CONDICIONES).params(parametros).query(Long.class).single();
		List<EventoConsultado> eventos = jdbc.sql("""
				SELECT q.id, q.creado_en, q.accion, q.recurso_tipo, q.recurso_id, q.usuario_id,
				       u.nombre || ' ' || u.apellido AS usuario
				FROM (SELECT a.id, a.creado_en, a.accion, a.recurso_tipo, a.recurso_id, a.usuario_id, a.escuela_id
				""" + CONDICIONES + """
				 ORDER BY a.creado_en DESC, a.id DESC LIMIT :limite OFFSET :desplazamiento) q
				LEFT JOIN gestion_patin.usuario u ON u.id = q.usuario_id AND u.escuela_id = q.escuela_id
				ORDER BY q.creado_en DESC, q.id DESC
				""").params(parametros).param("limite", pagina.getPageSize()).param("desplazamiento", pagina.getOffset())
				.query((rs, n) -> new EventoConsultado(rs.getLong("id"),
						rs.getObject("creado_en", OffsetDateTime.class).toInstant(), rs.getString("accion"),
						rs.getString("recurso_tipo"), rs.getObject("recurso_id", UUID.class),
						rs.getObject("usuario_id", UUID.class), rs.getString("usuario")))
				.list();
		registrarConsulta(admin, criterios, pagina, datos);
		return new Pagina<>(eventos, pagina.getPageNumber(), pagina.getPageSize(), total);
	}

	@Transactional(readOnly = true)
	public FiltrosAuditoria filtros(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		List<String> recursos = jdbc.sql("""
				SELECT DISTINCT recurso_tipo FROM gestion_patin.auditoria WHERE escuela_id = :e ORDER BY recurso_tipo
				""").param("e", admin.escuelaId()).query(String.class).list();
		var usuarios = jdbc.sql("""
				SELECT id, nombre || ' ' || apellido AS nombre FROM gestion_patin.usuario WHERE escuela_id = :e
				ORDER BY lower(apellido), lower(nombre), id
				""").param("e", admin.escuelaId()).query((rs, n) -> new FiltrosAuditoria.UsuarioAuditable(
						rs.getObject("id", UUID.class), rs.getString("nombre")))
				.list();
		// Database functions also write actions that the enum does not list.
		var acciones = new TreeSet<>(jdbc.sql("SELECT DISTINCT accion FROM gestion_patin.auditoria WHERE escuela_id = :e")
				.param("e", admin.escuelaId()).query(String.class).list());
		Arrays.stream(AccionAuditoria.values()).map(Enum::name).forEach(acciones::add);
		return new FiltrosAuditoria(List.copyOf(acciones), recursos, usuarios);
	}

	/** Records which filters were used, never the events that were returned. */
	private void registrarConsulta(UsuarioAutenticado admin, Criterios criterios, Pageable pagina, DatosSolicitud datos) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("pagina", pagina.getPageNumber());
		if (criterios.desde() != null) {
			detalle.put("desde", criterios.desde().toString());
		}
		if (criterios.hasta() != null) {
			detalle.put("hasta", criterios.hasta().toString());
		}
		if (criterios.accion() != null) {
			detalle.put("accion", criterios.accion());
		}
		if (criterios.recurso() != null && !criterios.recurso().isBlank()) {
			detalle.put("recurso", criterios.recurso());
		}
		if (criterios.usuarioId() != null) {
			detalle.put("usuarioId", criterios.usuarioId().toString());
		}
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), AccionAuditoria.AUDITORIA_CONSULTADA,
				"AUDITORIA", null, detalle, datos));
	}

	private static boolean fueraDeRango(LocalDate dia) {
		return dia != null && (dia.getYear() < 1900 || dia.getYear() > 9999);
	}

	private static OffsetDateTime inicioDe(LocalDate dia) {
		return dia == null ? null : dia.atStartOfDay(ZONA).toOffsetDateTime();
	}

	private static void exigirAdmin(UsuarioAutenticado usuario) {
		if (usuario.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
	}
}
