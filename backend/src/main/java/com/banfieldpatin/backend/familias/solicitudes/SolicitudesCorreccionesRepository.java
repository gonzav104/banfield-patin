package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.EnmascaradoDni;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@Repository
class SolicitudesCorreccionesRepository {

	private static final String AMBITO = """
			WHERE s.escuela_id=:escuela AND s.familia_id=:familia AND s.tipo IN ('CORRECCION_IDENTIDAD','CORRECCION_CONTACTO')
			  AND EXISTS (
			    SELECT 1 FROM gestion_patin.usuario u
			    JOIN gestion_patin.familia f ON f.id=u.familia_id AND f.escuela_id=u.escuela_id AND f.activa
			    JOIN gestion_patin.escuela e ON e.id=u.escuela_id AND e.activa
			    WHERE u.id=:actor AND u.familia_id=s.familia_id AND u.escuela_id=s.escuela_id
			      AND u.activo AND u.rol='FAMILIA')
			""";

	private static final String CAMPOS_RESUMEN = "s.id, s.tipo, s.estado, s.version, s.creada_en, s.actualizada_en,"
			+ " ref.deportista_id, ref.ficha_nombre, ref.ficha_apellido";

	// The athlete's name, resolved in the same statement as the rows and only while this family keeps an ACTIVE link.
	private static final String DESDE = """
			 FROM gestion_patin.solicitud_familiar s
			JOIN gestion_patin.solicitud_correccion c ON c.solicitud_id=s.id
			LEFT JOIN LATERAL (
			   SELECT d.id AS deportista_id, d.nombre AS ficha_nombre, d.apellido AS ficha_apellido
			   FROM gestion_patin.familia_deportista fd
			   JOIN gestion_patin.deportista d ON d.escuela_id=fd.escuela_id AND d.id=fd.deportista_id
			   WHERE fd.escuela_id=s.escuela_id AND fd.familia_id=s.familia_id AND fd.deportista_id=c.deportista_id
			     AND fd.estado='ACTIVO'
			) ref ON true
			""";

	private final JdbcClient jdbc;

	SolicitudesCorreccionesRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	record ResultadoCreacion(String codigo, UUID id, Estado estado, int http) { }

	Pagina<Resumen> listar(UsuarioAutenticado u, Pageable pagina) {
		var total = consulta("SELECT count(*) FROM gestion_patin.solicitud_familiar s " + AMBITO, u)
				.query(Long.class).single();
		var filas = consulta("SELECT " + CAMPOS_RESUMEN + DESDE + AMBITO
				+ " ORDER BY s.creada_en DESC, s.id LIMIT :limite OFFSET :offset", u)
				.param("limite", pagina.getPageSize()).param("offset", pagina.getOffset())
				.query((f, n) -> resumen(f)).list();
		return new Pagina<>(filas, pagina.getPageNumber(), pagina.getPageSize(), total);
	}

	/** Without an ACTIVE link the request stays visible, but nothing about the athlete does: not even the proposal. */
	Optional<Detalle> detalle(UsuarioAutenticado u, UUID id) {
		return consulta("SELECT " + CAMPOS_RESUMEN + """
				, s.motivo_codigo, s.motivo_detalle, c.nombre, c.apellido, c.dni, c.cuil IS NOT NULL AS cuil_propuesto,
				  c.fecha_nacimiento, c.domicilio, c.otros_datos_domicilio, c.localidad, c.partido, c.codigo_postal,
				  c.telefono_contacto
				""" + DESDE + AMBITO + " AND s.id=:id", u).param("id", id).query((f, n) -> {
					var base = resumen(f);
					boolean accesible = base.deportista() != null;
					return new Detalle(base.id(), base.tipo(), base.estado(), base.version(), base.creadaEn(), base.actualizadaEn(),
							f.getString("motivo_codigo"), accesible ? f.getString("motivo_detalle") : null,
							f.getObject("deportista_id", UUID.class), base.deportista(),
							accesible && base.tipo() == Tipo.CORRECCION_IDENTIDAD ? identidad(f) : null,
							accesible && base.tipo() == Tipo.CORRECCION_CONTACTO ? contacto(f) : null);
				}).optional();
	}

	ResultadoCreacion crear(UsuarioAutenticado u, UUID clave, UUID deportista, Tipo tipo, String datos, String huella,
			SolicitudesCorreccionesPropiedades p) {
		return consulta("SELECT * FROM gestion_patin.c5_crear_solicitud(:escuela,:familia,:actor,:dep,:tipo,"
				+ "CAST(:datos AS jsonb),:clave,:huella,:abiertas,:claves,:dias)", u)
				.param("dep", deportista).param("tipo", tipo.name()).param("datos", datos).param("clave", clave)
				.param("huella", huella).param("abiertas", p.topeAbiertas()).param("claves", p.topeClaves())
				.param("dias", p.proteccionIdempotenteDias())
				.query((f, n) -> {
					String estado = f.getString("estado");
					return new ResultadoCreacion(f.getString("codigo"), f.getObject("id", UUID.class),
							estado == null ? null : Estado.valueOf(estado), f.getInt("http"));
				}).single();
	}

	/** Null type and data withdraw the request. */
	String transicionar(UsuarioAutenticado u, UUID id, long version, Tipo tipo, String datos) {
		return consulta("SELECT gestion_patin.c5_transicionar_solicitud(:escuela,:familia,:actor,:id,:version,:tipo,"
				+ "CAST(:datos AS jsonb))", u)
				.param("id", id).param("version", version).param("tipo", tipo == null ? null : tipo.name(), Types.VARCHAR)
				.param("datos", datos, Types.VARCHAR).query(String.class).single();
	}

	private JdbcClient.StatementSpec consulta(String sql, UsuarioAutenticado u) {
		return jdbc.sql(sql).param("escuela", u.escuelaId()).param("familia", u.familiaId()).param("actor", u.id());
	}

	private static Resumen resumen(ResultSet f) throws SQLException {
		String nombre = f.getString("ficha_nombre");
		return new Resumen(f.getObject("id", UUID.class), Tipo.valueOf(f.getString("tipo")),
				Estado.valueOf(f.getString("estado")), Long.toString(f.getLong("version")),
				f.getObject("creada_en", OffsetDateTime.class), f.getObject("actualizada_en", OffsetDateTime.class),
				nombre == null ? null : new Deportista(nombre, f.getString("ficha_apellido")));
	}

	private static IdentidadPropuesta identidad(ResultSet f) throws SQLException {
		return new IdentidadPropuesta(f.getString("nombre"), f.getString("apellido"), EnmascaradoDni.de(f.getString("dni")),
				f.getBoolean("cuil_propuesto"), f.getObject("fecha_nacimiento", LocalDate.class));
	}

	private static Contacto contacto(ResultSet f) throws SQLException {
		return new Contacto(f.getString("domicilio"), f.getString("otros_datos_domicilio"), f.getString("localidad"),
				f.getString("partido"), f.getString("codigo_postal"), f.getString("telefono_contacto"));
	}
}
