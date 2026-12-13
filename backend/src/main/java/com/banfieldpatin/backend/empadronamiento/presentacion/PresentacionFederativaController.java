package com.banfieldpatin.backend.empadronamiento.presentacion;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.descarga.CsrfDescarga;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Preparación asistida de un trámite federativo (U22-8): ADMIN, sin caché y auditada. No envía nada a la federación. */
@RestController
@RequestMapping("/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}")
public class PresentacionFederativaController {

	private final PreparacionFederativaService preparacion;
	private final PaqueteZipService zip;
	private final CsrfTokenRepository csrf;
	private final EnvioFederativoService envios;
	private final EntregaExtensionService entregas;

	public PresentacionFederativaController(PreparacionFederativaService preparacion, PaqueteZipService zip,
			CsrfTokenRepository csrf, EnvioFederativoService envios, EntregaExtensionService entregas) {
		this.entregas = entregas;
		this.envios = envios;
		this.preparacion = preparacion;
		this.zip = zip;
		this.csrf = csrf;
	}

	@GetMapping
	public ResponseEntity<PaqueteFederativo> paquete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite, HttpServletRequest solicitud) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preparacion.preparar(
				UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, tramite, DatosSolicitud.de(solicitud)));
	}

	/** Mismas reglas que la descarga de un documento (MFA, CSRF por cabecera, sin HEAD, sin caché). */
	@GetMapping("/documentos.zip")
	public void documentos(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite, @RequestParam String huella,
			HttpServletRequest solicitud, HttpServletResponse respuesta)
			throws HttpRequestMethodNotSupportedException, IOException {
		if ("HEAD".equalsIgnoreCase(solicitud.getMethod())) {
			throw new HttpRequestMethodNotSupportedException("HEAD", Set.of("GET"));
		}
		CsrfDescarga.exigir(solicitud, csrf);
		zip.entregar(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, tramite, huella,
				DatosSolicitud.de(solicitud), contenido -> {
					respuesta.setContentType("application/zip");
					respuesta.setContentLengthLong(contenido.length);
					respuesta.setHeader("Content-Disposition", ContentDisposition.attachment()
							.filename("documentos-" + tramite.perfil() + ".zip").build().toString());
					respuesta.setHeader("X-Content-Type-Options", "nosniff");
					respuesta.setHeader("Cache-Control", "no-store");
					respuesta.getOutputStream().write(contenido);
				});
	}

	/** ADMIN confirma que revisó la preparación y que va a enviarla en el formulario de la federación. */
	@PostMapping("/envios")
	public ResponseEntity<PaqueteFederativo> iniciar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite,
			@Valid @RequestBody InicioEnvioSolicitud pedido, HttpServletRequest solicitud) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(envios.iniciar(
				UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, tramite, pedido, DatosSolicitud.de(solicitud)));
	}

	@PostMapping("/envios/{envioId}/resolucion")
	public ResponseEntity<PaqueteFederativo> resolver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite, @PathVariable UUID envioId,
			@Valid @RequestBody ResolucionEnvioSolicitud pedido, HttpServletRequest solicitud) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(envios.resolver(UsuarioAutenticado.desde(jwt),
				deportistaId, temporadaId, tramite, envioId, pedido, DatosSolicitud.de(solicitud)));
	}

	/** Datos para la extensión: solo con el envío habilitado y los datos revisados todavía vigentes. */
	@GetMapping("/envios/{envioId}/entrega")
	public ResponseEntity<EntregaExtension> entrega(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite, @PathVariable UUID envioId,
			HttpServletRequest solicitud) throws HttpRequestMethodNotSupportedException {
		// Un HEAD no entrega nada y no debe quedar auditado como entrega.
		if ("HEAD".equalsIgnoreCase(solicitud.getMethod())) {
			throw new HttpRequestMethodNotSupportedException("HEAD", Set.of("GET"));
		}
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(entregas.datos(UsuarioAutenticado.desde(jwt),
				deportistaId, temporadaId, tramite, envioId, DatosSolicitud.de(solicitud)));
	}

	/** Un documento del envío para la extensión, con las reglas de una descarga (CSRF por cabecera, sin HEAD, sin caché). */
	@GetMapping("/envios/{envioId}/documentos/{documentoId}")
	public void documentoDeEnvio(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID deportistaId,
			@PathVariable UUID temporadaId, @PathVariable TramiteFederativo tramite, @PathVariable UUID envioId,
			@PathVariable UUID documentoId, HttpServletRequest solicitud, HttpServletResponse respuesta)
			throws HttpRequestMethodNotSupportedException, IOException {
		if ("HEAD".equalsIgnoreCase(solicitud.getMethod())) {
			throw new HttpRequestMethodNotSupportedException("HEAD", Set.of("GET"));
		}
		CsrfDescarga.exigir(solicitud, csrf);
		entregas.entregarDocumento(UsuarioAutenticado.desde(jwt), deportistaId, temporadaId, tramite, envioId, documentoId,
				DatosSolicitud.de(solicitud), documento -> {
					String nombre = documento.nombreArchivo();
					respuesta.setContentType(nombre.endsWith(".pdf") ? "application/pdf"
							: nombre.endsWith(".png") ? "image/png" : "image/jpeg");
					respuesta.setContentLengthLong(documento.contenido().length);
					respuesta.setHeader("Content-Disposition",
							ContentDisposition.attachment().filename(nombre).build().toString());
					respuesta.setHeader("X-Content-Type-Options", "nosniff");
					respuesta.setHeader("Cache-Control", "no-store");
					respuesta.setHeader("Content-Security-Policy", "sandbox; default-src 'none'");
					respuesta.getOutputStream().write(documento.contenido());
				});
	}
}
