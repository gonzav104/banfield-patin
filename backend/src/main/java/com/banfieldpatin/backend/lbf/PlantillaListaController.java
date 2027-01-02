package com.banfieldpatin.backend.lbf;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.competencias.TipoCompetencia;
import com.banfieldpatin.backend.documentos.descarga.CsrfDescarga;
import com.banfieldpatin.backend.lbf.dto.PlantillaDisponible;
import com.banfieldpatin.backend.lbf.dto.PlantillaRespuesta;
import com.banfieldpatin.backend.lbf.dto.PlantillasPorTipo;
import com.banfieldpatin.backend.lbf.dto.VigenciaPlantillaSolicitud;
import com.banfieldpatin.backend.seguridad.UsuarioAutenticado;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import jakarta.validation.Valid;

/**
 * Plantillas oficiales de la lista (U10-BIS B2). Solo ADMIN. La carga pasa antes por {@code PreautorizacionCargaFiltro}, que controla la
 * bandera y la cuota sin leer el cuerpo.
 */
@RestController
@RequestMapping("/api/admin/lista-buena-fe/plantillas")
public class PlantillaListaController {

	private static final Set<String> PARTES = Set.of("archivo", "temporadaId", "tipo");

	private final PlantillaListaService servicio;
	private final CsrfTokenRepository csrf;

	public PlantillaListaController(PlantillaListaService servicio, CsrfTokenRepository csrf) {
		this.servicio = servicio;
		this.csrf = csrf;
	}

	@GetMapping
	public List<PlantillasPorTipo> listar(@AuthenticationPrincipal Jwt jwt, @RequestParam UUID temporadaId) {
		return servicio.listar(UsuarioAutenticado.desde(jwt), temporadaId);
	}

	@GetMapping("/disponibles")
	public ResponseEntity<List<PlantillaDisponible>> disponibles(@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.disponibles(UsuarioAutenticado.desde(jwt)));
	}

	/** El nombre original del archivo no se usa ni se guarda. */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<PlantillaRespuesta> cargar(@AuthenticationPrincipal Jwt jwt, @RequestParam UUID temporadaId,
			@RequestParam TipoCompetencia tipo, @RequestPart("archivo") MultipartFile archivo, HttpServletRequest request)
			throws IOException, ServletException {
		var nombres = request.getParts().stream().map(Part::getName).toList();
		if (nombres.size() != PARTES.size() || !PARTES.equals(nombres.stream().collect(Collectors.toSet())) || request.getQueryString() != null) {
			throw new ExcepcionNegocio(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida.");
		}
		var carga = servicio.cargar(UsuarioAutenticado.desde(jwt), temporadaId, tipo, archivo.getBytes(), DatosSolicitud.de(request));
		return ResponseEntity.status(carga.repetida() ? HttpStatus.OK : HttpStatus.CREATED).body(carga.plantilla());
	}

	@GetMapping(value = "/{id}/original", produces = ListaVersionService.TIPO_XLSX)
	public ResponseEntity<byte[]> original(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletRequest request)
			throws HttpRequestMethodNotSupportedException {
		// Igual que las descargas de documentos: sin HEAD y con CSRF, porque cada entrega se audita.
		if ("HEAD".equalsIgnoreCase(request.getMethod())) {
			throw new HttpRequestMethodNotSupportedException("HEAD", Set.of("GET"));
		}
		CsrfDescarga.exigir(request, csrf);
		return adjunto(servicio.original(UsuarioAutenticado.desde(jwt), id, DatosSolicitud.de(request)));
	}

	@PostMapping(value = "/{id}/prueba", produces = ListaVersionService.TIPO_XLSX)
	public ResponseEntity<byte[]> probar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletRequest request) {
		return adjunto(servicio.probar(UsuarioAutenticado.desde(jwt), id, DatosSolicitud.de(request)));
	}

	@PostMapping("/{id}/activacion")
	public PlantillasPorTipo activar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody VigenciaPlantillaSolicitud solicitud,
			HttpServletRequest request) {
		return servicio.activar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), DatosSolicitud.de(request));
	}

	@PostMapping("/{id}/retiro")
	public PlantillasPorTipo retirar(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody VigenciaPlantillaSolicitud solicitud,
			HttpServletRequest request) {
		return servicio.retirar(UsuarioAutenticado.desde(jwt), id, solicitud.versionEsperada(), DatosSolicitud.de(request));
	}

	private static ResponseEntity<byte[]> adjunto(PlantillaListaService.Archivo archivo) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(ListaVersionService.TIPO_XLSX))
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(archivo.nombre()).build().toString())
				.body(archivo.bytes());
	}
}
