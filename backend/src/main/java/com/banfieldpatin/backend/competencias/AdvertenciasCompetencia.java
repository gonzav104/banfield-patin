package com.banfieldpatin.backend.competencias;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;

/** Avisos de una competencia, calculados al leer. */
public final class AdvertenciasCompetencia {

	private AdvertenciasCompetencia() {
	}

	/** Los datos de una persona leídos para evaluarla. */
	private record Situacion(UUID deportista, List<AdvertenciaCompetencia> avisos) {
	}

	/**
	 * Licencia: la fila {@code VIGENTE} de la temporada de la competencia, {@code APROBADA} y compatible:
	 * Nacional para ambas competencias, Federativa solo para APM. Apto: el documento vigente de esa
	 * temporada según {@link CalculadoraEstadoApto}, evaluado a la fecha de la competencia y dentro del año de la temporada.
	 * Estado del deportista: el de hoy, con la misma regla que la convocatoria (R1).
	 *
	 * @param apto estado del documento vigente, o {@code null} si no hay ninguno
	 */
	static List<AdvertenciaCompetencia> evaluar(boolean activo, String estadoDeportivo, boolean licencia,
			EstadoDocumento apto, int anio, LocalDate fecha) {
		List<AdvertenciaCompetencia> avisos = new ArrayList<>();
		if (!licencia) {
			avisos.add(AdvertenciaCompetencia.SIN_LICENCIA_VIGENTE);
		}
		var vigencia = ReglaVigenciaApto.paraTemporada(anio);
		if (fecha.isBefore(vigencia.desde())
				|| CalculadoraEstadoApto.calcular(apto, vigencia, fecha) != EstadoApto.CUMPLIDO) {
			avisos.add(AdvertenciaCompetencia.SIN_APTO_VIGENTE);
		}
		MotivoOmision motivo = ConvocatoriaAdminService.motivo(activo, estadoDeportivo);
		if (motivo != null) {
			avisos.add(AdvertenciaCompetencia.valueOf(motivo.name()));
		}
		return avisos;
	}

	/** Avisos de los deportistas pedidos, en una sola sentencia. */
	public static Map<UUID, List<AdvertenciaCompetencia>> de(JdbcClient jdbc, UUID escuela, UUID competencia,
			Collection<UUID> deportistas) {
		if (deportistas.isEmpty()) {
			return Map.of();
		}
		return jdbc.sql("""
				SELECT d.id, d.activo, dt.estado_deportivo, t.anio, c.fecha, a.estado AS apto,
				       EXISTS (SELECT 1 FROM gestion_patin.licencia l
				               WHERE l.escuela_id = d.escuela_id AND l.deportista_id = d.id AND l.temporada_id = c.temporada_id
				                 AND l.situacion = 'VIGENTE' AND l.estado = 'APROBADA'
				                 AND (l.tipo = 'NACIONAL' OR (c.tipo = 'APM' AND l.tipo = 'FEDERATIVA'))) AS licencia
				 FROM gestion_patin.competencia c
				 JOIN gestion_patin.temporada t ON t.id = c.temporada_id AND t.escuela_id = c.escuela_id
				 JOIN gestion_patin.deportista d ON d.escuela_id = c.escuela_id AND d.id IN (:ids)
				 LEFT JOIN gestion_patin.deportista_temporada dt
				        ON dt.deportista_id = d.id AND dt.escuela_id = d.escuela_id AND dt.temporada_id = c.temporada_id
				 LEFT JOIN gestion_patin.documento a
				        ON a.deportista_id = d.id AND a.escuela_id = d.escuela_id AND a.temporada_id = c.temporada_id
				       AND a.tipo = 'APTO_FISICO' AND a.vigente
				 WHERE c.escuela_id = :escuela AND c.id = :competencia
				""").param("escuela", escuela).param("competencia", competencia).param("ids", deportistas)
				.query((rs, n) -> {
					String apto = rs.getString("apto");
					return new Situacion(rs.getObject("id", UUID.class),
							evaluar(rs.getBoolean("activo"), rs.getString("estado_deportivo"), rs.getBoolean("licencia"),
									apto == null ? null : EstadoDocumento.valueOf(apto), rs.getInt("anio"),
									rs.getObject("fecha", LocalDate.class)));
				}).list().stream().collect(Collectors.toMap(Situacion::deportista, Situacion::avisos));
	}
}
