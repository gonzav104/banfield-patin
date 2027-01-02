package com.banfieldpatin.backend.modulos;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
public class ModulosController {

	private final ModulosService servicio;

	public ModulosController(ModulosService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/modulos")
	public ResponseEntity<Modulos> modulos(@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(servicio.consultar(UsuarioAutenticado.desde(jwt)));
	}
}
