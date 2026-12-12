package com.banfieldpatin.backend.familias.portal.empadronamiento;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.documentos.apto.ReglaVigenciaApto;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.empadronamiento.checklist.ChecklistFederativoService;
import com.banfieldpatin.backend.familias.portal.dto.TemporadaDeFamilia;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.DeportistaTemporadaAdminService;

/**
 * Empadronamiento de un deportista propio en una temporada para la FAMILIA, SOLO LECTURA. Sigue las reglas del portal: la
 * identidad (escuela y familia) sale SIEMPRE del {@link UsuarioAutenticado} derivado del JWT y la autorización es el WHERE de
 * la primera sentencia (vínculo ACTIVO, familia activa, temporada visible, ver {@code FamiliaDeportistaRepository}). Todas las
 * causas de rechazo (deportista de otra familia o escuela, vínculo revocado, temporada futura, inexistente o sin datos del
 * deportista) son el MISMO 404, sin diagnosticar. Solo después de probar el alcance se leen el trámite, el checklist y las
 * licencias, siempre con el id de escuela de la sesión. Las lecturas no se auditan.
 *
 * <p>
 * <b>Bandera.</b> Con el módulo apagado la respuesta es 200 con {@code habilitado=false} y ningún dato (después del 404
 * uniforme: un deportista ajeno nunca se distingue). Así la pantalla no muestra una sección sin liberar y no se filtra nada.
 *
 * <p>
 * <b>Sin consultas por fila.</b> El checklist evalúa un solo deportista y una temporada (cantidad fija de sentencias) y las
 * licencias salen de una sola sentencia con el pago unido. Corre en una transacción de solo lectura {@code REPEATABLE_READ}:
 * la respuesta nunca mezcla instantes distintos. El checklist se reduce a código y estado: el detalle y los avisos del club
 * quedan fuera.
 */
@Service
public class FamiliaPortalEmpadronamientoService {

	private final FamiliaDeportistaRepository vinculos;
	private final ChecklistFederativoService checklist;
	private final EmpadronamientoPropiedades propiedades;
	private final JdbcClient jdbc;

	public FamiliaPortalEmpadronamientoService(FamiliaDeportistaRepository vinculos, ChecklistFederativoService checklist,
			EmpadronamientoPropiedades propiedades, JdbcClient jdbc) {
		this.vinculos = vinculos;
		this.checklist = checklist;
		this.propiedades = propiedades;
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public EmpadronamientoDeFamilia consultar(UsuarioAutenticado usuario, UUID deportistaId, UUID temporadaId) {
		if (usuario.familiaId() == null) {
			throw DeportistaTemporadaAdminService.filaNoEncontrada();
		}
		TemporadaDeFamilia temporada = vinculos
				.temporadaDelPortal(usuario.familiaId(), usuario.escuelaId(), deportistaId, temporadaId)
				.orElseThrow(DeportistaTemporadaAdminService::filaNoEncontrada);
		if (!propiedades.habilitado()) {
			return EmpadronamientoDeFamilia.deshabilitado();
		}
		UUID escuela = usuario.escuelaId();
		var tramite = tramite(escuela, deportistaId, temporadaId);
		List<RequisitoDeFamilia> requisitos = checklist.requisitosParaFamilia(escuela, deportistaId, temporadaId).stream()
				.map(r -> new RequisitoDeFamilia(r.codigo(), r.estado())).toList();
		return new EmpadronamientoDeFamilia(true, temporada.anio(), tramite.estado(), tramite.presentacion(),
				tramite.confirmacion(), requisitos, licencias(escuela, deportistaId, temporadaId));
	}

	private record Tramite(EstadoTramiteDeFamilia estado, LocalDate presentacion, LocalDate confirmacion) {
	}

	private Tramite tramite(UUID escuela, UUID deportista, UUID temporada) {
		return jdbc.sql("""
				SELECT estado, fecha_presentacion, fecha_confirmacion
				FROM gestion_patin.empadronamiento
				WHERE escuela_id = :escuela AND deportista_id = :deportista AND temporada_id = :temporada
				""").param("escuela", escuela).param("deportista", deportista).param("temporada", temporada)
				.query((rs, n) -> new Tramite(EstadoTramiteDeFamilia.valueOf(rs.getString("estado")),
						dia(rs.getObject("fecha_presentacion", OffsetDateTime.class)),
						dia(rs.getObject("fecha_confirmacion", OffsetDateTime.class))))
				.optional().orElseGet(() -> new Tramite(EstadoTramiteDeFamilia.SIN_INICIAR, null, null));
	}

	private List<LicenciaDeFamilia> licencias(UUID escuela, UUID deportista, UUID temporada) {
		return jdbc.sql("""
				SELECT l.tipo, l.estado, l.situacion, l.importe, p.fecha_pago
				FROM gestion_patin.licencia l
				LEFT JOIN gestion_patin.pago_licencia p ON p.licencia_id = l.id
				WHERE l.escuela_id = :escuela AND l.deportista_id = :deportista AND l.temporada_id = :temporada
				ORDER BY l.creado_en, l.id
				""").param("escuela", escuela).param("deportista", deportista).param("temporada", temporada)
				.query((rs, n) -> {
					Date pago = rs.getDate("fecha_pago");
					BigDecimal importe = rs.getBigDecimal("importe");
					return new LicenciaDeFamilia(rs.getString("tipo"), rs.getString("estado"), rs.getString("situacion"),
							importe == null ? null : importe.setScale(2).toPlainString(), pago != null,
							pago == null ? null : pago.toLocalDate());
				}).list();
	}

	private static LocalDate dia(OffsetDateTime instante) {
		return instante == null ? null : instante.atZoneSameInstant(ReglaVigenciaApto.ZONA).toLocalDate();
	}
}
