package com.banfieldpatin.backend.licencias;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.bd.LockTimeoutTransaccion;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoAdminService;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.FamiliaAdminService;
import com.banfieldpatin.backend.licencias.dto.ArancelDetalle;
import com.banfieldpatin.backend.licencias.dto.ArancelesTemporada;
import com.banfieldpatin.backend.licencias.dto.ConfiguracionArancel;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.temporadas.TemporadaAdminService;
import com.banfieldpatin.backend.usuarios.Rol;

/**
 * Aranceles de licencia por temporada y tipo (U22-7a). Solo ADMIN los configura, con la misma bandera que el empadronamiento.
 * Cambiar un importe no toca las licencias ya registradas: cada una lleva el suyo congelado (V34), así que los importes
 * históricos se conservan.
 */
@Service
public class ArancelAdminService {

	private static final String RECURSO = "ARANCEL_LICENCIA";

	private final JdbcClient jdbc;
	private final AuditoriaService auditoria;
	private final EmpadronamientoPropiedades propiedades;
	private final LockTimeoutTransaccion lockTimeout;

	public ArancelAdminService(JdbcClient jdbc, AuditoriaService auditoria, EmpadronamientoPropiedades propiedades) {
		this.jdbc = jdbc;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
		this.lockTimeout = new LockTimeoutTransaccion(jdbc);
	}

	@Transactional(readOnly = true)
	public ArancelesTemporada listar(UsuarioAutenticado admin, UUID temporadaId) {
		exigirAdmin(admin);
		exigirTemporada(admin.escuelaId(), temporadaId);
		return aranceles(admin.escuelaId(), temporadaId);
	}

	@Transactional
	public ArancelesTemporada configurar(UsuarioAutenticado admin, UUID temporadaId, TipoLicencia tipo,
			ConfiguracionArancel pedido, DatosSolicitud datos) {
		exigirAdmin(admin);
		if (!propiedades.habilitado()) {
			throw EmpadronamientoAdminService.deshabilitado();
		}
		BigDecimal importe = new BigDecimal(pedido.importe());
		if (importe.signum() <= 0) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "El importe debe ser mayor que cero.");
		}
		lockTimeout.aplicar(propiedades.lockTimeout());
		UUID escuela = admin.escuelaId();
		exigirTemporada(escuela, temporadaId);
		Map<String, Object> actual = jdbc.sql("""
				SELECT id, importe, version FROM gestion_patin.arancel_licencia
				WHERE escuela_id = :escuela AND temporada_id = :temporada AND tipo = :tipo
				FOR NO KEY UPDATE
				""").param("escuela", escuela).param("temporada", temporadaId).param("tipo", tipo.name()).query()
				.listOfRows().stream().findFirst().orElse(null);
		UUID id;
		String anterior;
		if (actual == null) {
			if (pedido.versionEsperada() != null) {
				throw FamiliaAdminService.edicionDesactualizada();
			}
			// Dos altas simultáneas del mismo arancel: la segunda espera el índice único y no inserta nada.
			List<UUID> creado = jdbc.sql("""
					INSERT INTO gestion_patin.arancel_licencia (escuela_id, temporada_id, tipo, importe, actualizado_por)
					VALUES (:escuela, :temporada, :tipo, :importe, :actor)
					ON CONFLICT (temporada_id, tipo) DO NOTHING
					RETURNING id
					""").param("escuela", escuela).param("temporada", temporadaId).param("tipo", tipo.name())
					.param("importe", importe).param("actor", admin.id()).query(UUID.class).list();
			if (creado.isEmpty()) {
				throw FamiliaAdminService.edicionDesactualizada();
			}
			id = creado.get(0);
			anterior = null;
		} else {
			if (pedido.versionEsperada() == null
					|| ((Number) actual.get("version")).longValue() != Long.parseLong(pedido.versionEsperada())) {
				throw FamiliaAdminService.edicionDesactualizada();
			}
			id = (UUID) actual.get("id");
			anterior = LicenciaAdminService.importe((BigDecimal) actual.get("importe"));
			jdbc.sql("""
					UPDATE gestion_patin.arancel_licencia
					SET importe = :importe, version = version + 1, actualizado_por = :actor
					WHERE id = :id
					""").param("importe", importe).param("actor", admin.id()).param("id", id).update();
		}
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("temporadaId", temporadaId.toString());
		detalle.put("tipo", tipo.name());
		detalle.put("importeAnterior", anterior);
		detalle.put("importeNuevo", LicenciaAdminService.importe(importe));
		auditoria.registrar(new EventoAuditoria(escuela, admin.id(), AccionAuditoria.ARANCEL_LICENCIA_CONFIGURADO, RECURSO, id,
				detalle, datos));
		return aranceles(escuela, temporadaId);
	}

	private ArancelesTemporada aranceles(UUID escuela, UUID temporadaId) {
		List<ArancelDetalle> lista = jdbc.sql("""
				SELECT tipo, importe, version, actualizado_en FROM gestion_patin.arancel_licencia
				WHERE escuela_id = :escuela AND temporada_id = :temporada
				ORDER BY tipo
				""").param("escuela", escuela).param("temporada", temporadaId)
				.query((rs, n) -> new ArancelDetalle(rs.getString("tipo"), LicenciaAdminService.importe(rs.getBigDecimal("importe")),
						Long.toString(rs.getLong("version")), rs.getObject("actualizado_en", OffsetDateTime.class).toInstant()))
				.list();
		return new ArancelesTemporada(temporadaId, lista);
	}

	private void exigirTemporada(UUID escuela, UUID temporadaId) {
		boolean existe = jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM gestion_patin.temporada WHERE id = :id AND escuela_id = :escuela)
				""").param("id", temporadaId).param("escuela", escuela).query(Boolean.class).single();
		if (!existe) {
			throw TemporadaAdminService.temporadaNoEncontrada();
		}
	}

	private static void exigirAdmin(UsuarioAutenticado admin) {
		if (admin.rol() != Rol.ADMIN) {
			throw new ExcepcionNegocio(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "No tenés permisos para esta acción.");
		}
	}
}
