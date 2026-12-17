package com.banfieldpatin.backend.inicio;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
public class PendientesFamiliaController {

	private final PendientesFamiliaService servicio;

	public PendientesFamiliaController(PendientesFamiliaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/familia/pendientes")
	public PendientesFamilia pendientes(@AuthenticationPrincipal Jwt jwt) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt));
	}
}
