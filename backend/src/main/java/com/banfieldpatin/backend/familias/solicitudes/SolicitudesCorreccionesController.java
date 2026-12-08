package com.banfieldpatin.backend.familias.solicitudes;

import static com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudCorreccionDtos.*;

import java.net.URI;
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
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Correction requests of athletes (U21-BIS C5-2) and of verified adults (C5-4). The security chain requires the FAMILIA role under {@code /api/familia/**}; school,
 * family and account come from the token. Personal data: never cached.
 */
@RestController
@RequestMapping(SolicitudesCorreccionesController.RUTA)
public class SolicitudesCorreccionesController {
	static final String RUTA = "/api/familia/solicitudes/correcciones";
	private final SolicitudesCorreccionesService servicio;

	public SolicitudesCorreccionesController(SolicitudesCorreccionesService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public ResponseEntity<Pagina<Resumen>> listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return noStore(servicio.listar(UsuarioAutenticado.desde(jwt), Pagina.pedir(page, size)));
	}

	@GetMapping("/{id}")
	public ResponseEntity<Detalle> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return noStore(servicio.consultar(UsuarioAutenticado.desde(jwt), id));
	}

	@PostMapping
	public ResponseEntity<ResultadoAlta> crear(@AuthenticationPrincipal Jwt jwt, @RequestHeader("Idempotency-Key") UUID clave,
			@Valid @RequestBody Alta alta, HttpServletRequest request) {
		var resultado = servicio.crear(UsuarioAutenticado.desde(jwt), clave, alta, DatosSolicitud.de(request));
		if (resultado.codigo() == 201) {
			return ResponseEntity.created(URI.create(RUTA + "/" + resultado.respuesta().id()))
					.cacheControl(CacheControl.noStore()).body(resultado.respuesta());
		}
		return noStore(resultado.respuesta());
	}

	@PutMapping("/{id}")
	public ResponseEntity<Detalle> corregir(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody Cambio cambio, HttpServletRequest request) {
		return noStore(servicio.corregir(UsuarioAutenticado.desde(jwt), id, cambio, DatosSolicitud.de(request)));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> cancelar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam @PositiveOrZero long versionEsperada, HttpServletRequest request) {
		servicio.cancelar(UsuarioAutenticado.desde(jwt), id, versionEsperada, DatosSolicitud.de(request));
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	private static <T> ResponseEntity<T> noStore(T cuerpo) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cuerpo);
	}
}
