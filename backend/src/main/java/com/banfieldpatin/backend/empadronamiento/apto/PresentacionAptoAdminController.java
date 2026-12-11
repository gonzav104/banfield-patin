package com.banfieldpatin.backend.empadronamiento.apto;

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
import com.banfieldpatin.backend.empadronamiento.apto.dto.PresentacionAptoDetalle;
import com.banfieldpatin.backend.empadronamiento.apto.dto.TransicionPresentacionApto;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Presentación federativa del apto físico (U22-4). ADMIN con MFA completo ({@code /api/admin/**}), CSRF en las escrituras; la
 * escuela sale de la sesión.
 */
@RestController
@RequestMapping("/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion")
public class PresentacionAptoAdminController {

	private final PresentacionAptoAdminService servicio;

	public PresentacionAptoAdminController(PresentacionAptoAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public PresentacionAptoDetalle consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId);
	}

	@PostMapping
	public ResponseEntity<PresentacionAptoDetalle> abrir(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, HttpServletRequest request) {
		PresentacionAptoDetalle detalle = servicio.abrir(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId,
				DatosSolicitud.de(request));
		return ResponseEntity.created(URI.create("/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId
				+ "/apto-presentacion")).body(detalle);
	}

	@PostMapping("/transicion")
	public PresentacionAptoDetalle transicionar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @Valid @RequestBody TransicionPresentacionApto pedido, HttpServletRequest request) {
		return servicio.transicionar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, pedido,
				DatosSolicitud.de(request));
	}
}
