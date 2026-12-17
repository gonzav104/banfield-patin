package com.banfieldpatin.backend.lbf;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.lbf.dto.CabeceraListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.DatosListaRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableRespuesta;
import com.banfieldpatin.backend.lbf.dto.ResponsableSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Datos de la lista de buena fe (F7-2). ADMIN con MFA completo, CSRF en las escrituras; escuela de la sesión. */
@RestController
@RequestMapping("/api/admin")
public class DatosListaAdminController {

	private final DatosListaAdminService servicio;

	public DatosListaAdminController(DatosListaAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/lista-buena-fe/responsables")
	public List<ResponsableRespuesta> predeterminados(@AuthenticationPrincipal Jwt jwt) {
		return servicio.predeterminados(UsuarioAutenticado.desde(jwt));
	}

	@PutMapping("/lista-buena-fe/responsables/{funcion}")
	public List<ResponsableRespuesta> guardarPredeterminado(@AuthenticationPrincipal Jwt jwt,
			@PathVariable FuncionResponsable funcion, @Valid @RequestBody ResponsableSolicitud solicitud,
			HttpServletRequest request) {
		return servicio.guardarPredeterminado(UsuarioAutenticado.desde(jwt), funcion, solicitud,
				DatosSolicitud.de(request));
	}

	@GetMapping("/competencias/{id}/lista-buena-fe/datos")
	public DatosListaRespuesta datos(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return servicio.datos(UsuarioAutenticado.desde(jwt), id);
	}

	@PutMapping("/competencias/{id}/lista-buena-fe/cabecera")
	public DatosListaRespuesta guardarCabecera(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CabeceraListaSolicitud solicitud, HttpServletRequest request) {
		return servicio.guardarCabecera(UsuarioAutenticado.desde(jwt), id, solicitud, DatosSolicitud.de(request));
	}

	@PutMapping("/competencias/{id}/lista-buena-fe/responsables/{funcion}")
	public DatosListaRespuesta guardarReemplazo(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable FuncionResponsable funcion, @Valid @RequestBody ResponsableSolicitud solicitud,
			HttpServletRequest request) {
		return servicio.guardarReemplazo(UsuarioAutenticado.desde(jwt), id, funcion, solicitud, DatosSolicitud.de(request));
	}

	@PostMapping("/competencias/{id}/lista-buena-fe/responsables/{funcion}/restablecer")
	public DatosListaRespuesta quitarReemplazo(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable FuncionResponsable funcion, @RequestParam long versionEsperada, HttpServletRequest request) {
		return servicio.quitarReemplazo(UsuarioAutenticado.desde(jwt), id, funcion, versionEsperada,
				DatosSolicitud.de(request));
	}
}
