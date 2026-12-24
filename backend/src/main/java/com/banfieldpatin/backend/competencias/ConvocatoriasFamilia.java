package com.banfieldpatin.backend.competencias;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Reglas compartidas por todo lo que una familia ve de sus convocatorias (listado, detalle, respuesta e inicio): si cada
 * pantalla tuviera la suya, los contadores dejarían de coincidir.
 */
public final class ConvocatoriasFamilia {

	/**
	 * Alcance de la familia sobre las convocatorias de la competencia {@code c}. No mira si el deportista está activo: una
	 * convocatoria existente se puede responder igual; dar una nueva exige que lo esté.
	 */
	static final String ALCANCE = """
			 FROM gestion_patin.inscripcion_competencia i
			 JOIN gestion_patin.familia_deportista fd ON fd.deportista_id = i.deportista_id AND fd.escuela_id = i.escuela_id
				  AND fd.familia_id = :familia AND fd.estado = 'ACTIVO'
			 JOIN gestion_patin.familia f ON f.id = fd.familia_id AND f.escuela_id = fd.escuela_id AND f.activa
			 JOIN gestion_patin.deportista d ON d.id = i.deportista_id AND d.escuela_id = i.escuela_id
			 WHERE i.escuela_id = :escuela AND i.competencia_id = c.id
			   AND (i.desconvocado_en IS NULL OR coalesce(i.desconvocada_publicada, i.desconvocado_en >= c.publicada_en))
			""";

	private ConvocatoriasFamilia() {
	}

	/** Condición para que la familia pueda responder la convocatoria {@code i} de {@code c} en {@code instante} (SQL fijo). */
	static String puedeResponder(String instante) {
		return "c.estado = 'ABIERTA' AND i.desconvocado_en IS NULL AND " + instante + " <= c.fecha_limite_confirmacion";
	}

	public record SinResponder(UUID deportista, UUID competencia, String nombre) {
	}

	/** Respuestas que la familia debe y todavía puede dar, primero las que vencen antes. */
	public static List<SinResponder> sinResponder(JdbcClient jdbc, UUID escuela, UUID familia) {
		return jdbc.sql("""
				SELECT a.deportista_id, c.id, c.nombre
				 FROM gestion_patin.competencia c
				 CROSS JOIN LATERAL (SELECT i.deportista_id
				""" + ALCANCE + " AND i.estado = 'SIN_RESPONDER' AND " + puedeResponder("clock_timestamp()") + """
				 ) a
				 WHERE c.escuela_id = :escuela AND c.publicada_en IS NOT NULL
				 ORDER BY c.fecha_limite_confirmacion, c.fecha, lower(c.nombre), c.id
				""").param("escuela", escuela).param("familia", familia)
				.query((rs, n) -> new SinResponder(rs.getObject("deportista_id", UUID.class), rs.getObject("id", UUID.class),
						rs.getString("nombre")))
				.list();
	}
}
