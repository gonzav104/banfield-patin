package com.banfieldpatin.backend.modulos;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.banfieldpatin.backend.competencias.CompetenciasPropiedades;
import com.banfieldpatin.backend.empadronamiento.EmpadronamientoPropiedades;
import com.banfieldpatin.backend.familias.perfil.AutoservicioPropiedades;
import com.banfieldpatin.backend.familias.portal.contacto.ContactoPropiedades;
import com.banfieldpatin.backend.familias.responsables.ResponsablesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesCorreccionesPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesFamiliaPropiedades;
import com.banfieldpatin.backend.familias.solicitudes.SolicitudesResponsabilidadesPropiedades;
import com.banfieldpatin.backend.lbf.PlantillasPropiedades;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;
import com.banfieldpatin.backend.usuarios.Rol;
import com.banfieldpatin.backend.usuarios.cuentas.CuentasPropiedades;

/**
 * M14: which user facing modules the session is offered. It only informs: every operation keeps its own authorization and flag.
 * <p>
 * {@code ACTIVO} when the operation is on. Otherwise {@code CONSULTA} only for a module whose reads the backend serves with the
 * flag off AND where the school (ADMIN) or the family (FAMILIA) has data: one existence query per such module, none for a
 * module that is on. Modules whose reads are refused with the flag off are simply left out.
 * <p>
 * No transaction on purpose: in an installation that never ran the runtime grant script of a switched off module, its query is
 * refused (SQLSTATE 42501) and only that module is left out; inside a transaction that error would take the others with it.
 */
@Service
public class ModulosService {

	private static final Logger log = LoggerFactory.getLogger(ModulosService.class);

	/** Athletes the family reads today: an ACTIVE link of an active family. */
	private static final String DE_LA_FAMILIA = """
			SELECT fd.deportista_id FROM gestion_patin.familia_deportista fd
			JOIN gestion_patin.familia f ON f.id = fd.familia_id AND f.escuela_id = fd.escuela_id AND f.activa
			WHERE fd.escuela_id = :escuela AND fd.familia_id = :familia AND fd.estado = 'ACTIVO'
			""";

	private final JdbcClient jdbc;
	private final boolean competencias;
	private final boolean solicitudes;
	private final boolean responsabilidades;
	private final boolean correcciones;
	private final boolean empadronamiento;
	private final boolean perfil;
	private final boolean adultos;
	private final boolean contacto;
	private final boolean altaResponsables;
	private final boolean gestionCuentas;
	private final boolean plantillas;
	private final boolean carga;
	private final boolean almacenamiento;

	public ModulosService(JdbcClient jdbc, CompetenciasPropiedades competencias, SolicitudesFamiliaPropiedades solicitudes,
			SolicitudesResponsabilidadesPropiedades responsabilidades, SolicitudesCorreccionesPropiedades correcciones,
			EmpadronamientoPropiedades empadronamiento, AutoservicioPropiedades autoservicio, ContactoPropiedades contacto,
			ResponsablesPropiedades responsables, CuentasPropiedades cuentas, PlantillasPropiedades plantillas,
			@Value("${banfield.documentos.carga.habilitada:false}") boolean carga,
			@Value("${banfield.documentos.storage.habilitado:false}") boolean almacenamiento) {
		this.jdbc = jdbc;
		this.competencias = competencias.habilitado();
		this.solicitudes = solicitudes.habilitado();
		this.responsabilidades = responsabilidades.habilitado();
		this.correcciones = correcciones.habilitado();
		this.empadronamiento = empadronamiento.habilitado();
		this.perfil = autoservicio.perfilHabilitado();
		this.adultos = autoservicio.tutoresHabilitado();
		this.contacto = contacto.habilitado();
		this.altaResponsables = responsables.altaHabilitada();
		this.gestionCuentas = cuentas.gestionHabilitada();
		this.plantillas = plantillas.habilitado();
		this.carga = carga && almacenamiento; // the upload service needs the storage adapter
		this.almacenamiento = almacenamiento;
	}

	public Modulos consultar(UsuarioAutenticado usuario) {
		var modulos = new LinkedHashMap<String, EstadoModulo>();
		if (usuario.rol() == Rol.ADMIN) {
			deAdmin(usuario.escuelaId(), modulos);
		} else if (usuario.rol() == Rol.FAMILIA && usuario.familiaId() != null) {
			deFamilia(usuario, modulos);
		}
		return new Modulos(modulos);
	}

	private void deAdmin(UUID escuela, Map<String, EstadoModulo> modulos) {
		var params = Map.<String, Object>of("escuela", escuela);
		conConsulta(modulos, "competencias", competencias,
				"SELECT 1 FROM gestion_patin.competencia WHERE escuela_id = :escuela", params);
		// Confirming a good-faith list stores its file.
		siActivo(modulos, "confirmacionLista", competencias && almacenamiento);
		siActivo(modulos, "solicitudes", solicitudes);
		siActivo(modulos, "responsabilidades", responsabilidades);
		siActivo(modulos, "correcciones", correcciones);
		conConsulta(modulos, "empadronamiento", empadronamiento, """
				SELECT 1 FROM gestion_patin.empadronamiento WHERE escuela_id = :escuela
				UNION ALL SELECT 1 FROM gestion_patin.licencia WHERE escuela_id = :escuela
				UNION ALL SELECT 1 FROM gestion_patin.arancel_licencia WHERE escuela_id = :escuela
				""", params);
		// With the flag off the responsibility periods can still be read, retyped and revoked; only adding one is refused.
		conConsulta(modulos, "altaResponsables", altaResponsables,
				"SELECT 1 FROM gestion_patin.tutor_deportista WHERE escuela_id = :escuela", params);
		conConsulta(modulos, "gestionCuentas", gestionCuentas,
				"SELECT 1 FROM gestion_patin.usuario WHERE escuela_id = :escuela AND rol = 'FAMILIA'", params);
		siActivo(modulos, "plantillas", plantillas);
		// Loading a template and generating its trial process a file; reading and activating one do not.
		siActivo(modulos, "cargaPlantillas", plantillas && carga);
		// What there is to do in the templates section: load one (ACTIVO, so the first is reachable) or only consult the stored
		// ones (CONSULTA). Read only when loading is not possible.
		if (plantillas) {
			conConsulta(modulos, "accesoPlantillas", carga,
					"SELECT 1 FROM gestion_patin.lista_plantilla WHERE escuela_id = :escuela", params);
		}
		// The only upload of the administration is the licence payment receipt, which also belongs to the enrolment flag.
		conConsulta(modulos, "cargaDocumentos", carga && empadronamiento, """
				SELECT 1 FROM gestion_patin.documento
				WHERE escuela_id = :escuela AND tipo = 'COMPROBANTE_PAGO_LICENCIA'
				""", params);
	}

	private void deFamilia(UsuarioAutenticado u, Map<String, EstadoModulo> modulos) {
		var params = Map.<String, Object>of("escuela", u.escuelaId(), "familia", u.familiaId(), "usuario", u.id());
		siActivo(modulos, "competencias", competencias);
		siActivo(modulos, "solicitudes", solicitudes);
		siActivo(modulos, "responsabilidades", responsabilidades);
		siActivo(modulos, "correcciones", correcciones);
		siActivo(modulos, "empadronamiento", empadronamiento);
		conConsulta(modulos, "perfil", perfil, """
				SELECT 1 FROM gestion_patin.tutor
				WHERE escuela_id = :escuela AND familia_id = :familia AND usuario_id = :usuario
				""", params);
		conConsulta(modulos, "adultos", adultos,
				"SELECT 1 FROM gestion_patin.tutor WHERE escuela_id = :escuela AND familia_id = :familia AND activo", params);
		conConsulta(modulos, "contacto", contacto, DE_LA_FAMILIA, params);
		// The same documents the family lists: current ones, never the payment receipts the club uploads.
		conConsulta(modulos, "cargaDocumentos", carga, """
				SELECT 1 FROM gestion_patin.documento d
				WHERE d.escuela_id = :escuela AND d.vigente AND d.tipo <> 'COMPROBANTE_PAGO_LICENCIA'
				  AND (d.deportista_id IN (%s)
				       OR d.tutor_id IN (SELECT t.id FROM gestion_patin.tutor t
				                         WHERE t.escuela_id = :escuela AND t.familia_id = :familia AND t.activo))
				""".formatted(DE_LA_FAMILIA), params);
	}

	private static void siActivo(Map<String, EstadoModulo> modulos, String clave, boolean activo) {
		if (activo) {
			modulos.put(clave, EstadoModulo.ACTIVO);
		}
	}

	private void conConsulta(Map<String, EstadoModulo> modulos, String clave, boolean activo, String filas,
			Map<String, Object> params) {
		if (activo) {
			modulos.put(clave, EstadoModulo.ACTIVO);
		} else if (hay(clave, filas, params)) {
			modulos.put(clave, EstadoModulo.CONSULTA);
		}
	}

	private boolean hay(String clave, String filas, Map<String, Object> params) {
		try {
			var consulta = jdbc.sql("SELECT EXISTS (" + filas + ")");
			params.forEach((nombre, valor) -> {
				if (filas.contains(":" + nombre)) {
					consulta.param(nombre, valor);
				}
			});
			return consulta.query(Boolean.class).single();
		} catch (DataAccessException e) {
			if (e.getMostSpecificCause() instanceof SQLException sql && "42501".equals(sql.getSQLState())) {
				log.warn("El módulo {} no se ofrece: la aplicación no tiene permiso de lectura sobre sus datos.", clave);
				return false;
			}
			throw e;
		}
	}
}
