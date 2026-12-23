package com.banfieldpatin.backend.competencias;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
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

import com.banfieldpatin.backend.competencias.dto.CambioCompetencia;
import com.banfieldpatin.backend.competencias.dto.CambioEstadoCompetencia;
import com.banfieldpatin.backend.competencias.dto.CancelacionCompetencia;
import com.banfieldpatin.backend.competencias.dto.CompetenciaActualizacion;
import com.banfieldpatin.backend.competencias.dto.CompetenciaRespuesta;
import com.banfieldpatin.backend.competencias.dto.CompetenciaSolicitud;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Competencias (F6-1 y F6-2). ADMIN con MFA completo ({@code /api/admin/**}), CSRF en las escrituras; escuela de la sesión. */
@RestController
@RequestMapping("/api/admin/competencias")
public class CompetenciaAdminController {

	private final CompetenciaAdminService servicio;

	public CompetenciaAdminController(CompetenciaAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public Pagina<CompetenciaRespuesta> listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) UUID temporadaId,
			@RequestParam(required = false) EstadoCompetencia estado,
			@RequestParam(required = false) TipoCompetencia tipo,
			@Parameter(description = "Agrega a cada fila los totales de su convocatoria") @RequestParam(defaultValue = "false") boolean incluirConvocatoria,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.listar(UsuarioAutenticado.desde(jwt), temporadaId, estado, tipo, incluirConvocatoria,
				Pagina.pedir(page, size));
	}

	@PostMapping
	public ResponseEntity<CompetenciaRespuesta> crear(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody CompetenciaSolicitud solicitud, HttpServletRequest request) {
		CompetenciaRespuesta creada = servicio.crear(UsuarioAutenticado.desde(jwt), solicitud, DatosSolicitud.de(request));
		return ResponseEntity.created(URI.create("/api/admin/competencias/" + creada.id())).body(creada);
	}

	@GetMapping("/{id}")
	public CompetenciaRespuesta obtener(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return servicio.obtener(UsuarioAutenticado.desde(jwt), id);
	}

	@PutMapping("/{id}")
	public CompetenciaRespuesta actualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CompetenciaActualizacion solicitud, HttpServletRequest request) {
		return servicio.actualizar(UsuarioAutenticado.desde(jwt), id, solicitud, DatosSolicitud.de(request));
	}

	@GetMapping("/{id}/historial")
	public Pagina<CambioCompetencia> historial(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return servicio.historial(UsuarioAutenticado.desde(jwt), id, Pagina.pedir(page, size));
	}

	@PostMapping("/{id}/publicar")
	public CompetenciaRespuesta publicar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CambioEstadoCompetencia solicitud, HttpServletRequest request) {
		return servicio.publicar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/cerrar")
	public CompetenciaRespuesta cerrar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CambioEstadoCompetencia solicitud, HttpServletRequest request) {
		return servicio.cerrar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/finalizar")
	public CompetenciaRespuesta finalizar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CambioEstadoCompetencia solicitud, HttpServletRequest request) {
		return servicio.finalizar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/cancelar")
	public CompetenciaRespuesta cancelar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody CancelacionCompetencia solicitud, HttpServletRequest request) {
		return servicio.cancelar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), solicitud.motivo(),
				DatosSolicitud.de(request));
	}
}
