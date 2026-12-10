package com.banfieldpatin.backend.empadronamiento.checklist;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/** Lectura del checklist federativo (U22-2), solo ADMIN; disponible aunque el empadronamiento esté apagado (es lectura). */
@RestController
public class ChecklistFederativoController {

	private final ChecklistFederativoService servicio;

	public ChecklistFederativoController(ChecklistFederativoService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/checklist-federativo")
	public ChecklistFederativo consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId);
	}
}
