package com.banfieldpatin.backend.familias.portal.contacto;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Contact and address of an own athlete (U21-BIS C5-1). The security chain requires the FAMILIA role under
 * {@code /api/familia/**}; school and family come from the token. Personal data: never cached.
 */
@RestController
@RequestMapping("/api/familia/deportistas/{id}/contacto")
public class ContactoDeportistaController {

	private final ContactoDeportistaService servicio;

	public ContactoDeportistaController(ContactoDeportistaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ResponseEntity<ContactoDeportista> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(servicio.consultar(UsuarioAutenticado.desde(jwt), id));
	}

	@PutMapping
	public ResponseEntity<ContactoDeportista> actualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody ContactoActualizacion solicitud, HttpServletRequest request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(servicio.actualizar(UsuarioAutenticado.desde(jwt), id, solicitud, DatosSolicitud.de(request)));
	}
}
