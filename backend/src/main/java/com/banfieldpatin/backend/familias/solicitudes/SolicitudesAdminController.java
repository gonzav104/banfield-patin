package com.banfieldpatin.backend.familias.solicitudes;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos;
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
	private final ResolucionResponsabilidadService c4;

	SolicitudesAdminController(SolicitudesAdminService servicio, ResolucionResponsabilidadService c4) {
		this.servicio = servicio;
		this.c4 = c4;
	}

	@GetMapping
	public ResponseEntity<Bandeja> listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) UUID familiaId, @RequestParam(required = false) Estado estado,
			@RequestParam(defaultValue = "ALTA_DEPORTISTA") Tipo tipo, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		var admin = UsuarioAutenticado.desde(jwt);
		var pagina = Pagina.pedir(page, size);
		var bandeja = tipo == Tipo.RESPONSABILIDAD
				? c4.listar(admin, familiaId, estado, pagina) : servicio.listar(admin, familiaId, estado, pagina);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bandeja);
	}

	@GetMapping("/{id}")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "application/json",
			schema = @Schema(anyOf = {Detalle.class, ResolucionResponsabilidadDtos.Detalle.class})))
	public ResponseEntity<?> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		var admin = UsuarioAutenticado.desde(jwt);
		Object detalle = c4.tipo(admin, id).orElse(null) == Tipo.RESPONSABILIDAD ? c4.consultar(admin, id) : servicio.consultar(admin, id);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(detalle);
	}

	@PostMapping("/{id}/resolucion")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "application/json",
			schema = @Schema(anyOf = {Resultado.class, ResolucionResponsabilidadDtos.Resultado.class})))
	public ResponseEntity<?> resolver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json",
					schema = @Schema(anyOf = {Resolucion.class, ResolucionResponsabilidadDtos.ResolucionC4.class})))
			@Valid @RequestBody ResolucionResponsabilidadDtos.Entrada orden, HttpServletRequest peticion) {
		var admin = UsuarioAutenticado.desde(jwt);
		var tipoPersistido = c4.tipo(admin, id);
		boolean responsabilidad = tipoPersistido.orElse(null) == Tipo.RESPONSABILIDAD;
		boolean exclusivaC4 = orden.accion() == ResolucionResponsabilidadDtos.Accion.CONFIRMAR;
		boolean exclusivaC3 = orden.accion() == ResolucionResponsabilidadDtos.Accion.CREAR_Y_VINCULAR
				|| orden.accion() == ResolucionResponsabilidadDtos.Accion.VINCULAR_EXISTENTE;
		if (exclusivaC4 && tipoPersistido.isEmpty()) {
			throw ResolucionResponsabilidadService.error("SOLICITUD_NO_ENCONTRADA");
		}
		if ((responsabilidad && (exclusivaC3 || orden.referenciaDeportista() != null)) || (!responsabilidad && exclusivaC4)) {
			throw new HttpMessageNotReadableException("Acción no admitida", new ServletServerHttpRequest(peticion));
		}
		Object resultado = responsabilidad ? c4.resolver(admin, id, orden)
				: servicio.resolver(admin, id, orden.comoC3(), DatosSolicitud.de(peticion));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resultado);
	}
}
