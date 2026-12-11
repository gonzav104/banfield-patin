package com.banfieldpatin.backend.licencias.transferencias;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.licencias.transferencias.dto.AnulacionTransferencia;
import com.banfieldpatin.backend.licencias.transferencias.dto.RegistroTransferencia;
import com.banfieldpatin.backend.licencias.transferencias.dto.ResumenTransferencias;
import com.banfieldpatin.backend.licencias.transferencias.dto.TransferenciasLicencia;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Transferencias del club a la federación por licencia y su resumen por temporada (U22-7b). ADMIN con MFA, CSRF al escribir. */
@RestController
public class TransferenciaFederacionController {

	private static final String LICENCIA = "/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}"
			+ "/transferencia-federacion";

	private final TransferenciaFederacionService servicio;

	public TransferenciaFederacionController(TransferenciaFederacionService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/temporadas/{temporadaId}/transferencias-federacion")
	public ResumenTransferencias resumen(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID temporadaId) {
		return servicio.resumen(UsuarioAutenticado.desde(jwt), temporadaId);
	}

	@GetMapping(LICENCIA)
	public TransferenciasLicencia consultar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId);
	}

	@PostMapping(LICENCIA)
	public ResponseEntity<TransferenciasLicencia> registrar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @Valid @RequestBody RegistroTransferencia pedido,
			HttpServletRequest request) {
		TransferenciasLicencia detalle = servicio.registrar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId,
				pedido, DatosSolicitud.de(request));
		return ResponseEntity.created(URI.create("/api/admin/deportistas/" + deportistaId + "/temporadas/" + temporadaId
				+ "/licencias/" + licenciaId + "/transferencia-federacion")).body(detalle);
	}

	@PostMapping(LICENCIA + "/{transferenciaId}/anulacion")
	public TransferenciasLicencia anular(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable UUID licenciaId, @PathVariable UUID transferenciaId,
			@Valid @RequestBody AnulacionTransferencia pedido, HttpServletRequest request) {
		return servicio.anular(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, licenciaId, transferenciaId, pedido,
				DatosSolicitud.de(request));
	}
}
