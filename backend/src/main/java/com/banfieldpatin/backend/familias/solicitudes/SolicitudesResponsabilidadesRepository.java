package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudResponsabilidadDtos.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.responsables.TipoVinculoTutor;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@Repository
class SolicitudesResponsabilidadesRepository {

	private static final String AMBITO = """
			WHERE s.escuela_id=:escuela AND s.familia_id=:familia AND s.tipo='RESPONSABILIDAD'
			  AND EXISTS (
			    SELECT 1 FROM gestion_patin.usuario u
			    JOIN gestion_patin.familia f ON f.id=u.familia_id AND f.escuela_id=u.escuela_id AND f.activa
			    JOIN gestion_patin.escuela e ON e.id=u.escuela_id AND e.activa
			    WHERE u.id=:actor AND u.familia_id=s.familia_id AND u.escuela_id=s.escuela_id
			      AND u.activo AND u.rol='FAMILIA')
			""";

	private final JdbcClient jdbc;

	SolicitudesResponsabilidadesRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	record ResultadoCreacion(String codigo, UUID id, Estado estado, int http) { }

	Pagina<Resumen> listar(UsuarioAutenticado u, Pageable pagina) {
		var total = consulta("SELECT count(*) FROM gestion_patin.solicitud_familiar s " + AMBITO, u)
				.query(Long.class).single();
		var filas = consulta("SELECT s.id, s.estado, s.version, s.creada_en, s.actualizada_en"
				+ " FROM gestion_patin.solicitud_familiar s " + AMBITO
				+ " ORDER BY s.creada_en DESC, s.id LIMIT :limite OFFSET :offset", u)
				.param("limite", pagina.getPageSize()).param("offset", pagina.getOffset())
				.query((f, n) -> resumen(f)).list();
		return new Pagina<>(filas, pagina.getPageNumber(), pagina.getPageSize(), total);
	}

	Optional<Detalle> detalle(UsuarioAutenticado u, UUID id) {
		return consulta("""
				SELECT s.id, s.estado, s.version, s.creada_en, s.actualizada_en,
				       s.motivo_codigo, CASE WHEN acceso.tutor_id IS NOT NULL THEN s.motivo_detalle END AS motivo_detalle,
				       acceso.tutor_id, acceso.deportista_id, acceso.tipo_declarado
				FROM gestion_patin.solicitud_familiar s
				JOIN gestion_patin.solicitud_responsabilidad r ON r.solicitud_id=s.id
				LEFT JOIN LATERAL (
				   SELECT r.tutor_id, r.deportista_id, r.tipo_declarado
				   WHERE gestion_patin.c4_referencias_elegibles(s.escuela_id, s.familia_id, r.tutor_id, r.deportista_id)
				) acceso ON true
				""" + AMBITO + " AND s.id=:id", u).param("id", id).query((f, n) -> {
					var base = resumen(f);
					String tipo = f.getString("tipo_declarado");
					return new Detalle(base.id(), base.estado(), base.version(), base.creadaEn(), base.actualizadaEn(),
							f.getString("motivo_codigo"), f.getString("motivo_detalle"), f.getObject("tutor_id", UUID.class),
							f.getObject("deportista_id", UUID.class), tipo == null ? null : TipoVinculoTutor.valueOf(tipo));
				}).optional();
	}

	ResultadoCreacion crear(UsuarioAutenticado u, UUID clave, Alta alta, String huella, SolicitudesResponsabilidadesPropiedades p) {
		return consulta("SELECT * FROM gestion_patin.c4_crear_solicitud(:escuela,:familia,:actor,:tutor,:dep,"
				+ ":tipo,:clave,:huella,:abiertas,:claves,:dias)", u)
				.param("tutor", alta.tutorId()).param("dep", alta.deportistaId()).param("tipo", alta.tipoDeclarado().name())
				.param("clave", clave).param("huella", huella).param("abiertas", p.topeAbiertas())
				.param("claves", p.topeClaves()).param("dias", p.proteccionIdempotenteDias())
				.query((f, n) -> {
					String estado = f.getString("estado");
					return new ResultadoCreacion(f.getString("codigo"), f.getObject("id", UUID.class),
							estado == null ? null : Estado.valueOf(estado), f.getInt("http"));
				}).single();
	}

	String transicionar(UsuarioAutenticado u, UUID id, long version, TipoVinculoTutor tipo) {
		return consulta("SELECT gestion_patin.c4_transicionar_solicitud(:escuela,:familia,:actor,:id,:version,:tipo)", u)
				.param("id", id).param("version", version).param("tipo", tipo == null ? null : tipo.name(), Types.VARCHAR)
				.query(String.class).single();
	}

	private JdbcClient.StatementSpec consulta(String sql, UsuarioAutenticado u) {
		return jdbc.sql(sql).param("escuela", u.escuelaId()).param("familia", u.familiaId()).param("actor", u.id());
	}

	private static Resumen resumen(ResultSet f) throws SQLException {
		return new Resumen(f.getObject("id", UUID.class), Estado.valueOf(f.getString("estado")),
				Long.toString(f.getLong("version")), f.getObject("creada_en", OffsetDateTime.class),
				f.getObject("actualizada_en", OffsetDateTime.class));
	}
}
