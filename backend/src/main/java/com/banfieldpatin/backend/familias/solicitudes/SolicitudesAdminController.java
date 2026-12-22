package com.banfieldpatin.backend.familias.solicitudes;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionCorreccionDtos;
import com.banfieldpatin.backend.familias.solicitudes.dto.ResolucionResponsabilidadDtos;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resolucion;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Resultado;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Bandeja;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Detalle;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.FiltroTipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudAdminDtos.Tipo;
import com.banfieldpatin.backend.familias.solicitudes.dto.SolicitudFamiliaDtos.Estado;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

@RestController
@RequestMapping("/api/admin/solicitudes-familiares")
public class SolicitudesAdminController {

	private final SolicitudesAdminService servicio;
	private final ResolucionResponsabilidadService c4;

	private final ResolucionCorreccionService c5;
	private final BandejaUnificadaService todas;

	SolicitudesAdminController(SolicitudesAdminService servicio, ResolucionResponsabilidadService c4,
			ResolucionCorreccionService c5, BandejaUnificadaService todas) {
		this.todas = todas;
		this.servicio = servicio;
		this.c4 = c4;
		this.c5 = c5;
	}

	@GetMapping
	public ResponseEntity<Bandeja> listar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) UUID familiaId, @RequestParam(required = false) Estado estado,
			@Parameter(description = "Tipo de solicitud, o TODAS para todos los tipos habilitados en una sola lista paginada. "
					+ "Si se omite, ALTA_DEPORTISTA.")
			@RequestParam(defaultValue = "ALTA_DEPORTISTA") FiltroTipo tipo, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size) {
		var admin = UsuarioAutenticado.desde(jwt);
		var pagina = Pagina.pedir(page, size);
		var bandeja = tipo == FiltroTipo.TODAS ? todas.listar(admin, familiaId, estado, pagina)
				: tipo.tipo().esCorreccion() ? c5.listar(admin, familiaId, estado, pagina, tipo.tipo())
				: tipo == FiltroTipo.RESPONSABILIDAD
				? c4.listar(admin, familiaId, estado, pagina) : servicio.listar(admin, familiaId, estado, pagina);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bandeja);
	}

	@GetMapping("/{id}")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "application/json",
			schema = @Schema(anyOf = {Detalle.class, ResolucionResponsabilidadDtos.Detalle.class,
					ResolucionCorreccionDtos.Detalle.class, ResolucionCorreccionDtos.DetalleAdulto.class})))
	public ResponseEntity<?> consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		var admin = UsuarioAutenticado.desde(jwt);
		Tipo tipo = c4.tipo(admin, id).orElse(null);
		Object detalle = tipo == Tipo.CORRECCION_IDENTIDAD_ADULTO ? c5.consultarAdulto(admin, id)
				: tipo != null && tipo.esCorreccion() ? c5.consultar(admin, id)
				: tipo == Tipo.RESPONSABILIDAD ? c4.consultar(admin, id) : servicio.consultar(admin, id);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(detalle);
	}

	@PostMapping("/{id}/resolucion")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "application/json",
			schema = @Schema(anyOf = {Resultado.class, ResolucionResponsabilidadDtos.Resultado.class,
					ResolucionCorreccionDtos.Resultado.class, ResolucionCorreccionDtos.ResultadoAdulto.class})))
	public ResponseEntity<?> resolver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json",
					schema = @Schema(anyOf = {Resolucion.class, ResolucionResponsabilidadDtos.ResolucionC4.class,
							ResolucionCorreccionDtos.ResolucionC5.class, ResolucionCorreccionDtos.ResolucionAdulto.class})))
			@Valid @RequestBody ResolucionResponsabilidadDtos.Entrada orden, BindingResult validacion,
			HttpServletRequest peticion) {
		var recortada = orden.conMotivoDetalleRecortado();
		if (validacion.hasErrors() && !longitudValidaTrasRecortar(validacion, recortada)) {
			throw errorValidacion(validacion);
		}
		var admin = UsuarioAutenticado.desde(jwt);
		Optional<Tipo> tipoPersistido;
		try {
			tipoPersistido = c4.tipo(admin, id);
		} catch (ExcepcionNegocio e) {
			// Si no se puede acreditar que es C4, no se flexibiliza la validación original.
			if (validacion.hasErrors()) {
				throw errorValidacion(validacion);
			}
			throw e;
		}
		boolean responsabilidad = tipoPersistido.orElse(null) == Tipo.RESPONSABILIDAD;
		if (validacion.hasErrors() && !responsabilidad) {
			throw errorValidacion(validacion);
		}
		boolean exclusivaC4 = orden.accion() == ResolucionResponsabilidadDtos.Accion.CONFIRMAR;
		boolean exclusivaC3 = orden.accion() == ResolucionResponsabilidadDtos.Accion.CREAR_Y_VINCULAR
				|| orden.accion() == ResolucionResponsabilidadDtos.Accion.VINCULAR_EXISTENTE;
		boolean correccion = tipoPersistido.map(Tipo::esCorreccion).orElse(false);
		if ((exclusivaC4 || orden.isPropiaDeCorreccion()) && tipoPersistido.isEmpty()) {
			throw ResolucionResponsabilidadService.error("SOLICITUD_NO_ENCONTRADA");
		}
		boolean adulto = tipoPersistido.orElse(null) == Tipo.CORRECCION_IDENTIDAD_ADULTO;
		// Cada corrección admite solo la revisión del registro que corrige.
		var versionAjena = adulto ? orden.versionDeportistaEsperada() : orden.versionTutorEsperada();
		if (((responsabilidad || correccion) && (exclusivaC3 || orden.referenciaDeportista() != null))
				|| (correccion && versionAjena != null)
				|| (!responsabilidad && exclusivaC4) || (!correccion && orden.isPropiaDeCorreccion())) {
			throw new HttpMessageNotReadableException("Acción no admitida", new ServletServerHttpRequest(peticion));
		}
		Object resultado = adulto ? c5.resolverAdulto(admin, id, recortada)
				: correccion ? c5.resolver(admin, id, recortada)
				: responsabilidad ? c4.resolver(admin, id, recortada)
				: servicio.resolver(admin, id, orden.comoC3(), DatosSolicitud.de(peticion));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resultado);
	}

	// Solo C4 admite medir el detalle después del recorte; cualquier otro error conserva la validación compartida.
	private static boolean longitudValidaTrasRecortar(BindingResult validacion, ResolucionResponsabilidadDtos.Entrada orden) {
		var error = validacion.getFieldError("motivoDetalle");
		return validacion.getErrorCount() == 1 && error != null && "Size".equals(error.getCode())
				&& orden.accion() == ResolucionResponsabilidadDtos.Accion.OBSERVAR
				&& orden.motivoDetalle() != null && orden.motivoDetalle().length() <= 500;
	}

	private static ExcepcionNegocio errorValidacion(BindingResult validacion) {
		var detalles = validacion.getFieldErrors().stream()
				.map(error -> new DetalleError(error.getField(), error.getDefaultMessage())).toList();
		return new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos inválidos en la solicitud.", detalles);
	}
}
