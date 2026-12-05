package com.banfieldpatin.backend.familias.solicitudes;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.ReferenciasResponsabilidad;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resumen;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.SolicitudAfin;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;

@Repository
class SolicitudesAdminRepository {

	private static final String CAMPOS_RESUMEN = """
			s.id, s.familia_id, f.nombre_referencia AS familia_nombre, s.tipo, s.estado, s.version, s.creada_en, s.actualizada_en
			""";

	private static final String FILTRO_BANDEJA = """
			FROM gestion_patin.solicitud_familiar s
			JOIN gestion_patin.familia f ON f.id = s.familia_id AND f.escuela_id = s.escuela_id
			WHERE s.escuela_id = :escuela AND s.tipo = :tipo
			  AND s.familia_id = coalesce(:familia, s.familia_id)
			""";

	private final JdbcClient jdbc;

	SolicitudesAdminRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Bandeja listar(UUID escuela, UUID familia, Estado estado, Pageable pagina) {
		return listar(escuela, familia, estado, pagina, Tipo.ALTA_DEPORTISTA);
	}

	Bandeja listar(UUID escuela, UUID familia, Estado estado, Pageable pagina, Tipo tipo) {
		var filtroEstado = estado == null ? null : estado.name();
		var conteos = filtro("""
				SELECT count(*) FILTER (WHERE s.estado = coalesce(:estado, s.estado)) AS total,
				       count(*) FILTER (WHERE s.estado = 'PENDIENTE') AS pendientes
				""" + FILTRO_BANDEJA, escuela, familia, filtroEstado, tipo)
				.query((rs, n) -> new Conteos(rs.getLong("total"), rs.getLong("pendientes"))).single();
		var contenido = filtro("SELECT " + CAMPOS_RESUMEN + FILTRO_BANDEJA + """
				  AND s.estado = coalesce(:estado, s.estado)
				ORDER BY s.creada_en, s.id LIMIT :limite OFFSET :desplazamiento
				""", escuela, familia, filtroEstado, tipo).param("limite", pagina.getPageSize())
				.param("desplazamiento", pagina.getOffset()).query((rs, n) -> resumen(rs)).list();
		return new Bandeja(contenido, pagina.getPageNumber(), pagina.getPageSize(), conteos.total(), conteos.pendientes());
	}

	Optional<DetalleBase> detalle(UUID escuela, UUID id) {
		return jdbc.sql("SELECT " + CAMPOS_RESUMEN + """
				, s.solicitante_id, s.motivo_codigo, s.resultado_deportista_id, v.id AS resultado_vinculo_id,
				  d.dni, d.nombre, d.apellido, d.cuil, d.fecha_nacimiento, d.nacionalidad, d.domicilio,
				  d.otros_datos_domicilio, d.localidad, d.partido, d.codigo_postal, d.telefono_contacto,
				  d.email_federativo, d.relacion_declarada
				FROM gestion_patin.solicitud_familiar s
				JOIN gestion_patin.familia f ON f.id = s.familia_id AND f.escuela_id = s.escuela_id
				LEFT JOIN gestion_patin.familia_deportista v ON v.escuela_id = s.escuela_id
					AND v.familia_id = s.familia_id AND v.deportista_id = s.resultado_deportista_id
				LEFT JOIN gestion_patin.solicitud_deportista d ON d.solicitud_id = s.id
					AND d.familia_id = s.familia_id AND d.escuela_id = s.escuela_id
				WHERE s.escuela_id = :escuela AND s.id = :id AND s.tipo = 'ALTA_DEPORTISTA'
				""").param("escuela", escuela).param("id", id)
				.query((rs, n) -> new DetalleBase(resumen(rs), rs.getObject("solicitante_id", UUID.class),
						rs.getString("dni") == null ? null : datos(rs), rs.getString("relacion_declarada"),
						rs.getString("motivo_codigo"), rs.getObject("resultado_deportista_id", UUID.class),
						rs.getObject("resultado_vinculo_id", UUID.class))).optional();
	}

	Optional<CoincidenciaBase> coincidencia(UUID escuela, UUID familia, String dni) {
		return jdbc.sql("""
				SELECT d.id, d.activo, d.dni, d.nombre, d.apellido, d.cuil, d.fecha_nacimiento, d.nacionalidad,
				       d.domicilio, d.otros_datos_domicilio, d.localidad, d.partido, d.codigo_postal,
				       d.telefono_contacto, d.email_federativo, fd.estado AS estado_vinculo
				FROM gestion_patin.deportista d
				LEFT JOIN gestion_patin.familia_deportista fd ON fd.deportista_id = d.id
					AND fd.escuela_id = d.escuela_id AND fd.familia_id = :familia
				WHERE d.escuela_id = :escuela AND d.dni = :dni
				""").param("escuela", escuela).param("familia", familia).param("dni", dni)
				.query((rs, n) -> new CoincidenciaBase(rs.getObject("id", UUID.class), rs.getBoolean("activo"),
						datos(rs), rs.getString("estado_vinculo"))).optional();
	}

	List<UUID> otrasFamiliasVinculadas(UUID escuela, UUID familia, UUID deportista) {
		return jdbc.sql("""
				SELECT familia_id FROM gestion_patin.familia_deportista
				WHERE escuela_id = :escuela AND familia_id <> :familia AND deportista_id = :deportista AND estado = 'ACTIVO'
				ORDER BY familia_id
				""").param("escuela", escuela).param("familia", familia).param("deportista", deportista)
				.query(UUID.class).list();
	}

	List<SolicitudAfin> otrasSolicitudesAbiertas(UUID escuela, UUID familia, String dni) {
		return jdbc.sql("""
				SELECT solicitud_id, familia_id, estado FROM gestion_patin.solicitud_deportista
				WHERE escuela_id = :escuela AND familia_id <> :familia AND dni = :dni
				  AND estado IN ('PENDIENTE','OBSERVADA') ORDER BY familia_id, solicitud_id
				""").param("escuela", escuela).param("familia", familia).param("dni", dni)
				.query((rs, n) -> new SolicitudAfin(rs.getObject("solicitud_id", UUID.class),
						rs.getObject("familia_id", UUID.class), Estado.valueOf(rs.getString("estado")))).list();
	}

	boolean conexionDeResolucionAutorizada() {
		return conexionAutorizada("gestion_patin.bloquear_solicitud_deportista_admin(uuid,uuid,uuid)",
				"gestion_patin.resolver_solicitud_deportista_admin(uuid,uuid,uuid,bigint,text,text,text,uuid)");
	}

	boolean conexionDeResponsabilidadesAutorizada() {
		return conexionAutorizada("gestion_patin.c4_consultar_solicitud_admin(uuid,uuid,uuid)",
				"gestion_patin.c4_resolver_solicitud_admin(uuid,uuid,uuid,bigint,text,text,text)");
	}

	private boolean conexionAutorizada(String lectura, String resolucion) {
		return jdbc.sql("""
				SELECT EXISTS (
				    SELECT 1 FROM pg_catalog.pg_roles r
				    WHERE r.rolname = session_user AND current_user = session_user AND r.rolname = :rol
				      AND r.rolcanlogin AND NOT r.rolinherit
				      AND NOT (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls)
				      AND NOT EXISTS (SELECT 1 FROM pg_catalog.pg_auth_members m WHERE m.member = r.oid OR m.roleid = r.oid)
					      AND NOT EXISTS (SELECT 1 FROM pg_catalog.pg_shdepend d
					          WHERE d.refclassid = 'pg_catalog.pg_authid'::regclass AND d.refobjid = r.oid AND d.deptype = 'o')
				      AND pg_catalog.has_function_privilege(r.oid, pg_catalog.to_regprocedure(
				          :lectura), 'EXECUTE')
				      AND pg_catalog.has_function_privilege(r.oid, pg_catalog.to_regprocedure(
				          :resolucion), 'EXECUTE')
				)
				""").param("rol", com.banfieldpatin.backend.compartido.bd.ConexionesResolucionAdmin.ROL)
				.param("lectura", lectura).param("resolucion", resolucion).query(Boolean.class).single();
	}

	Optional<Tipo> tipo(UUID escuela, UUID id) {
		return jdbc.sql("""
				SELECT tipo FROM gestion_patin.solicitud_familiar WHERE escuela_id=:e AND id=:id
				  AND tipo IN ('ALTA_DEPORTISTA','RESPONSABILIDAD')
				""").param("e", escuela).param("id", id).query(String.class).optional().map(Tipo::valueOf);
	}

	Optional<ResolucionResponsabilidadDtos.Detalle> consultarResponsabilidad(UUID escuela, UUID actor, UUID id) {
		return jdbc.sql("SELECT * FROM gestion_patin.c4_consultar_solicitud_admin(:e,:u,:id)")
				.param("e", escuela).param("u", actor).param("id", id)
				.query((r, n) -> new ResolucionResponsabilidadDtos.Detalle(resumen(r),
						r.getObject("solicitante_id", UUID.class), r.getObject("tutor_id", UUID.class),
						r.getObject("deportista_id", UUID.class), TipoVinculoTutor.valueOf(r.getString("tipo_declarado")),
						r.getBoolean("elegible"), r.getString("motivo_codigo"), r.getString("motivo_detalle"),
						r.getObject("vigencia_id", UUID.class), null)).optional();
	}

	/**
	 * Names for an already authorized C4 detail, read on the common connection (the dedicated role has no table access).
	 * Same reach as the ADMIN family sheet: an adult of that family and an athlete with a link to it, in any state.
	 */
	Optional<ReferenciasResponsabilidad> referenciasResponsabilidad(UUID escuela, UUID familia, UUID tutor, UUID deportista) {
		return jdbc.sql("""
				SELECT t.nombre AS adulto_nombre, t.apellido AS adulto_apellido,
				       d.nombre AS deportista_nombre, d.apellido AS deportista_apellido
				FROM gestion_patin.tutor t
				JOIN gestion_patin.familia_deportista fd
				  ON fd.escuela_id = t.escuela_id AND fd.familia_id = t.familia_id AND fd.deportista_id = :d
				JOIN gestion_patin.deportista d ON d.escuela_id = fd.escuela_id AND d.id = fd.deportista_id
				WHERE t.escuela_id = :e AND t.familia_id = :f AND t.id = :t
				""").param("e", escuela).param("f", familia).param("t", tutor).param("d", deportista)
				.query((r, n) -> SolicitudesResponsabilidadesRepository.referencias(r)).optional();
	}

	record ResolucionC4(String codigo, Estado estado, long version, UUID vigenciaId) { }

	ResolucionC4 resolverResponsabilidad(UUID escuela, UUID actor, UUID id, ResolucionResponsabilidadDtos.Entrada orden) {
		return jdbc.sql("SELECT * FROM gestion_patin.c4_resolver_solicitud_admin(:e,:u,:id,:v,:accion,:codigo,:detalle)")
				.param("e", escuela).param("u", actor).param("id", id).param("v", orden.versionEsperada())
				.param("accion", orden.accion().name())
				.param("codigo", orden.motivoCodigo() == null ? null : orden.motivoCodigo().name(), Types.VARCHAR)
				.param("detalle", orden.motivoDetalle() == null ? null : orden.motivoDetalle().strip(), Types.VARCHAR)
				.query((r, n) -> {
					var estado = r.getString("estado");
					return new ResolucionC4(r.getString("codigo"), estado == null ? null : Estado.valueOf(estado),
							r.getLong("version"), r.getObject("vigencia_id", UUID.class));
				}).single();
	}

	boolean bloquearParaResolver(UUID escuela, UUID actor, UUID id) {
		return jdbc.sql("SELECT gestion_patin.bloquear_solicitud_deportista_admin(:e,:u,:id)")
				.param("e", escuela).param("u", actor).param("id", id).query(Boolean.class).single();
	}

	boolean resolver(UUID escuela, UUID actor, UUID id, long version, Estado estado,
			String codigo, String detalle, UUID vinculo) {
		return jdbc.sql("SELECT gestion_patin.resolver_solicitud_deportista_admin(:e,:u,:id,:v,:estado,:codigo,:detalle,:vinculo)")
				.param("e", escuela).param("u", actor).param("id", id).param("v", version)
				.param("estado", estado.name()).param("codigo", codigo, Types.VARCHAR).param("detalle", detalle, Types.VARCHAR)
				.param("vinculo", vinculo, Types.OTHER).query(Boolean.class).single();
	}

	private JdbcClient.StatementSpec filtro(String sql, UUID escuela, UUID familia, String estado, Tipo tipo) {
		return jdbc.sql(sql).param("escuela", escuela).param("familia", familia, Types.OTHER)
				.param("estado", estado, Types.VARCHAR).param("tipo", tipo.name());
	}

	private static Resumen resumen(ResultSet rs) throws SQLException {
		return new Resumen(rs.getObject("id", UUID.class), rs.getObject("familia_id", UUID.class),
				rs.getString("familia_nombre"), Tipo.valueOf(rs.getString("tipo")), Estado.valueOf(rs.getString("estado")),
				Long.toString(rs.getLong("version")), rs.getObject("creada_en", OffsetDateTime.class),
				rs.getObject("actualizada_en", OffsetDateTime.class));
	}

	private static DeportistaSolicitud datos(ResultSet rs) throws SQLException {
		return new DeportistaSolicitud(rs.getString("dni"), rs.getString("nombre"), rs.getString("apellido"),
				rs.getString("cuil"), rs.getObject("fecha_nacimiento", LocalDate.class), rs.getString("nacionalidad"),
				rs.getString("domicilio"), rs.getString("otros_datos_domicilio"), rs.getString("localidad"),
				rs.getString("partido"), rs.getString("codigo_postal"), rs.getString("telefono_contacto"),
				rs.getString("email_federativo"));
	}

	private record Conteos(long total, long pendientes) { }

	record DetalleBase(Resumen resumen, UUID solicitanteId, DeportistaSolicitud datos, String relacion,
			String motivoCodigo, UUID resultadoDeportistaId, UUID resultadoVinculoId) {
		@Override
		public String toString() {
			return "DetalleBase[***]";
		}
	}

	record CoincidenciaBase(UUID id, boolean activo, DeportistaSolicitud datos, String estadoVinculo) { }
}
