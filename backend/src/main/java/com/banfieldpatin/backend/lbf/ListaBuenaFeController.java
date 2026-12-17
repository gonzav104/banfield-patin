package com.banfieldpatin.backend.lbf;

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
import com.banfieldpatin.backend.lbf.dto.AjusteCategoriaSolicitud;
import com.banfieldpatin.backend.lbf.dto.VistaPreviaLista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Vista previa y ajustes de la lista de buena fe (F7-3). Solo ADMIN; la respuesta no se cachea. */
@RestController
@RequestMapping("/api/admin/competencias/{id}/lista-buena-fe")
public class ListaBuenaFeController {

	private final ListaBuenaFeService servicio;

	public ListaBuenaFeController(ListaBuenaFeService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/vista-previa")
	public VistaPreviaLista vistaPrevia(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return servicio.vistaPrevia(UsuarioAutenticado.desde(jwt), id);
	}

	@PutMapping("/categorias/{convocatoriaId}")
	public VistaPreviaLista ajustarCategoria(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable UUID convocatoriaId, @Valid @RequestBody AjusteCategoriaSolicitud solicitud,
			HttpServletRequest request) {
		var admin = UsuarioAutenticado.desde(jwt);
		servicio.ajustarCategoria(admin, id, convocatoriaId, solicitud, DatosSolicitud.de(request));
		// La foto se lee aparte, ya confirmado el ajuste, con su propio aislamiento.
		return servicio.vistaPrevia(admin, id);
	}
}
