package com.banfieldpatin.backend.licencias;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.licencias.dto.AltaLicencia;
import com.banfieldpatin.backend.licencias.dto.CancelacionCambio;
import com.banfieldpatin.backend.licencias.dto.EfectivizacionCambio;
import com.banfieldpatin.backend.licencias.dto.LicenciaDetalle;
import com.banfieldpatin.backend.licencias.dto.LicenciasTemporada;
import com.banfieldpatin.backend.licencias.dto.RegistroPago;
import com.banfieldpatin.backend.licencias.dto.TransicionLicencia;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * Licencias competitivas de un deportista en una temporada (U22-3). ADMIN con MFA completo ({@code /api/admin/**}), CSRF
 * en las escrituras; la escuela sale de la sesión.
 */
@RestController
@RequestMapping("/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias")
public class LicenciaAdminController {

	private final LicenciaAdminService servicio;

	public LicenciaAdminController(LicenciaAdminService servicio) {
		this.servicio = servicio;
	}

	@GetMapping
	public LicenciasTemporada listar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId) {
		return servicio.listar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId);
	}

	@PostMapping
	public ResponseEntity<LicenciaDetalle> registrar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @Valid @RequestBody AltaLicencia alta, HttpServletRequest request) {
		LicenciaDetalle detalle = servicio.registrar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, alta,
				DatosSolicitud.de(request));
		return ResponseEntity.created(coleccion(deportistaId, temporadaId)).body(detalle);
	}

	@PostMapping("/cambio")
	public ResponseEntity<LicenciaDetalle> solicitarCambio(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @Valid @RequestBody AltaLicencia alta, HttpServletRequest request) {
		LicenciaDetalle detalle = servicio.solicitarCambio(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, alta,
				DatosSolicitud.de(request));
		return ResponseEntity.created(coleccion(deportistaId, temporadaId)).body(detalle);
	}

	@PostMapping("/{licenciaId}/transicion")
	public LicenciaDetalle transicionar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @Valid @RequestBody TransicionLicencia pedido,
			HttpServletRequest request) {
		return servicio.transicionar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId, pedido,
				DatosSolicitud.de(request));
	}

	@PostMapping("/{licenciaId}/efectivizar")
	public LicenciasTemporada efectivizarCambio(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @Valid @RequestBody EfectivizacionCambio pedido,
			HttpServletRequest request) {
		return servicio.efectivizarCambio(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId, pedido,
				DatosSolicitud.de(request));
	}

	@PostMapping("/{licenciaId}/cancelar")
	public LicenciasTemporada cancelarCambio(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @Valid @RequestBody CancelacionCambio pedido,
			HttpServletRequest request) {
		return servicio.cancelarCambio(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId, pedido,
				DatosSolicitud.de(request));
	}

	@PostMapping("/{licenciaId}/pago")
	public ResponseEntity<LicenciaDetalle> registrarPago(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @Valid @RequestBody RegistroPago pedido,
			HttpServletRequest request) {
		return ResponseEntity.created(coleccion(deportistaId, temporadaId)).body(servicio.registrarPago(
				UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId, pedido, DatosSolicitud.de(request)));
	}

	private static URI coleccion(UUID deportistaId, UUID temporadaId) {
		return URI.create("/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId + "/licencias");
	}
}
