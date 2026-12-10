package com.banfieldpatin.backend.empadronamiento;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.empadronamiento.dto.EmpadronamientoDetalle;
import com.banfieldpatin.backend.empadronamiento.dto.TransicionEmpadronamiento;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Empadronamiento federativo de un deportista en una temporada (U22-1). ADMIN con MFA completo ({@code /api/admin/**}),
 * CSRF en las escrituras; la escuela sale de la sesión.
 */
@RestController
@RequestMapping("/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento")
public class EmpadronamientoAdminController {

	private final EmpadronamientoAdminService servicio;

	public EmpadronamientoAdminController(EmpadronamientoAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public EmpadronamientoDetalle consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId);
	}

	@PostMapping
	public ResponseEntity<EmpadronamientoDetalle> abrir(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, HttpServletRequest request) {
		EmpadronamientoDetalle detalle = servicio.abrir(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId,
				DatosSolicitud.de(request));
		return ResponseEntity.created(URI.create("/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId
				+ "/empadronamiento")).body(detalle);
	}

	@PostMapping("/transicion")
	public EmpadronamientoDetalle transicionar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @Valid @RequestBody TransicionEmpadronamiento pedido, HttpServletRequest request) {
		return servicio.transicionar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, pedido,
				DatosSolicitud.de(request));
	}
}
