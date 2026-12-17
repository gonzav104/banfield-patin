package com.banfieldpatin.backend.inicio;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
public class InicioAdminController {

	private final InicioAdminService servicio;

	public InicioAdminController(InicioAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/inicio")
	public InicioAdmin inicio(@AuthenticationPrincipal Jwt jwt) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt));
	}

	@GetMapping("/api/admin/aptos/pendientes")
	public Pagina<AptoPendiente> aptosPendientes(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.aptosPendientes(UsuarioAutenticado.desde(jwt), Pagina.pedir(page, size));
	}
}
