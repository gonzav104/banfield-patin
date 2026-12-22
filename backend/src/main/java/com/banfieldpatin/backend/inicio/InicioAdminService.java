package com.banfieldpatin.backend.inicio;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.documentos.DocumentoPendienteService;
import com.banfieldpatin.backend.documentos.EstadoDocumento;
import com.banfieldpatin.backend.documentos.apto.CalculadoraEstadoApto;
import com.banfieldpatin.backend.documentos.apto.EstadoApto;
import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.PendientesSolicitudesAdmin;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;

@Service
public class InicioAdminService {

	private final JdbcClient jdbc;
	private final DocumentoPendienteService pendientes;
	private final PendientesSolicitudesAdmin solicitudes;
	private final EmpadronamientoPropiedades empadronamiento;
	private final CompetenciasPropiedades competencias;
	private final boolean documentos;
	private final Clock reloj;

	public InicioAdminService(JdbcClient jdbc, DocumentoPendienteService pendientes,
			EmpadronamientoPropiedades empadronamiento, CompetenciasPropiedades competencias,
			PendientesSolicitudesAdmin solicitudes,
			@Value("${banfield.documentos.storage.habilitado:false}") boolean documentos, Clock reloj) {
		this.jdbc = jdbc;
		this.pendientes = pendientes;
		this.empadronamiento = empadronamiento;
		this.competencias = competencias;
		this.solicitudes = solicitudes;
		this.documentos = documentos;
		this.reloj = reloj;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public InicioAdmin consultar(UsuarioAutenticado admin) {
		exigirAdmin(admin);
		UUID escuela = admin.escuelaId();
		long activos = jdbc.sql("SELECT count(*) FROM gestion_patin.deportista WHERE escuela_id = :e AND activo")
				.param("e", escuela).query(Long.class).single();
		InicioAdmin.TemporadaInicio temporada = activa(escuela);
		Long porRevisar = documentos ? pendientes.listar(admin, null, PageRequest.of(0, 1)).totalElementos() : null;
		Long aptos = documentos && temporada != null ? (long) aptosDe(escuela, temporada).size() : null;
		InicioAdmin.EmpadronamientosPorEstado porEstado = empadronamiento.habilitado() && temporada != null
				? porEstado(escuela, temporada.id())
				: null;
		long familias = jdbc.sql("SELECT count(*) FROM gestion_patin.familia WHERE escuela_id = :e AND activa")
				.param("e", escuela).query(Long.class).single();
		return new InicioAdmin(activos, temporada, porRevisar, aptos, porEstado == null ? null : porEstado.sinTerminar(),
				competencias.habilitado() ? new InicioAdmin.Competencias(proxima(escuela)) : null,
				solicitudes.contar(escuela), familias, porEstado);
	}

	/** Active athletes whose medical clearance for the active season is not fulfilled; empty when documents are off. */
	@Transactional(readOnly = true)
	public Pagina<AptoPendiente> aptosPendientes(UsuarioAutenticado admin, Pageable pagina) {
		exigirAdmin(admin);
		InicioAdmin.TemporadaInicio temporada = activa(admin.escuelaId());
		List<AptoPendiente> todos = documentos && temporada != null ? aptosDe(admin.escuelaId(), temporada) : List.of();
		int desde = (int) Math.min(pagina.getOffset(), todos.size());
		int hasta = Math.min(desde + pagina.getPageSize(), todos.size());
		return new Pagina<>(todos.subList(desde, hasta), pagina.getPageNumber(), pagina.getPageSize(), todos.size());
	}

	private static void exigirAdmin(UsuarioAutenticado usuario) {
		if (usuario.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado.");
		}
	}

	private InicioAdmin.TemporadaInicio activa(UUID escuela) {
		return jdbc.sql("SELECT id, anio FROM gestion_patin.temporada WHERE escuela_id = :e AND activa").param("e", escuela)
				.query((rs, n) -> new InicioAdmin.TemporadaInicio(rs.getObject("id", UUID.class), rs.getInt("anio"))).optional()
				.orElse(null);
	}

	/** One query; the state rule stays in {@link CalculadoraEstadoApto}. */
	private List<AptoPendiente> aptosDe(UUID escuela, InicioAdmin.TemporadaInicio temporada) {
		var vigencia = ReglaVigenciaApto.paraTemporada(temporada.anio());
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		return jdbc.sql("""
				SELECT d.id, d.nombre, d.apellido, doc.estado
				FROM gestion_patin.deportista d
				LEFT JOIN gestion_patin.documento doc ON doc.escuela_id = d.escuela_id AND doc.deportista_id = d.id
				     AND doc.temporada_id = :t AND doc.tipo = 'APTO_FISICO' AND doc.vigente
				WHERE d.escuela_id = :e AND d.activo
				ORDER BY lower(d.apellido), lower(d.nombre), d.id
				""").param("e", escuela).param("t", temporada.id()).query((rs, n) -> {
					String documento = rs.getString("estado");
					EstadoApto estado = CalculadoraEstadoApto.calcular(
							documento == null ? null : EstadoDocumento.valueOf(documento), vigencia, hoy);
					return new AptoPendiente(rs.getObject("id", UUID.class), rs.getString("nombre"),
							rs.getString("apellido"), estado.name());
				}).list().stream().filter(a -> !a.estado().equals(EstadoApto.CUMPLIDO.name())).toList();
	}

	/** Same population as the enrollment panel, so the numbers match the list they open. One query. */
	private InicioAdmin.EmpadronamientosPorEstado porEstado(UUID escuela, UUID temporada) {
		Map<String, Long> cuentas = new HashMap<>();
		jdbc.sql("""
				SELECT COALESCE(e.estado::text, 'SIN_TRAMITE') AS estado, count(*) AS cantidad
				FROM gestion_patin.deportista_temporada dt
				JOIN gestion_patin.deportista d ON d.id = dt.deportista_id AND d.escuela_id = dt.escuela_id
				LEFT JOIN gestion_patin.empadronamiento e
				     ON e.deportista_id = d.id AND e.temporada_id = dt.temporada_id AND e.escuela_id = dt.escuela_id
				WHERE dt.escuela_id = :e AND dt.temporada_id = :t AND d.activo
				GROUP BY 1
				""").param("e", escuela).param("t", temporada)
				.query(rs -> {
					cuentas.put(rs.getString("estado"), rs.getLong("cantidad"));
				});
		Function<String, Long> de = estado -> cuentas.getOrDefault(estado, 0L);
		return new InicioAdmin.EmpadronamientosPorEstado(de.apply("SIN_TRAMITE"), de.apply("PENDIENTE"),
				de.apply("LISTO_PARA_PRESENTAR"), de.apply("PRESENTADO"), de.apply("EMPADRONADO"), de.apply("OBSERVADO"));
	}

	private InicioAdmin.Proxima proxima(UUID escuela) {
		LocalDate hoy = LocalDate.now(reloj.withZone(ReglaVigenciaApto.ZONA));
		return jdbc.sql("""
				SELECT c.id, c.nombre, c.fecha, c.fecha_limite_confirmacion,
				       (SELECT count(*) FROM gestion_patin.inscripcion_competencia i
				        WHERE i.escuela_id = c.escuela_id AND i.competencia_id = c.id
				          AND i.desconvocado_en IS NULL AND i.estado = 'SIN_RESPONDER') AS sin_responder
				FROM gestion_patin.competencia c
				WHERE c.escuela_id = :e AND c.estado IN ('ABIERTA', 'CERRADA') AND c.fecha >= :hoy
				ORDER BY c.fecha, c.id
				LIMIT 1
				""").param("e", escuela).param("hoy", hoy).query((rs, n) -> new InicioAdmin.Proxima(
						rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getObject("fecha", LocalDate.class),
						rs.getLong("sin_responder"),
						rs.getObject("fecha_limite_confirmacion", OffsetDateTime.class).toInstant()))
				.optional().orElse(null);
	}
}
