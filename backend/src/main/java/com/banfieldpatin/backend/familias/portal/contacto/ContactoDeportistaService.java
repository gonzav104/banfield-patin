package com.banfieldpatin.backend.familias.portal.contacto;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.auditoria.AuditoriaService;
import com.banfieldpatin.backend.compartido.auditoria.EventoAuditoria;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.deportistas.Deportista;
import com.banfieldpatin.backend.deportistas.DeportistaAdminService;
import com.banfieldpatin.backend.deportistas.DeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.FamiliaDeportistaRepository;
import com.banfieldpatin.backend.familias.vinculos.LockTimeoutVinculos;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Contact and address of an athlete of the own family (U21-BIS C5-1). A family edits them directly only while the athlete
 * is active and no other family holds an ACTIVO link; otherwise the change goes through the club.
 *
 * <p>A write takes the explicit athlete row lock that every link change takes ({@code bloquearParaVincular}) and decides
 * ownership, exclusivity and the revision after it. The serialization rests on that shared lock: PostgreSQL emits it as
 * {@code FOR NO KEY UPDATE}, which a new link's foreign key alone does not wait on, so any future writer of links must take
 * it too. Ownership is also checked before the lock so that an account without a link never locks somebody else's athlete.
 * The save advances the athlete revision, so a stale ADMIN form is refused. Audit carries ids and field names only.
 */
@Service
@EnableConfigurationProperties(ContactoPropiedades.class)
public class ContactoDeportistaService {

	private static final String RECURSO = "DEPORTISTA";

	private final DeportistaRepository deportistas;
	private final FamiliaDeportistaRepository vinculos;
	private final LockTimeoutVinculos lockTimeout;
	private final AuditoriaService auditoria;
	private final ContactoPropiedades propiedades;

	public ContactoDeportistaService(DeportistaRepository deportistas, FamiliaDeportistaRepository vinculos,
			LockTimeoutVinculos lockTimeout, AuditoriaService auditoria, ContactoPropiedades propiedades) {
		this.deportistas = deportistas;
		this.vinculos = vinculos;
		this.lockTimeout = lockTimeout;
		this.auditoria = auditoria;
		this.propiedades = propiedades;
	}

	public static ExcepcionNegocio deshabilitado() {
		return new ExcepcionNegocio(HttpStatus.SERVICE_UNAVAILABLE, "AUTOSERVICIO_CONTACTO_DESHABILITADO",
				"Cambiar el contacto y el domicilio desde acá todavía no está habilitado.");
	}

	/** One neutral text for every athlete that is not directly editable: it never says why. */
	public static ExcepcionNegocio requiereSolicitud() {
		return new ExcepcionNegocio(HttpStatus.CONFLICT, "CONTACTO_REQUIERE_SOLICITUD",
				"Para cambiar estos datos, comunicate con el club.");
	}

	/** One snapshot, so the data, the revision and {@code editable} belong to the same instant. Not gated by the flag. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ContactoDeportista consultar(UsuarioAutenticado u, UUID deportistaId) {
		exigirPropio(u, deportistaId);
		Deportista d = deportistas.findByIdAndEscuelaId(deportistaId, u.escuelaId())
				.orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
		return ContactoDeportista.de(d, propiedades.habilitado(), editable(u, d));
	}

	@Transactional
	public ContactoDeportista actualizar(UsuarioAutenticado u, UUID deportistaId, ContactoActualizacion s,
			DatosSolicitud datos) {
		if (!propiedades.habilitado()) {
			throw deshabilitado();
		}
		lockTimeout.aplicar();
		exigirPropio(u, deportistaId);
		Deportista d = deportistas.bloquearParaVincular(u.escuelaId(), List.of(deportistaId)).stream().findFirst()
				.orElseThrow(DeportistaAdminService::deportistaNoEncontrado);
		exigirPropio(u, deportistaId); // read again under the lock: the link may have been revoked meanwhile
		if (!editable(u, d)) {
			throw requiereSolicitud();
		}
		if (d.getVersion() != s.versionEsperada()) {
			throw DeportistaAdminService.edicionDesactualizada();
		}
		List<String> cambios = d.actualizar(d.getNombre(), d.getApellido(), d.getDni(), d.getCuil(), d.getFechaNacimiento(),
				d.getNacionalidad(), s.domicilio(), s.otrosDatosDomicilio(), s.localidad(), s.partido(), s.codigoPostal(),
				s.telefonoContacto(), d.getEmailFederativo());
		if (!cambios.isEmpty()) {
			deportistas.saveAndFlush(d);
			auditoria.registrar(new EventoAuditoria(u.escuelaId(), u.id(),
					AccionAuditoria.DEPORTISTA_CONTACTO_ACTUALIZADO_POR_FAMILIA, RECURSO, d.getId(),
					Map.of("familiaId", u.familiaId().toString(), "camposModificados", cambios), datos));
		}
		return ContactoDeportista.de(d, true, true);
	}

	/** The portal's family scope: anything outside it is the same 404 DEPORTISTA_NO_ENCONTRADO. */
	private void exigirPropio(UsuarioAutenticado u, UUID deportistaId) {
		if (u.familiaId() == null || !vinculos.deportistaEsDelPortal(u.familiaId(), u.escuelaId(), deportistaId)) {
			throw DeportistaAdminService.deportistaNoEncontrado();
		}
	}

	private boolean editable(UsuarioAutenticado u, Deportista d) {
		return d.isActivo() && !vinculos.otraFamiliaConVinculoActivo(u.escuelaId(), d.getId(), u.familiaId());
	}
}
