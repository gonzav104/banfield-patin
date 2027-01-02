package com.banfieldpatin.backend.ficha;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.documentos.ChecklistDocumentalService;
import com.banfieldpatin.backend.documentos.EstadoRequisito;
import com.banfieldpatin.backend.documentos.apto.AptoFisicoService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/** Read-only composition of the existing calculations; it never re-implements a state rule. */
@Service
public class ResumenDeportistaService {

	private final JdbcClient jdbc;
	private final ChecklistDocumentalService checklist;
	private final AptoFisicoService aptos;
	private final EmpadronamientoPropiedades empadronamiento;
	private final CompetenciasPropiedades competencias;
	private final boolean documentos;

	public ResumenDeportistaService(JdbcClient jdbc, ChecklistDocumentalService checklist, AptoFisicoService aptos,
			EmpadronamientoPropiedades empadronamiento, CompetenciasPropiedades competencias,
			@Value("${banfield.documentos.storage.habilitado:false}") boolean documentos) {
		this.jdbc = jdbc;
		this.checklist = checklist;
		this.aptos = aptos;
		this.empadronamiento = empadronamiento;
		this.competencias = competencias;
		this.documentos = documentos;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ResumenDeportista consultar(UsuarioAutenticado admin, UUID deportistaId, UUID temporadaId) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		UUID escuela = admin.escuelaId();
		if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM gestion_patin.deportista WHERE id = :d AND escuela_id = :e)")
				.param("d", deportistaId).param("e", escuela).query(Boolean.class).single()) {
			throw new ExcepcionNegocio(HttpStatus.NOT_FOUND, "DEPORTISTA_NO_ENCONTRADO", "No se encontró el deportista.");
		}
		List<ResumenDeportista.TemporadaResumen> temporadas = jdbc
				.sql("SELECT id, anio, activa FROM gestion_patin.temporada WHERE escuela_id = :e ORDER BY anio DESC")
				.param("e", escuela).query((rs, n) -> new ResumenDeportista.TemporadaResumen(rs.getObject("id", UUID.class),
						rs.getInt("anio"), rs.getBoolean("activa")))
				.list();
		ResumenDeportista.TemporadaResumen elegida = temporadas.stream()
				.filter(t -> temporadaId == null ? t.activa() : t.id().equals(temporadaId)).findFirst().orElse(null);
		if (elegida == null && temporadaId != null) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
		int familias = jdbc.sql("""
				SELECT count(*) FROM gestion_patin.familia_deportista
				WHERE escuela_id = :e AND deportista_id = :d AND estado = 'ACTIVO'
				""").param("e", escuela).param("d", deportistaId).query(Integer.class).single();
		return new ResumenDeportista(deportistaId, temporadas, elegida == null ? null : elegida.id(), familias,
				elegida == null ? null : deportivo(escuela, deportistaId, elegida.id()),
				documentos ? documentacion(admin, deportistaId) : null,
				documentos && elegida != null ? aptos.consultar(admin, deportistaId, elegida.id()).estado().name() : null,
				elegida == null ? null : tramiteVisible(escuela, deportistaId, elegida.id()),
				elegida == null ? null : participacionesVisibles(escuela, deportistaId, elegida.id()));
	}

	/** With the module off only what already happened is shown (M14). */
	private String tramiteVisible(UUID escuela, UUID deportista, UUID temporada) {
		if (empadronamiento.habilitado()) {
			return tramite(escuela, deportista, temporada);
		}
		if (!puedeLeer("gestion_patin.empadronamiento")) {
			return null;
		}
		var estado = tramite(escuela, deportista, temporada);
		return "SIN_TRAMITE".equals(estado) ? null : estado;
	}

	private List<ResumenDeportista.Participacion> participacionesVisibles(UUID escuela, UUID deportista, UUID temporada) {
		if (competencias.habilitado()) {
			return participaciones(escuela, deportista, temporada);
		}
		if (!puedeLeer("gestion_patin.inscripcion_competencia")) {
			return null;
		}
		var anteriores = participaciones(escuela, deportista, temporada);
		return anteriores.isEmpty() ? null : anteriores;
	}

	/** Asked beforehand: a module never switched on may have no grant, and a refused query would void the whole read. */
	private boolean puedeLeer(String tabla) {
		return jdbc.sql("SELECT has_table_privilege(:tabla, 'SELECT')").param("tabla", tabla).query(Boolean.class).single();
	}

	private ResumenDeportista.Deportivo deportivo(UUID escuela, UUID deportista, UUID temporada) {
		return jdbc.sql("""
				SELECT estado_deportivo, categoria FROM gestion_patin.deportista_temporada
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t
				""").param("e", escuela).param("d", deportista).param("t", temporada).query(
				(rs, n) -> new ResumenDeportista.Deportivo(rs.getString("estado_deportivo"), rs.getString("categoria")))
				.optional().orElse(null);
	}

	private ResumenDeportista.Documentacion documentacion(UsuarioAutenticado admin, UUID deportista) {
		var requisitos = checklist.deportista(admin, deportista).requisitos();
		java.util.function.Function<EstadoRequisito, Integer> contar = estado -> (int) requisitos.stream()
				.filter(r -> r.estado() == estado).count();
		return new ResumenDeportista.Documentacion(contar.apply(EstadoRequisito.CUMPLIDO), requisitos.size(),
				contar.apply(EstadoRequisito.EN_REVISION), contar.apply(EstadoRequisito.OBSERVADO),
				contar.apply(EstadoRequisito.FALTA));
	}

	private String tramite(UUID escuela, UUID deportista, UUID temporada) {
		return jdbc.sql("""
				SELECT estado FROM gestion_patin.empadronamiento
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t
				""").param("e", escuela).param("d", deportista).param("t", temporada).query(String.class).optional()
				.orElse("SIN_TRAMITE");
	}

	private List<ResumenDeportista.Participacion> participaciones(UUID escuela, UUID deportista, UUID temporada) {
		return jdbc.sql("""
				SELECT c.id, c.nombre, c.fecha, c.estado, i.estado AS respuesta, i.desconvocado_en IS NOT NULL AS desconvocado
				FROM gestion_patin.inscripcion_competencia i
				JOIN gestion_patin.competencia c ON c.id = i.competencia_id AND c.escuela_id = i.escuela_id
				WHERE i.escuela_id = :e AND i.deportista_id = :d AND c.temporada_id = :t
				ORDER BY c.fecha DESC, c.id
				""").param("e", escuela).param("d", deportista).param("t", temporada)
				.query((rs, n) -> new ResumenDeportista.Participacion(rs.getObject("id", UUID.class), rs.getString("nombre"),
						rs.getObject("fecha", LocalDate.class), rs.getString("estado"), rs.getString("respuesta"),
						rs.getBoolean("desconvocado")))
				.list();
	}
}
