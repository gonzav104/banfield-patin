package com.banfieldpatin.backend.inicio;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.documentos.CatalogoRequisitosDocumentales;
import com.banfieldpatin.backend.documentos.DocumentoMetadatos;
import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.EstadoRequisito;
import com.banfieldpatin.backend.documentos.RequisitoDocumental;
import com.banfieldpatin.backend.documentos.TipoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.portal.empadronamiento.EstadoTramiteDeFamilia;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * FAMILIA home (RF-24). Every query is scoped by the school and family of the session, and there is a fixed number of them
 * however many athletes the family has. The state rules are the ones of the screens it links to
 * ({@link CatalogoRequisitosDocumentales}, {@link CalculadoraEstadoApto}).
 */
@Service
public class PendientesFamiliaService {

	private final JdbcClient jdbc;
	private final CompetenciasPropiedades competencias;
	private final EmpadronamientoPropiedades empadronamiento;
	private final boolean carga;
	private final boolean documentos;
	private final Clock reloj;

	public PendientesFamiliaService(JdbcClient jdbc, CompetenciasPropiedades competencias,
			EmpadronamientoPropiedades empadronamiento,
			@Value("${banfield.documentos.carga.habilitada:false}") boolean carga,
			@Value("${banfield.documentos.storage.habilitado:false}") boolean almacenamiento, Clock reloj) {
		this.jdbc = jdbc;
		this.competencias = competencias;
		this.empadronamiento = empadronamiento;
		this.carga = carga;
		this.documentos = carga || almacenamiento;
		this.reloj = reloj;
	}

	private record Convocatoria(UUID competencia, String nombre) {
	}

	private record Atleta(UUID id, String nombre, String apellido) {
	}

	private record Temporada(UUID id, int anio) {
	}

	private record Fila<T>(UUID deportista, T valor) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public PendientesFamilia consultar(UsuarioAutenticado usuario) {
		if (usuario.rol() != Rol.FAMILIA) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
		boolean habilitado = carga || competencias.habilitado();
		if (usuario.familiaId() == null || !(habilitado || documentos || empadronamiento.habilitado())) {
			return new PendientesFamilia(habilitado, List.of(), List.of());
		}
		UUID escuela = usuario.escuelaId();
		List<Atleta> atletas = jdbc.sql("""
				SELECT d.id, d.nombre, d.apellido
				FROM gestion_patin.familia_deportista fd
				JOIN gestion_patin.familia f ON f.id = fd.familia_id AND f.escuela_id = fd.escuela_id AND f.activa
				JOIN gestion_patin.deportista d ON d.id = fd.deportista_id AND d.escuela_id = fd.escuela_id AND d.activo
				WHERE fd.escuela_id = :e AND fd.familia_id = :f AND fd.estado = 'ACTIVO'
				ORDER BY lower(d.apellido), lower(d.nombre), d.id
				""").param("e", escuela).param("f", usuario.familiaId())
				.query((rs, n) -> new Atleta(rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("apellido")))
				.list();
		if (atletas.isEmpty()) {
			return new PendientesFamilia(habilitado, List.of(), List.of());
		}
		// Every query below is restricted to these ids: the family's own, active athletes.
		List<UUID> ids = atletas.stream().map(Atleta::id).toList();
		Temporada temporada = jdbc.sql("SELECT id, anio FROM gestion_patin.temporada WHERE escuela_id = :e AND activa")
				.param("e", escuela).query((rs, n) -> new Temporada(rs.getObject("id", UUID.class), rs.getInt("anio")))
				.optional().orElse(null);
		Set<UUID> inscriptos = temporada == null ? Set.of() : inscriptos(escuela, temporada.id(), ids);
		Map<UUID, List<RequisitoDocumental>> dni = documentos ? dni(escuela, ids) : Map.of();
		Map<UUID, EstadoApto> aptos = documentos && temporada != null ? aptos(escuela, temporada, ids, inscriptos) : Map.of();
		Map<UUID, EstadoTramiteDeFamilia> tramites = empadronamiento.habilitado() && temporada != null
				? tramites(escuela, temporada.id(), ids, inscriptos)
				: Map.of();
		Map<UUID, List<Convocatoria>> sinResponder = competencias.habilitado() ? sinResponder(escuela, ids) : Map.of();

		var conTareas = new ArrayList<PendientesFamilia.DeportistaPendiente>();
		var estados = new ArrayList<PendientesFamilia.EstadoDeportista>();
		for (Atleta atleta : atletas) {
			var requisitos = dni.getOrDefault(atleta.id(), List.of());
			EstadoApto apto = aptos.get(atleta.id());
			estados.add(new PendientesFamilia.EstadoDeportista(atleta.id(), peor(requisitos), apto,
					tramites.get(atleta.id())));
			var tareas = new ArrayList<PendientesFamilia.Tarea>();
			if (carga) {
				tareasDocumentales(requisitos, apto, tareas);
			}
			sinResponder.getOrDefault(atleta.id(), List.of()).forEach(abierta -> tareas
					.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.COMPETENCIA_SIN_RESPONDER, abierta.nombre(),
							abierta.competencia())));
			if (!tareas.isEmpty()) {
				conTareas.add(new PendientesFamilia.DeportistaPendiente(atleta.id(), atleta.nombre(), atleta.apellido(), tareas));
			}
		}
		return new PendientesFamilia(habilitado, habilitado ? conTareas : List.of(), estados);
	}

	private static void tareasDocumentales(List<RequisitoDocumental> requisitos, EstadoApto apto,
			List<PendientesFamilia.Tarea> tareas) {
		for (var requisito : requisitos) {
			if (requisito.estado() == EstadoRequisito.FALTA) {
				tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.DOCUMENTO_FALTANTE, requisito.tipo().name()));
			} else if (requisito.estado() == EstadoRequisito.OBSERVADO) {
				tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.DOCUMENTO_OBSERVADO, requisito.tipo().name()));
			}
		}
		// {@code null}: no sports row in the active season, so the portal offers no upload for it. An apto under review waits
		// for the club, not for the family.
		if (apto != null && apto != EstadoApto.CUMPLIDO && apto != EstadoApto.EN_REVISION) {
			tareas.add(new PendientesFamilia.Tarea(PendientesFamilia.Tipo.APTO_PENDIENTE, apto.name()));
		}
	}

	private static EstadoRequisito peor(List<RequisitoDocumental> requisitos) {
		for (var estado : List.of(EstadoRequisito.OBSERVADO, EstadoRequisito.FALTA, EstadoRequisito.EN_REVISION)) {
			if (requisitos.stream().anyMatch(r -> r.estado() == estado)) {
				return estado;
			}
		}
		return requisitos.isEmpty() ? null : EstadoRequisito.CUMPLIDO;
	}

	private Set<UUID> inscriptos(UUID escuela, UUID temporada, List<UUID> ids) {
		return Set.copyOf(jdbc.sql("""
				SELECT deportista_id FROM gestion_patin.deportista_temporada
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids)
				""").param("e", escuela).param("t", temporada).param("ids", ids).query(UUID.class).list());
	}

	/** The observation reason is not read: the home only shows states. */
	private Map<UUID, List<RequisitoDocumental>> dni(UUID escuela, List<UUID> ids) {
		List<String> tipos = CatalogoRequisitosDocumentales.DNI_DEPORTISTA.stream().map(Enum::name).toList();
		Map<UUID, List<DocumentoMetadatos>> vigentes = jdbc.sql("""
				SELECT id, deportista_id, tipo, estado, creado_en
				FROM gestion_patin.documento
				WHERE escuela_id = :e AND deportista_id IN (:ids) AND vigente AND tipo::text IN (:tipos)
				""").param("e", escuela).param("ids", ids).param("tipos", tipos)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						new DocumentoMetadatos(rs.getObject("id", UUID.class), TipoDocumento.valueOf(rs.getString("tipo")),
								EstadoDocumento.valueOf(rs.getString("estado")), null,
								rs.getObject("creado_en", java.time.OffsetDateTime.class).toInstant(), true, null, null)))
				.list().stream()
				.collect(Collectors.groupingBy(Fila::deportista, Collectors.mapping(Fila::valor, Collectors.toList())));
		return ids.stream().collect(Collectors.toMap(Function.identity(),
				id -> CatalogoRequisitosDocumentales.calcular(id, vigentes.getOrDefault(id, List.of())).requisitos()));
	}

	private Map<UUID, EstadoApto> aptos(UUID escuela, Temporada temporada, List<UUID> ids, Set<UUID> inscriptos) {
		Map<UUID, EstadoDocumento> vigentes = jdbc.sql("""
				SELECT deportista_id, estado
				FROM gestion_patin.documento
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids) AND tipo = 'APTO_FISICO' AND vigente
				""").param("e", escuela).param("t", temporada.id()).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						EstadoDocumento.valueOf(rs.getString("estado"))))
				.list().stream().collect(Collectors.toMap(Fila::deportista, Fila::valor));
		var vigencia = ReglaVigenciaApto.paraTemporada(temporada.anio());
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		return inscriptos.stream().collect(Collectors.toMap(Function.identity(),
				id -> CalculadoraEstadoApto.calcular(vigentes.get(id), vigencia, hoy)));
	}

	private Map<UUID, EstadoTramiteDeFamilia> tramites(UUID escuela, UUID temporada, List<UUID> ids, Set<UUID> inscriptos) {
		Map<UUID, EstadoTramiteDeFamilia> abiertos = jdbc.sql("""
				SELECT deportista_id, estado
				FROM gestion_patin.empadronamiento
				WHERE escuela_id = :e AND temporada_id = :t AND deportista_id IN (:ids)
				""").param("e", escuela).param("t", temporada).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						EstadoTramiteDeFamilia.valueOf(rs.getString("estado"))))
				.list().stream().collect(Collectors.toMap(Fila::deportista, Fila::valor));
		return inscriptos.stream().collect(Collectors.toMap(Function.identity(),
				id -> abiertos.getOrDefault(id, EstadoTramiteDeFamilia.SIN_INICIAR)));
	}

	/** Same conditions under which the portal lets the family answer. */
	private Map<UUID, List<Convocatoria>> sinResponder(UUID escuela, List<UUID> ids) {
		return jdbc.sql("""
				SELECT i.deportista_id, c.id AS competencia_id, c.nombre
				FROM gestion_patin.inscripcion_competencia i
				JOIN gestion_patin.competencia c ON c.id = i.competencia_id AND c.escuela_id = i.escuela_id
				WHERE i.escuela_id = :e AND i.deportista_id IN (:ids) AND i.desconvocado_en IS NULL AND i.estado = 'SIN_RESPONDER'
				  AND c.estado = 'ABIERTA' AND c.publicada_en IS NOT NULL AND clock_timestamp() <= c.fecha_limite_confirmacion
				ORDER BY c.fecha_limite_confirmacion, c.id
				""").param("e", escuela).param("ids", ids)
				.query((rs, n) -> new Fila<>(rs.getObject("deportista_id", UUID.class),
						new Convocatoria(rs.getObject("competencia_id", UUID.class), rs.getString("nombre")))).list()
				.stream().collect(Collectors.groupingBy(Fila::deportista, Collectors.mapping(Fila::valor, Collectors.toList())));
	}
}
