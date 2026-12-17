package com.banfieldpatin.backend.empadronamiento.panel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.Busqueda;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.EnmascaradoDni;
import com.banfieldpatin.backend.empadronamiento.EstadoEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.panel.dto.FilaPanelEmpadronamiento;
import com.banfieldpatin.backend.empadronamiento.panel.dto.PanelEmpadronamiento;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Panel de empadronamiento (U22-5, T5-1): lectura solo ADMIN, sin bandera (como el resto de las lecturas). La población es el
 * padrón interno de la temporada con el deportista activo. Todo sale de dos consultas (conteos y página) con joins: sin N+1.
 */
@Service
public class PanelEmpadronamientoService {

	static final String SIN_TRAMITE = "SIN_TRAMITE";

	private final JdbcClient jdbc;

	public PanelEmpadronamientoService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public PanelEmpadronamiento consultar(UsuarioAutenticado admin, UUID temporadaId, String estadoTramite, String busqueda,
			Pageable pageable) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
		UUID escuela = admin.escuelaId();
		boolean temporada = jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :e)")
				.param("id", temporadaId).param("e", escuela).query(Boolean.class).single();
		if (!temporada) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
		String filtro = filtroDe(estadoTramite);
		String patron = Busqueda.patronLike(busqueda);
		String digitos = Busqueda.digitos(busqueda);

		Map<String, Long> conteos = new LinkedHashMap<>();
		conteos.put(SIN_TRAMITE, 0L);
		for (EstadoEmpadronamiento e : EstadoEmpadronamiento.values()) {
			conteos.put(e.name(), 0L);
		}
		jdbc.sql("SELECT COALESCE(e.estado, 'SIN_TRAMITE') AS estado, count(*) AS total " + DESDE + CONDICION_BUSQUEDA
				+ " GROUP BY 1").param("escuela", escuela).param("temporada", temporadaId).param("busqueda", patron)
				.param("dni", digitos).query((rs, n) -> {
					conteos.put(rs.getString("estado"), rs.getLong("total"));
					return null;
				}).list();

		long total = jdbc.sql("SELECT count(*) " + DESDE + CONDICION_BUSQUEDA + CONDICION_ESTADO)
				.param("escuela", escuela).param("temporada", temporadaId).param("busqueda", patron).param("dni", digitos)
				.param("estado", filtro).query(Long.class).single();
		List<FilaPanelEmpadronamiento> filas = jdbc.sql("""
				SELECT d.id, d.nombre, d.apellido, d.dni, dt.categoria, COALESCE(e.estado, 'SIN_TRAMITE') AS estado,
				       lv.tipo AS licencia_tipo, lv.situacion AS licencia_situacion,
				       EXISTS (SELECT 1 FROM gestion_patin.licencia lr
				               WHERE lr.escuela_id = dt.escuela_id AND lr.deportista_id = d.id AND lr.temporada_id = dt.temporada_id
				                 AND lr.situacion = 'PENDIENTE_REEMPLAZO') AS cambio
				""" + DESDE + CONDICION_BUSQUEDA + CONDICION_ESTADO + """
				 ORDER BY lower(d.apellido), lower(d.nombre), d.id
				 LIMIT :limite OFFSET :desde
				""").param("escuela", escuela).param("temporada", temporadaId).param("busqueda", patron).param("dni", digitos)
				.param("estado", filtro).param("limite", pageable.getPageSize()).param("desde", pageable.getOffset())
				.query((rs, n) -> new FilaPanelEmpadronamiento(rs.getObject("id", UUID.class), rs.getString("nombre"),
						rs.getString("apellido"), EnmascaradoDni.de(rs.getString("dni")), rs.getString("categoria"),
						rs.getString("estado"), rs.getString("licencia_tipo"), rs.getString("licencia_situacion"),
						rs.getBoolean("cambio")))
				.list();
		return new PanelEmpadronamiento(temporadaId, conteos,
				new Pagina<>(filas, pageable.getPageNumber(), pageable.getPageSize(), total));
	}

	private static final String DESDE = """
			 FROM gestion_patin.deportista_temporada dt
			 JOIN gestion_patin.deportista d ON d.id = dt.deportista_id AND d.escuela_id = dt.escuela_id
			 LEFT JOIN gestion_patin.empadronamiento e
			        ON e.deportista_id = d.id AND e.temporada_id = dt.temporada_id AND e.escuela_id = dt.escuela_id
			 LEFT JOIN gestion_patin.licencia lv
			        ON lv.deportista_id = d.id AND lv.temporada_id = dt.temporada_id AND lv.escuela_id = dt.escuela_id
			       AND lv.situacion = 'VIGENTE'
			 WHERE dt.escuela_id = :escuela AND dt.temporada_id = :temporada AND d.activo
			""";

	private static final String CONDICION_BUSQUEDA = """
			  AND (:busqueda = ''
			       OR lower(d.apellido) LIKE lower(concat('%', :busqueda, '%')) ESCAPE '!'
			       OR lower(d.nombre) LIKE lower(concat('%', :busqueda, '%')) ESCAPE '!'
			       OR lower(concat(d.nombre, ' ', d.apellido)) LIKE lower(concat('%', :busqueda, '%')) ESCAPE '!'
			       OR lower(concat(d.apellido, ' ', d.nombre)) LIKE lower(concat('%', :busqueda, '%')) ESCAPE '!'
			       OR (:dni <> '' AND d.dni LIKE concat(:dni, '%')))
			""";

	private static final String SIN_TERMINAR = "SIN_TERMINAR";

	private static final String CONDICION_ESTADO = " AND (:estado = 'TODOS' OR COALESCE(e.estado, 'SIN_TRAMITE') = :estado "
			+ "OR (:estado = 'SIN_TERMINAR' AND COALESCE(e.estado, 'SIN_TRAMITE') <> 'EMPADRONADO')) ";

	/** Ausente, en blanco o "TODOS" = sin filtro; {@code SIN_TRAMITE} o un estado del trámite; otro valor da 400. */
	private static String filtroDe(String valor) {
		if (valor == null || valor.isBlank() || valor.equals("TODOS")) {
			return "TODOS";
		}
		if (valor.equals(SIN_TRAMITE) || valor.equals(SIN_TERMINAR)) {
			return valor;
		}
		try {
			return EstadoEmpadronamiento.valueOf(valor).name();
		} catch (IllegalArgumentException e) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "La solicitud no es válida.");
		}
	}
}
