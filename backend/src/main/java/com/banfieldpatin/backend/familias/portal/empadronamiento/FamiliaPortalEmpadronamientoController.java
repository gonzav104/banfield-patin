package com.banfieldpatin.backend.familias.portal.empadronamiento;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/**
 * Empadronamiento federativo de un deportista propio para la FAMILIA, SOLO LECTURA (la cadena de seguridad exige el rol
 * FAMILIA en /api/familia/**). Ninguna ruta muta. La escuela y la familia salen del JWT, nunca de la solicitud.
 */
@RestController
@RequestMapping("/api/familia")
public class FamiliaPortalEmpadronamientoController {

	private final FamiliaPortalEmpadronamientoService servicio;

	public FamiliaPortalEmpadronamientoController(FamiliaPortalEmpadronamientoService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento")
	public EmpadronamientoDeFamilia consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId);
	}
}
