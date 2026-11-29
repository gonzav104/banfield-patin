package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.banfieldpatin.backend.deportistas.DocumentoIdentidad;
import com.banfieldpatin.backend.deportistas.EnmascaradoDni;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@Repository
class SolicitudesFamiliaRepository {

	private final JdbcClient jdbc;

	SolicitudesFamiliaRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	boolean bloquearFamiliaActiva(UsuarioAutenticado u) {
		return alcance("""
				SELECT id FROM gestion_patin.familia WHERE id=:f AND escuela_id=:e AND activa FOR UPDATE
				""", u).query(UUID.class).optional().isPresent();
	}

	record Replay(String huella, int codigo, ResultadoAlta respuesta) {
		@Override
		public String toString() {
			return "Replay[***]";
		}
	}

	Optional<Replay> replay(UsuarioAutenticado u, UUID clave, OffsetDateTime instante) {
		return alcance("""
				SELECT huella, respuesta_http, solicitud_id, respuesta_estado
				FROM gestion_patin.solicitud_idempotencia
				WHERE escuela_id=:e AND familia_id=:f AND solicitante_id=:u AND clave=:k AND vence_en > :instante
				""", u).param("u", u.id()).param("k", clave).param("instante", instante).query((rs, n) ->
				new Replay(rs.getString("huella"), rs.getInt("respuesta_http"), resultado(rs))).optional();
	}

	/** Se lee una vez por envío, después de obtener el bloqueo de la familia. */
	OffsetDateTime instanteServidor() {
		return jdbc.sql("SELECT clock_timestamp()").query(OffsetDateTime.class).single();
	}

	boolean depurarClavesVencidas(UsuarioAutenticado u, OffsetDateTime instante) {
		return alcance("SELECT gestion_patin.depurar_claves_solicitud(:e,:f,:u,:instante)", u)
				.param("u", u.id()).param("instante", instante).query(Boolean.class).single();
	}

	long clavesAlmacenadas(UsuarioAutenticado u) {
		return alcance("""
				SELECT count(*) FROM gestion_patin.solicitud_idempotencia WHERE escuela_id=:e AND familia_id=:f
				""", u).query(Long.class).single();
	}

	Optional<ResultadoAlta> abierta(UsuarioAutenticado u, String dni) {
		return alcance("""
				SELECT solicitud_id, estado AS respuesta_estado FROM gestion_patin.solicitud_deportista
				WHERE escuela_id=:e AND familia_id=:f AND dni=:dni AND estado IN ('PENDIENTE','OBSERVADA')
				""", u).param("dni", dni).query((rs, n) -> resultado(rs)).optional();
	}

	long abiertas(UsuarioAutenticado u) {
		return alcance("""
				SELECT count(*) FROM gestion_patin.solicitud_familiar
				WHERE escuela_id=:e AND familia_id=:f AND tipo='ALTA_DEPORTISTA' AND estado IN ('PENDIENTE','OBSERVADA')
				""", u).query(Long.class).single();
	}

	List<Resumen> listar(UsuarioAutenticado u) {
		return alcance("""
				SELECT id, estado, version, creada_en, actualizada_en FROM gestion_patin.solicitud_familiar
				WHERE escuela_id=:e AND familia_id=:f AND tipo='ALTA_DEPORTISTA' ORDER BY creada_en DESC, id
				""", u).query((rs, n) -> new Resumen(uuid(rs, "id"), estado(rs, "estado"),
				Long.toString(rs.getLong("version")), fechaHora(rs, "creada_en"), fechaHora(rs, "actualizada_en"))).list();
	}

	Optional<SolicitudDetalle> detalle(UsuarioAutenticado u, UUID id) {
		return alcance("""
				SELECT s.id, s.estado, s.version, s.creada_en, s.actualizada_en, s.motivo_codigo, s.motivo_detalle,
				    d.dni, d.nombre, d.apellido, d.fecha_nacimiento, d.nacionalidad, d.domicilio, d.otros_datos_domicilio,
				    d.localidad, d.partido, d.codigo_postal, d.telefono_contacto, d.email_federativo, d.relacion_declarada
				FROM gestion_patin.solicitud_familiar s
				LEFT JOIN gestion_patin.solicitud_deportista d
				    ON d.solicitud_id=s.id AND d.escuela_id=s.escuela_id AND d.familia_id=s.familia_id
				WHERE s.escuela_id=:e AND s.familia_id=:f AND s.tipo='ALTA_DEPORTISTA' AND s.id=:id
				""", u).param("id", id).query((rs, n) -> new SolicitudDetalle(uuid(rs, "id"), estado(rs, "estado"),
					Long.toString(rs.getLong("version")), fechaHora(rs, "creada_en"), fechaHora(rs, "actualizada_en"),
					rs.getString("motivo_codigo"), rs.getString("motivo_detalle"),
					EnmascaradoDni.de(rs.getString("dni")), rs.getString("nombre"), rs.getString("apellido"),
					rs.getObject("fecha_nacimiento", LocalDate.class), rs.getString("nacionalidad"),
					rs.getString("domicilio"), rs.getString("otros_datos_domicilio"), rs.getString("localidad"),
					rs.getString("partido"), rs.getString("codigo_postal"), rs.getString("telefono_contacto"),
					rs.getString("email_federativo"), rs.getString("relacion_declarada"))).optional();
	}

	void crear(UsuarioAutenticado u, UUID id, Map<String, Object> datos) {
		alcance("""
				INSERT INTO gestion_patin.solicitud_familiar (id, escuela_id, familia_id, solicitante_id)
				VALUES (:id, :e, :f, :u)
				""", u).param("id", id).param("u", u.id()).update();
		alcance("""
				INSERT INTO gestion_patin.solicitud_deportista
				    (solicitud_id, escuela_id, familia_id, dni, nombre, apellido, cuil, fecha_nacimiento,
				     nacionalidad, domicilio, otros_datos_domicilio, localidad, partido, codigo_postal,
				     telefono_contacto, email_federativo, relacion_declarada)
				VALUES (:id,:e,:f,:dni,:nombre,:apellido,:cuil,CAST(:fecha_nacimiento AS date),:nacionalidad,:domicilio,
				        :otros_datos_domicilio,:localidad,:partido,:codigo_postal,:telefono_contacto,
				        :email_federativo,:relacion_declarada)
				""", u).param("id", id).params(datos).update();
	}

	void guardarReplay(UsuarioAutenticado u, UUID clave, String huella, int codigo, ResultadoAlta r,
			OffsetDateTime instante, OffsetDateTime venceEn) {
		alcance("""
				INSERT INTO gestion_patin.solicitud_idempotencia
				    (escuela_id, familia_id, solicitante_id, clave, huella, solicitud_id, respuesta_estado, respuesta_http,
				     creada_en, vence_en)
				VALUES (:e,:f,:u,:k,:huella,:id,:estado,:codigo,:instante,:venceEn)
				""", u).param("u", u.id()).param("k", clave).param("huella", huella).param("id", r.id())
				.param("estado", r.estado().name()).param("codigo", codigo).param("instante", instante).param("venceEn", venceEn).update();
	}

	boolean transicionar(UsuarioAutenticado u, UUID id, long version, String cambio) {
		return alcance("""
				SELECT gestion_patin.transicionar_solicitud_deportista(:e,:f,:u,:id,:version,CAST(:cambio AS jsonb))
				""", u).param("u", u.id()).param("id", id).param("version", version).param("cambio", cambio)
				.query(Boolean.class).single();
	}

	/** Orden explícito y estable para que una huella no dependa del orden de propiedades del JSON recibido. */
	static Map<String, Object> datosNormalizados(Alta alta) {
		var d = alta.datos();
		var r = new LinkedHashMap<String, Object>();
		r.put("dni", DocumentoIdentidad.normalizarDni(d.dni()));
		r.put("nombre", d.nombre());
		r.put("apellido", d.apellido());
		r.put("cuil", DocumentoIdentidad.normalizarCuil(d.cuil()));
		r.put("fecha_nacimiento", d.fechaNacimiento() == null ? null : d.fechaNacimiento().toString());
		r.put("nacionalidad", d.nacionalidad());
		r.put("domicilio", d.domicilio());
		r.put("otros_datos_domicilio", d.otrosDatosDomicilio());
		r.put("localidad", d.localidad());
		r.put("partido", d.partido());
		r.put("codigo_postal", d.codigoPostal());
		r.put("telefono_contacto", d.telefonoContacto());
		r.put("email_federativo", d.emailFederativo());
		r.put("relacion_declarada", alta.relacionDeclarada());
		return r;
	}

	private JdbcClient.StatementSpec alcance(String sql, UsuarioAutenticado u) {
		return jdbc.sql(sql).param("e", u.escuelaId()).param("f", u.familiaId());
	}

	private static ResultadoAlta resultado(ResultSet rs) throws SQLException {
		return new ResultadoAlta(uuid(rs, "solicitud_id"), estado(rs, "respuesta_estado"));
	}

	private static UUID uuid(ResultSet rs, String columna) throws SQLException {
		return rs.getObject(columna, UUID.class);
	}

	private static Estado estado(ResultSet rs, String columna) throws SQLException {
		return Estado.valueOf(rs.getString(columna));
	}

	private static OffsetDateTime fechaHora(ResultSet rs, String columna) throws SQLException {
		return rs.getObject(columna, OffsetDateTime.class);
	}
}
