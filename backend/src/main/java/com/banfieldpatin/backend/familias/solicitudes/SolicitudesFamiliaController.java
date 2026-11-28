package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;

@RestController
@RequestMapping("/api/familia/solicitudes/deportistas")
public class SolicitudesFamiliaController {
	private final SolicitudesFamiliaService servicio;

	public SolicitudesFamiliaController(SolicitudesFamiliaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ResponseEntity<List<Resumen>> listar(@AuthenticationPrincipal Jwt jwt) {
		return noCache(servicio.listar(UsuarioAutenticado.desde(jwt)));
	}

	@GetMapping("/{id}")
	public ResponseEntity<SolicitudDetalle> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return noCache(servicio.consultar(UsuarioAutenticado.desde(jwt), id));
	}

	@PostMapping
	public ResponseEntity<ResultadoAlta> crear(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader("Idempotency-Key") UUID clave, @Valid @RequestBody Alta alta, HttpServletRequest request) {
		var resultado = servicio.crear(UsuarioAutenticado.desde(jwt), clave, alta, DatosSolicitud.de(request));
		if (resultado.codigo() == 201) {
			return ResponseEntity.created(URI.create("/api/familia/solicitudes/deportistas/" + resultado.respuesta().id()))
					.cacheControl(CacheControl.noStore()).body(resultado.respuesta());
		}
		return noCache(resultado.respuesta());
	}

	@PutMapping("/{id}")
	public ResponseEntity<SolicitudDetalle> corregir(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody Correccion correccion, HttpServletRequest request) {
		return noCache(servicio.corregir(UsuarioAutenticado.desde(jwt), id, correccion, DatosSolicitud.de(request)));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> cancelar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam @PositiveOrZero long versionEsperada, HttpServletRequest request) {
		servicio.cancelar(UsuarioAutenticado.desde(jwt), id, versionEsperada, DatosSolicitud.de(request));
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	private static <T> ResponseEntity<T> noCache(T contenido) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(contenido);
	}
}
