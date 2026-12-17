package com.banfieldpatin.backend.lbf;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.descarga.CsrfDescarga;
import com.banfieldpatin.backend.lbf.dto.ConfirmarListaSolicitud;
import com.banfieldpatin.backend.lbf.dto.VersionLista;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Descarga del borrador y versiones definitivas (F7-6). Solo ADMIN; los archivos nunca se cachean. */
@RestController
@RequestMapping("/api/admin/competencias/{id}/lista-buena-fe")
public class ListaVersionController {

	private final ListaVersionService servicio;

	private final CsrfTokenRepository csrf;

	public ListaVersionController(ListaVersionService servicio, CsrfTokenRepository csrf) {
		this.servicio = servicio;
		this.csrf = csrf;
	}

	@PostMapping(value = "/borrador", produces = ListaVersionService.TIPO_XLSX)
	public ResponseEntity<byte[]> borrador(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			HttpServletRequest request) {
		return adjunto(servicio.borrador(UsuarioAutenticado.desde(jwt), id, DatosSolicitud.de(request)));
	}

	@GetMapping("/versiones")
	public List<VersionLista> versiones(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return servicio.versiones(UsuarioAutenticado.desde(jwt), id);
	}

	@PostMapping("/versiones")
	public VersionLista confirmar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody ConfirmarListaSolicitud solicitud, HttpServletRequest request) {
		return servicio.confirmar(UsuarioAutenticado.desde(jwt), id, solicitud.revision(), DatosSolicitud.de(request));
	}

	@GetMapping(value = "/versiones/{numero}/archivo", produces = ListaVersionService.TIPO_XLSX)
	public ResponseEntity<byte[]> descargar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@PathVariable int numero, HttpServletRequest request) throws HttpRequestMethodNotSupportedException {
		// Igual que las descargas de documentos: sin HEAD y con CSRF, porque cada entrega se audita.
		if ("HEAD".equalsIgnoreCase(request.getMethod())) {
			throw new HttpRequestMethodNotSupportedException("HEAD", Set.of("GET"));
		}
		CsrfDescarga.exigir(request, csrf);
		return adjunto(servicio.descargar(UsuarioAutenticado.desde(jwt), id, numero, DatosSolicitud.de(request)));
	}

	private static ResponseEntity<byte[]> adjunto(ListaVersionService.Archivo archivo) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.contentType(MediaType.parseMediaType(ListaVersionService.TIPO_XLSX))
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(archivo.nombre()).build().toString())
				.body(archivo.bytes());
	}
}
