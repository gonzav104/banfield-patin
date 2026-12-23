package com.banfieldpatin.backend.deportistas;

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

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.FiltroEstado;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.deportistas.dto.DeportistaActualizacion;
import com.banfieldpatin.backend.deportistas.dto.DeportistaDetalle;
import com.banfieldpatin.backend.deportistas.dto.DeportistaSolicitud;
import com.banfieldpatin.backend.deportistas.dto.DeportistaVersionEsperada;
import com.banfieldpatin.backend.ficha.FiltroDeportivo;
import com.banfieldpatin.backend.ficha.ListadoDeportistas;
import com.banfieldpatin.backend.ficha.ListadoDeportistasService;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Gestion de deportistas para ADMIN (la cadena de seguridad protege /api/admin/**). La escuela y el actor salen del JWT.
 * No hay DELETE ni PATCH (405 METODO_NO_PERMITIDO): un deportista se desactiva, nunca se borra. Editar, activar y
 * desactivar exigen la revision observada ({@code versionEsperada}); el alta no (un deportista nuevo no tiene revision).
 */
@RestController
@RequestMapping("/api/admin/deportistas")
public class DeportistaAdminController {

	private final DeportistaAdminService servicio;

	private final ListadoDeportistasService listado;

	public DeportistaAdminController(DeportistaAdminService servicio, ListadoDeportistasService listado) {
		this.servicio = servicio;
		this.listado = listado;
	}

	@GetMapping
	public ListadoDeportistas listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) String estado,
			@RequestParam(defaultValue = "") String busqueda,
			@RequestParam(required = false) UUID temporadaId,
			@RequestParam(defaultValue = "") String categoria,
			@RequestParam(defaultValue = "") String divisional,
			@RequestParam(defaultValue = "false") boolean incluirEstados,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		return listado.listar(UsuarioAutenticado.desde(jwt), FiltroEstado.de(estado, FiltroEstado.ACTIVOS), busqueda,
				new FiltroDeportivo(temporadaId, categoria, divisional), incluirEstados,
				Pagina.pedir(page, size));
	}

	@PostMapping
	public ResponseEntity<DeportistaDetalle> crear(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody DeportistaSolicitud solicitud, HttpServletRequest request) {
		DeportistaDetalle creado = servicio.crear(UsuarioAutenticado.desde(jwt), solicitud, DatosSolicitud.de(request));
		return ResponseEntity.created(URI.create("/api/admin/deportistas/" + creado.id())).body(creado);
	}

	@GetMapping("/{id}")
	public DeportistaDetalle obtener(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return servicio.obtener(UsuarioAutenticado.desde(jwt), id);
	}

	@PutMapping("/{id}")
	public DeportistaDetalle actualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody DeportistaActualizacion solicitud, HttpServletRequest request) {
		return servicio.actualizar(UsuarioAutenticado.desde(jwt), id, solicitud, DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/activar")
	public DeportistaDetalle activar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody DeportistaVersionEsperada solicitud, HttpServletRequest request) {
		return servicio.activar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(),
				DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/desactivar")
	public DeportistaDetalle desactivar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody DeportistaVersionEsperada solicitud, HttpServletRequest request) {
		return servicio.desactivar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(),
				DatosSolicitud.de(request));
	}
}
