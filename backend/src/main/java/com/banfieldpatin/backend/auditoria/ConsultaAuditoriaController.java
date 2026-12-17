package com.banfieldpatin.backend.auditoria;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.auditoria.AccionAuditoria;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.compartido.web.Pagina;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;

@RestController
public class ConsultaAuditoriaController {

	private final ConsultaAuditoriaService servicio;

	public ConsultaAuditoriaController(ConsultaAuditoriaService servicio) {
		this.servicio = servicio;
	}

	@GetMapping("/api/admin/auditoria")
	public Pagina<EventoConsultado> consultar(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
			@RequestParam(required = false) AccionAuditoria accion, @RequestParam(required = false) String recurso,
			@RequestParam(required = false) UUID usuarioId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + Pagina.TAMANIO_POR_DEFECTO) int size, HttpServletRequest request) {
		return servicio.consultar(UsuarioAutenticado.desde(jwt),
				new ConsultaAuditoriaService.Criterios(desde, hasta, accion, recurso, usuarioId), Pagina.pedir(page, size),
				DatosSolicitud.de(request));
	}

	@GetMapping("/api/admin/auditoria/filtros")
	public FiltrosAuditoria filtros(@AuthenticationPrincipal Jwt jwt) {
		return servicio.filtros(UsuarioAutenticado.desde(jwt));
	}
}
