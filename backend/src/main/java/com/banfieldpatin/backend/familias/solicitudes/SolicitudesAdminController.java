package com.banfieldpatin.backend.familias.solicitudes;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resolucion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resultado;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Detalle;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
@RequestMapping("/api/admin/solicitudes-familiares")
public class SolicitudesAdminController {

	private final SolicitudesAdminService servicio;

	SolicitudesAdminController(SolicitudesAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ResponseEntity<Bandeja> listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) UUID familiaId, @RequestParam(required = false) Estado estado,
			@RequestParam(defaultValue = "ALTA_DEPORTISTA") Tipo tipo, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(servicio.listar(UsuarioAutenticado.desde(jwt), familiaId, estado, Pagina.pedir(page, size)));
	}

	@GetMapping("/{id}")
	public ResponseEntity<Detalle> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.consultar(UsuarioAutenticado.desde(jwt), id));
	}

	@PostMapping("/{id}/resolucion")
	public ResponseEntity<Resultado> resolver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody Resolucion resolucion, HttpServletRequest peticion) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(servicio.resolver(UsuarioAutenticado.desde(jwt), id, resolucion, DatosSolicitud.de(peticion)));
	}
}
