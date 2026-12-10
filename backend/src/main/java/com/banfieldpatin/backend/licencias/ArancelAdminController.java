package com.banfieldpatin.backend.licencias;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.licencias.dto.ArancelesTemporada;
import com.banfieldpatin.backend.licencias.dto.ConfiguracionArancel;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Aranceles de licencia de una temporada (U22-7a). ADMIN con MFA completo, CSRF en la escritura. */
@RestController
@RequestMapping("/api/admin/temporadas/{temporadaId}/aranceles")
public class ArancelAdminController {

	private final ArancelAdminService servicio;

	public ArancelAdminController(ArancelAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ArancelesTemporada listar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID temporadaId) {
		return servicio.listar(UsuarioAutenticado.desde(jwt), temporadaId);
	}

	@PutMapping("/{tipo}")
	public ArancelesTemporada configurar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID temporadaId,
			@PathVariable TipoLicencia tipo, @Valid @RequestBody ConfiguracionArancel pedido, HttpServletRequest request) {
		return servicio.configurar(UsuarioAutenticado.desde(jwt), temporadaId, tipo, pedido, DatosSolicitud.de(request));
	}
}
