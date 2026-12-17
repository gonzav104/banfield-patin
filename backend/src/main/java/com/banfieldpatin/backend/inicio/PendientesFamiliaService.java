package com.banfieldpatin.backend.inicio;

import java.util.ArrayList;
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
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

@Service
public class PendientesFamiliaService {

	private final JdbcClient jdbc;
	private final ChecklistDocumentalService checklist;
	private final AptoFisicoService aptos;
	private final CompetenciasPropiedades competencias;
	private final boolean carga;

	public PendientesFamiliaService(JdbcClient jdbc, ChecklistDocumentalService checklist, AptoFisicoService aptos,
			CompetenciasPropiedades competencias, @Value("${banfield.documentos.carga.habilitada:false}") boolean carga) {
		this.jdbc = jdbc;
		this.checklist = checklist;
		this.aptos = aptos;
		this.competencias = competencias;
		this.carga = carga;
	}

	private record Atleta(UUID id, String nombre, String apellido) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public PendientesFamilia consultar(UsuarioAutenticado usuario) {
		if (usuario.rol() != Rol.FAMILIA) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		boolean habilitado = carga || competencias.habilitado();
		if (!habilitado || usuario.familiaId() == null) {
			return new PendientesFamilia(habilitado, List.of());
		}
		List<Atleta> atletas = jdbc.sql("""
				SELECT d.id, d.nombre, d.apellido
				FROM gestion_patin.familia_deportista fd
				JOIN gestion_patin.familia f ON f.id = fd.familia_id AND f.escuela_id = fd.escuela_id AND f.activa
				JOIN gestion_patin.deportista d ON d.id = fd.deportista_id AND d.escuela_id = fd.escuela_id AND d.activo
				WHERE fd.escuela_id = :e AND fd.familia_id = :f AND fd.estado = 'ACTIVO'
				ORDER BY lower(d.apellido), lower(d.nombre), d.id
				""").param("e", usuario.escuelaId()).param("f", usuario.familiaId())
				.query((rs, n) -> new Atleta(rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("apellido")))
				.list();
		UUID temporada = jdbc.sql("SELECT id FROM gestion_patin.temporada WHERE escuela_id = :e AND activa")
				.param("e", usuario.escuelaId()).query(UUID.class).optional().orElse(null);
		var conTareas = new ArrayList<PendientesFamilia.DeportistaPendiente>();
		for (Atleta atleta : atletas) {
			var tareas = new ArrayList<PendientesFamilia.Tarea>();
			if (carga) {
				documentos(usuario, atleta.id(), temporada, tareas);
			}
			if (competencias.habilitado()) {
				sinResponder(usuario.escuelaId(), atleta.id(), tareas);
			}
			if (!tareas.isEmpty()) {
				conTareas.add(new PendientesFamilia.DeportistaPendiente(atleta.id(), atleta.nombre(), atleta.apellido(), tareas));
			}
		}
		return new PendientesFamilia(true, conTareas);
	}

	private void documentos(UsuarioAutenticado usuario, UUID atleta, UUID temporada, List<PendientesFamilia.Tarea> tareas) {
		for (var requisito : checklist.deportista(usuario, atleta).requisitos()) {
			if (requisito.estado() == EstadoRequisito.FALTA) {
				tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.DOCUMENTO_FALTANTE, requisito.tipo().name()));
			} else if (requisito.estado() == EstadoRequisito.OBSERVADO) {
				tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.DOCUMENTO_OBSERVADO, requisito.tipo().name()));
			}
		}
		// Without a sports row in the active season the portal offers no upload for it: the club has to add it first.
		if (temporada == null || !inscriptoEn(usuario.escuelaId(), atleta, temporada)) {
			return;
		}
		EstadoApto estado = aptos.consultar(usuario, atleta, temporada).estado();
		// An apto under review waits for the club, not for the family.
		if (estado != EstadoApto.CUMPLIDO && estado != EstadoApto.EN_REVISION) {
			tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.APTO_PENDIENTE, estado.name()));
		}
	}

	private boolean inscriptoEn(UUID escuela, UUID atleta, UUID temporada) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.deportista_temporada
				WHERE escuela_id = :e AND deportista_id = :d AND temporada_id = :t)
				""").param("e", escuela).param("d", atleta).param("t", temporada).query(Boolean.class).single();
	}

	/** Same conditions under which the portal lets the family answer. */
	private void sinResponder(UUID escuela, UUID atleta, List<PendientesFamilia.Tarea> tareas) {
		jdbc.sql("""
				SELECT c.nombre
				FROM gestion_patin.inscripcion_competencia i
				JOIN gestion_patin.competencia c ON c.id = i.competencia_id AND c.escuela_id = i.escuela_id
				WHERE i.escuela_id = :e AND i.deportista_id = :d AND i.desconvocado_en IS NULL AND i.estado = 'SIN_RESPONDER'
				  AND c.estado = 'ABIERTA' AND c.publicada_en IS NOT NULL AND clock_timestamp() <= c.fecha_limite_confirmacion
				ORDER BY c.fecha_limite_confirmacion, c.id
				""").param("e", escuela).param("d", atleta).query(String.class).list().forEach(nombre -> tareas
				.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.COMPETENCIA_SIN_RESPONDER, nombre)));
	}
}
