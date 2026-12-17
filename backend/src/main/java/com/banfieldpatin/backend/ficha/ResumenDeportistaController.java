package com.banfieldpatin.backend.ficha;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
public class ResumenDeportistaController {

	private final ResumenDeportistaService servicio;

	public ResumenDeportistaController(ResumenDeportistaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/deportistas/{id}/resumen")
	public ResumenDeportista resumen(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(required = false) UUID temporadaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), id, temporadaId);
	}
}
