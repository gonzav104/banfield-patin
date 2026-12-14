package com.banfieldpatin.backend.competencias;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.competencias.dto.CandidatoRespuesta;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaRespuesta;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaResultado;
import com.banfieldpatin.backend.competencias.dto.ConvocatoriaSolicitud;
import com.banfieldpatin.backend.competencias.dto.Desconvocatoria;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Convocatoria de una competencia (F6-2). ADMIN con MFA completo, CSRF en las escrituras; escuela de la sesión. */
@RestController
@RequestMapping("/api/admin/competencias/{id}")
public class ConvocatoriaAdminController {

	private final ConvocatoriaAdminService servicio;

	public ConvocatoriaAdminController(ConvocatoriaAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/candidatos")
	public Pagina<CandidatoRespuesta> candidatos(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.candidatos(UsuarioAutenticado.desde(jwt), id, Pagina.pedir(page, size));
	}

	@GetMapping("/convocatorias")
	public Pagina<ConvocatoriaRespuesta> listar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.listar(UsuarioAutenticado.desde(jwt), id, Pagina.pedir(page, size));
	}

	@PostMapping("/convocatorias")
	public ConvocatoriaResultado convocar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody ConvocatoriaSolicitud solicitud, HttpServletRequest request) {
		return servicio.convocar(UsuarioAutenticado.desde(jwt), id, solicitud.deportistaIds(), DatosSolicitud.de(request));
	}

	@PostMapping("/convocatorias/todos")
	public ConvocatoriaResultado convocarTodos(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			HttpServletRequest request) {
		return servicio.convocarTodos(UsuarioAutenticado.desde(jwt), id, DatosSolicitud.de(request));
	}

	@PostMapping("/convocatorias/{convocatoriaId}/desconvocar")
	public ConvocatoriaRespuesta desconvocar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable UUID convocatoriaId, @Valid @RequestBody Desconvocatoria solicitud, HttpServletRequest request) {
		return servicio.desconvocar(UsuarioAutenticado.desde(jwt), id, convocatoriaId, solicitud,
				DatosSolicitud.de(request));
	}
}
