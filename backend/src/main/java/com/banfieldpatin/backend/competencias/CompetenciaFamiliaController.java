package com.banfieldpatin.backend.competencias;

import com.banfieldpatin.backend.seguridad.ServicioTokens;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.competencias.dto.CompetenciasDeFamilia;
import com.banfieldpatin.backend.competencias.dto.DeportistaConvocado;
import com.banfieldpatin.backend.competencias.dto.DetalleCompetenciaDeFamilia;
import com.banfieldpatin.backend.competencias.dto.RespuestaSolicitud;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Competencias para FAMILIA (F6-3; la cadena de seguridad exige el rol en {@code /api/familia/**}). La escuela y la familia
 * salen de la sesión. Datos de menores: nunca se cachean.
 */
@RestController
@RequestMapping("/api/familia/competencias")
public class CompetenciaFamiliaController {

	private final CompetenciaFamiliaService servicio;

	public CompetenciaFamiliaController(CompetenciaFamiliaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ResponseEntity<CompetenciasDeFamilia> listar(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "Filtra antes de paginar y ordena según la situación; sin él, todas por fecha descendente") @RequestParam(required = false) SituacionFamilia situacion,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return sinCache(servicio.listar(UsuarioAutenticado.desde(jwt), situacion, Pagina.pedir(page, size)));
	}

	@GetMapping("/{id}")
	public ResponseEntity<DetalleCompetenciaDeFamilia> obtener(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return sinCache(servicio.obtener(UsuarioAutenticado.desde(jwt), id));
	}

	@PutMapping("/{id}/deportistas/{deportistaId}/respuesta")
	public ResponseEntity<DeportistaConvocado> responder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable UUID deportistaId, @Valid @RequestBody RespuestaSolicitud solicitud, HttpServletRequest request) {
		return sinCache(servicio.responder(UsuarioAutenticado.desde(jwt), ServicioTokens.versionSesion(jwt), id, deportistaId, solicitud,
				DatosSolicitud.de(request)));
	}

	private static <T> ResponseEntity<T> sinCache(T cuerpo) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cuerpo);
	}
}
