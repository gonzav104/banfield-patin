package com.banfieldpatin.backend.competencias;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.competencias.dto.ConsolidadoRespuesta;
import com.banfieldpatin.backend.competencias.dto.EntradaHistorialConvocatoria;
import com.banfieldpatin.backend.competencias.dto.FilaConsolidado;
import com.banfieldpatin.backend.competencias.dto.RespuestaAdminSolicitud;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Consolidado de una competencia (F6-4). ADMIN con MFA completo, CSRF en la escritura; escuela de la sesión. */
@RestController
@RequestMapping("/api/admin/competencias/{id}")
public class ConsolidadoAdminController {

	private final ConsolidadoAdminService servicio;

	public ConsolidadoAdminController(ConsolidadoAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/consolidado")
	public ConsolidadoRespuesta consolidado(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(required = false) EstadoInscripcion respuesta,
			@RequestParam(defaultValue = "false") boolean desconvocados,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.consolidado(UsuarioAutenticado.desde(jwt), id, respuesta, desconvocados, Pagina.pedir(page, size));
	}

	@PutMapping("/convocatorias/{convocatoriaId}/respuesta")
	public FilaConsolidado responder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable UUID convocatoriaId, @Valid @RequestBody RespuestaAdminSolicitud solicitud,
			HttpServletRequest request) {
		return servicio.responder(UsuarioAutenticado.desde(jwt), id, convocatoriaId, solicitud, DatosSolicitud.de(request));
	}

	@GetMapping("/convocatorias/{convocatoriaId}/historial")
	public Pagina<EntradaHistorialConvocatoria> historial(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable UUID convocatoriaId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.historial(UsuarioAutenticado.desde(jwt), id, convocatoriaId, Pagina.pedir(page, size));
	}
}
