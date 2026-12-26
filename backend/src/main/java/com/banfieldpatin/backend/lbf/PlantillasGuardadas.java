package com.banfieldpatin.backend.lbf;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.competencias.TipoCompetencia;

import tools.jackson.databind.json.JsonMapper;

/** Lectura de las plantillas registradas (V46), para administrarlas y para generar listas. Siempre dentro de una escuela. */
final class PlantillasGuardadas {

	private static final Logger LOG = LoggerFactory.getLogger(PlantillasGuardadas.class);
	static final String CLAVE = " WHERE p.escuela_id = :escuela AND p.temporada_id = :temporada AND p.tipo = :tipo ";

	record Registro(UUID id, UUID temporada, TipoCompetencia tipo, int revision, String bucket, UUID objeto, long tamanio, String sha,
			MapaPlantilla mapa) {
	}

	/** Última activación o retiro. {@code version} es 0 si nunca hubo una activación y {@code plantilla} es nula si no hay ninguna vigente. */
	record Vigencia(long version, UUID plantilla) {
	}

	private final JdbcClient jdbc;
	private final JsonMapper json;

	PlantillasGuardadas(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	Vigencia vigencia(UUID escuela, UUID temporada, TipoCompetencia tipo) {
		return jdbc.sql("SELECT p.vigencia, CASE WHEN p.evento = 'ACTIVADA' THEN p.plantilla_id END FROM gestion_patin.lista_plantilla_evento p"
				+ CLAVE + "AND p.vigencia IS NOT NULL ORDER BY p.vigencia DESC LIMIT 1").param("escuela", escuela).param("temporada", temporada)
				.param("tipo", tipo.name()).query((rs, n) -> new Vigencia(rs.getLong(1), rs.getObject(2, UUID.class))).optional()
				.orElse(new Vigencia(0, null));
	}

	Optional<Registro> registro(UUID escuela, UUID id) {
		return jdbc.sql("""
				SELECT id, temporada_id, tipo, revision, storage_bucket, objeto_id, tamanio_bytes, sha256, mapa::text
				FROM gestion_patin.lista_plantilla WHERE escuela_id = :escuela AND id = :id
				""").param("escuela", escuela).param("id", id)
				.query((rs, n) -> new Registro(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), TipoCompetencia.valueOf(rs.getString(3)),
						rs.getInt(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getLong(7), rs.getString(8), mapa(rs.getString(9))))
				.optional();
	}

	MapaPlantilla mapa(String texto) {
		return json.readValue(texto, MapaPlantilla.class);
	}

	/** Los bytes exactos que se cargaron. Un archivo alterado se distingue de un almacenamiento que no responde: reintentar no lo arregla. */
	static byte[] leer(ArchivosPrivados archivos, Registro r) {
		return archivos.leer(r.bucket(), r.objeto(), r.tamanio(), r.sha(), PaqueteXlsx.MAXIMO_COMPRIMIDO, () -> daniada(r));
	}

	private static ExcepcionNegocio daniada(Registro r) {
		LOG.error("El archivo guardado de la plantilla {} no coincide con el que se cargó", r.id());
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "PLANTILLA_DANIADA", "El archivo guardado de la plantilla no coincide con el que se cargó.");
	}
}
