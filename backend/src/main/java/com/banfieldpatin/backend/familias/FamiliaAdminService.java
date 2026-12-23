package com.banfieldpatin.backend.familias;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.FiltroEstado;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.dto.FamiliaAdminResumen;
import com.banfieldpatin.backend.familias.dto.FamiliaDetalle;
import com.banfieldpatin.backend.familias.dto.FamiliaActualizacion;
import com.banfieldpatin.backend.familias.dto.FamiliaSolicitud;
import com.banfieldpatin.backend.familias.dto.IntegranteFamilia;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.banfieldpatin.backend.familias.tutores.ConteoTutores;
import com.banfieldpatin.backend.familias.tutores.NombreTutor;
import com.banfieldpatin.backend.familias.tutores.TutorRepository;
import com.banfieldpatin.backend.familias.tutores.dto.TutorResumen;
import com.banfieldpatin.backend.familias.vinculos.ConteoVinculos;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.NombreDeportista;
import com.banfieldpatin.backend.familias.responsables.CierreVigenciasTutor;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Gestion administrativa de familias. La escuela y el actor salen siempre del JWT ({@link UsuarioAutenticado}); un id
 * de otra escuela es indistinguible de uno inexistente (mismo 404). La baja cierra las vigencias de tutores; activar/desactivar no modifica
 * tutores, vinculos, deportistas, usuarios ni invitaciones. La auditoria se escribe en la transaccion del cambio y
 * solo cuando hubo un cambio real (las llamadas idempotentes no escriben nada).
 */
@Service
public class FamiliaAdminService {

	private static final String RECURSO = "FAMILIA";

	private final FamiliaRepository familias;
	private final TutorRepository tutores;
	private final FamiliaDeportistaRepository vinculos;
	private final AuditoriaService auditoria;
	private final EntityManager em;
	private final CierreVigenciasTutor cierres;

	public FamiliaAdminService(FamiliaRepository familias, TutorRepository tutores,
			FamiliaDeportistaRepository vinculos, AuditoriaService auditoria, EntityManager em,
			CierreVigenciasTutor cierres) {
		this.familias = familias;
		this.tutores = tutores;
		this.vinculos = vinculos;
		this.auditoria = auditoria;
		this.em = em;
		this.cierres = cierres;
	}

	public static ExcepcionNegocio familiaNoEncontrada() {
		return new ExcepcionNegocio(HttpStatus.NOT_FOUND, "FAMILIA_NO_ENCONTRADA", "La familia no existe.");
	}

	/** La familia esta inactiva: se rechazan las altas y ediciones que dependen de ella (tutores, vinculos). */
	public static ExcepcionNegocio familiaInactiva() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "FAMILIA_INACTIVA",
				"La familia esta inactiva. Reactivala para realizar esta operacion.");
	}

	/**
	 * Las cantidades salen de UNA consulta agrupada cada una para toda la pagina (sin N+1; ninguna si la pagina esta
	 * vacia): tutores de la familia y deportistas ACTIVOS con vinculo ACTIVO (los vinculos no activos y los deportistas
	 * inactivos no cuentan). En total, pagina + total + 2 agrupadas = 4 sentencias como maximo.
	 */
	@Transactional(readOnly = true)
	public Pagina<FamiliaAdminResumen> listar(UsuarioAutenticado admin, FiltroEstado estado, String busquedaEscapada,
			Pageable pageable) {
		Page<Familia> pagina = familias.buscar(admin.escuelaId(), estado.name(), busquedaEscapada, pageable);
		List<UUID> ids = pagina.getContent().stream().map(Familia::getId).toList();
		Map<UUID, Long> tutoresPorFamilia = ids.isEmpty() ? Map.of()
				: tutores.contarPorFamilia(admin.escuelaId(), ids).stream()
						.collect(Collectors.toMap(ConteoTutores::familiaId, ConteoTutores::cantidad));
		Map<UUID, Long> deportistasPorFamilia = ids.isEmpty() ? Map.of()
				: vinculos.contarActivosPorFamilia(admin.escuelaId(), ids).stream()
						.collect(Collectors.toMap(ConteoVinculos::familiaId, ConteoVinculos::cantidad));
		return Pagina.de(pagina, f -> FamiliaAdminResumen.de(f, tutoresPorFamilia.getOrDefault(f.getId(), 0L),
				deportistasPorFamilia.getOrDefault(f.getId(), 0L)));
	}

	/**
	 * {@link #listar} con el nombre de los tutores activos y de los deportistas que cuenta el listado; la busqueda alcanza a
	 * esos mismos integrantes. Dos consultas para toda la pagina reemplazan a los dos conteos: sigue en 4 sentencias.
	 */
	@Transactional(readOnly = true)
	public Pagina<FamiliaAdminResumen> listarConIntegrantes(UsuarioAutenticado admin, FiltroEstado estado,
			String busquedaSinAcentos, Pageable pageable) {
		Page<Familia> pagina = familias.buscarConIntegrantes(admin.escuelaId(), estado.name(), busquedaSinAcentos, pageable);
		List<UUID> ids = pagina.getContent().stream().map(Familia::getId).toList();
		Map<UUID, List<NombreTutor>> tutoresPorFamilia = ids.isEmpty() ? Map.of()
				: tutores.nombresPorFamilia(admin.escuelaId(), ids).stream()
						.collect(Collectors.groupingBy(NombreTutor::familiaId));
		Map<UUID, List<NombreDeportista>> deportistasPorFamilia = ids.isEmpty() ? Map.of()
				: vinculos.nombresActivosPorFamilia(admin.escuelaId(), ids).stream()
						.collect(Collectors.groupingBy(NombreDeportista::familiaId));
		return Pagina.de(pagina, f -> {
			List<NombreTutor> todos = tutoresPorFamilia.getOrDefault(f.getId(), List.of());
			return FamiliaAdminResumen.conIntegrantes(f, todos.size(),
					todos.stream().filter(NombreTutor::activo).map(t -> new IntegranteFamilia(t.nombre(), t.apellido()))
							.toList(),
					deportistasPorFamilia.getOrDefault(f.getId(), List.of()).stream()
							.map(d -> new IntegranteFamilia(d.nombre(), d.apellido())).toList());
		});
	}

	/** Los tutores se devuelven tambien para una familia inactiva (las lecturas no dependen del estado). */
	@Transactional(readOnly = true)
	public FamiliaDetalle obtener(UsuarioAutenticado admin, UUID id) {
		return detalle(cargar(admin, id), admin.escuelaId());
	}

	@Transactional
	public FamiliaDetalle crear(UsuarioAutenticado admin, FamiliaSolicitud solicitud, DatosSolicitud datos) {
		Familia familia = familias.saveAndFlush(Familia.crear(admin.escuelaId(), solicitud.nombreReferencia()));
		registrar(admin, AccionAuditoria.FAMILIA_CREADA, familia, Map.of("origen", "ADMIN"), datos);
		return FamiliaDetalle.de(familia, List.of());
	}

	/** Reemplazo completo; auditoria solo si el nombre cambio. Permitido sobre una familia inactiva. */
	@Transactional
	public FamiliaDetalle actualizar(UsuarioAutenticado admin, UUID id, FamiliaActualizacion solicitud,
			DatosSolicitud datos) {
		Familia familia = cargarParaModificar(admin, id, solicitud.versionEsperada());
		if (familia.renombrar(solicitud.nombreReferencia())) {
			familias.saveAndFlush(familia);
			registrar(admin, AccionAuditoria.FAMILIA_ACTUALIZADA, familia,
					Map.of("camposModificados", List.of("nombreReferencia")), datos);
		}
		return detalle(familia, admin.escuelaId());
	}

	@Transactional
	public FamiliaDetalle activar(UsuarioAutenticado admin, UUID id, Long versionEsperada, DatosSolicitud datos) {
		Familia familia = cargarParaModificar(admin, id, versionEsperada);
		if (familia.activar()) {
			familias.saveAndFlush(familia);
			registrar(admin, AccionAuditoria.FAMILIA_ACTIVADA, familia, Map.of(), datos);
		}
		return detalle(familia, admin.escuelaId());
	}

	@Transactional
	public FamiliaDetalle desactivar(UsuarioAutenticado admin, UUID id, Long versionEsperada, DatosSolicitud datos) {
		CierreVigenciasTutor.exigirAdmin(admin);
		// Orden de bloqueos del resto del sistema (cuentas -> familia): la baja revoca las sesiones de las cuentas de la familia
		// (trigger V20) y la carga documental toma cuenta y después familia. Las cuentas se toman en orden de id.
		bloquearCuentasDeLaFamilia(admin.escuelaId(), id);
		Familia familia = cargarParaModificar(admin, id, versionEsperada);
		if (familia.isActiva()) {
			cierres.deFamilia(admin, familia.getId());
			familia.desactivar();
			CierreVigenciasTutor.confirmarBaja("fk_td_familia_activa", () -> familias.saveAndFlush(familia));
			registrar(admin, AccionAuditoria.FAMILIA_DESACTIVADA, familia, Map.of(), datos);
		}
		return detalle(familia, admin.escuelaId());
	}

	private void bloquearCuentasDeLaFamilia(UUID escuelaId, UUID familiaId) {
		em.createNativeQuery("SELECT id FROM gestion_patin.usuario WHERE escuela_id = :e AND familia_id = :f "
				+ "ORDER BY id FOR NO KEY UPDATE").setParameter("e", escuelaId).setParameter("f", familiaId).getResultList();
	}

	public static ExcepcionNegocio edicionDesactualizada() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "EDICION_DESACTUALIZADA",
				"El registro fue modificado. Es necesario volver a cargarlo antes de guardar.");
	}

	/**
	 * La comparacion detecta formularios viejos; @Version agrega el predicado atomico al UPDATE.
	 * OPTIMISTIC comprueba tambien la revision al completar una transaccion sin cambios (sin UPDATE).
	 * El commit ocurre antes de entregar el DTO al controller; cualquier conflicto revierte tambien la auditoria.
	 */
	private Familia cargarParaModificar(UsuarioAutenticado admin, UUID id, Long versionEsperada) {
		Familia familia = cargar(admin, id);
		if (versionEsperada == null || versionEsperada < 0) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "La revisión es obligatoria y no negativa.");
		}
		if (familia.getVersion() != versionEsperada) {
			throw edicionDesactualizada();
		}
		em.lock(familia, LockModeType.OPTIMISTIC);
		return familia;
	}

	private Familia cargar(UsuarioAutenticado admin, UUID id) {
		return familias.findByIdAndEscuelaId(id, admin.escuelaId()).orElseThrow(FamiliaAdminService::familiaNoEncontrada);
	}

	private FamiliaDetalle detalle(Familia familia, UUID escuelaId) {
		List<TutorResumen> lista = tutores.deFamilia(escuelaId, familia.getId()).stream().map(TutorResumen::de)
				.toList();
		return FamiliaDetalle.de(familia, lista);
	}

	private void registrar(UsuarioAutenticado admin, AccionAuditoria accion, Familia familia,
			Map<String, Object> detalle, DatosSolicitud datos) {
		auditoria.registrar(new EventoAuditoria(admin.escuelaId(), admin.id(), accion, RECURSO, familia.getId(),
				detalle, datos));
	}
}
