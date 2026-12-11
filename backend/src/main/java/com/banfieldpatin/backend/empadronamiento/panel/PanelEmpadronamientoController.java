package com.banfieldpatin.backend.empadronamiento.panel;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.empadronamiento.panel.dto.PanelEmpadronamiento;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

/** Lectura del panel de empadronamiento de una temporada (U22-5), solo ADMIN; es lectura, así que no depende de la bandera. */
@RestController
public class PanelEmpadronamientoController {

	private final PanelEmpadronamientoService servicio;

	public PanelEmpadronamientoController(PanelEmpadronamientoService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/temporadas/{temporadaId}/empadronamientos")
	public PanelEmpadronamiento consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID temporadaId,
			@RequestParam(required = false) String estadoTramite, @RequestParam(required = false) String busqueda,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), temporadaId, estadoTramite, busqueda, Pagina.pedir(page, size));
	}
}
