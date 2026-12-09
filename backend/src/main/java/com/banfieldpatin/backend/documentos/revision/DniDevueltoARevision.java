package com.banfieldpatin.backend.documentos.revision;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * La política documental de las correcciones aprobadas (V27/V29) para la edición ADMIN directa de identidad: el DNI vigente
 * APROBADO vuelve a CARGADO, sin revisor y con la versión avanzada; la auditoría conserva quién y cuándo había aprobado, sin
 * valores personales. Archivo, historial, otros documentos y la verificación del adulto no cambian.
 *
 * <p>Se llama DESPUÉS de escribir (flush) la identidad y en la misma transacción: el trigger de V30 ya bloqueó las copias
 * vigentes, así que esta sentencia ve cualquier aprobación concurrente confirmada.
 */
@Component
public class DniDevueltoARevision {

	private static final Set<String> IDENTIDAD_DEPORTISTA = Set.of("nombre", "apellido", "dni", "cuil", "fechaNacimiento");
	private static final Set<String> IDENTIDAD_TUTOR = Set.of("nombre", "apellido", "dni");

	private final JdbcClient jdbc;

	public DniDevueltoARevision(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** {@code cambios}: nombres de los campos realmente modificados; sin ninguno de identidad no hace nada. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void deDeportista(UsuarioAutenticado admin, UUID deportistaId, Collection<String> cambios) {
		if (!Collections.disjoint(cambios, IDENTIDAD_DEPORTISTA)) {
			devolver(admin, "deportista_id", "'DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO'", deportistaId);
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void deTutor(UsuarioAutenticado admin, UUID tutorId, Collection<String> cambios) {
		if (!Collections.disjoint(cambios, IDENTIDAD_TUTOR)) {
			devolver(admin, "tutor_id", "'DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO'", tutorId);
		}
	}

	/** {@code columna} y {@code tipos} son constantes de esta clase, nunca entrada externa. */
	private void devolver(UsuarioAutenticado admin, String columna, String tipos, UUID dueno) {
		jdbc.sql("""
				WITH previos AS (
				    SELECT id, revisado_por, revisado_en FROM gestion_patin.documento
				    WHERE escuela_id = :escuela AND %s = :dueno AND tipo IN (%s) AND vigente AND estado = 'APROBADO'
				    ORDER BY id FOR UPDATE
				), devueltos AS (
				    UPDATE gestion_patin.documento d
				    SET estado = 'CARGADO', motivo_observacion = NULL, revisado_por = NULL, revisado_en = NULL,
				        version = d.version + 1
				    FROM previos p WHERE d.id = p.id
				    RETURNING d.id
				)
				INSERT INTO gestion_patin.auditoria (escuela_id, usuario_id, accion, recurso_tipo, recurso_id, detalle)
				SELECT :escuela, :actor, 'DOCUMENTO_DNI_DEVUELTO_A_REVISION', 'DOCUMENTO', p.id,
				       jsonb_build_object('revisadoPor', p.revisado_por, 'revisadoEn', p.revisado_en)
				FROM previos p JOIN devueltos USING (id)
				""".formatted(columna, tipos))
				.param("escuela", admin.escuelaId()).param("dueno", dueno).param("actor", admin.id()).update();
	}
}
