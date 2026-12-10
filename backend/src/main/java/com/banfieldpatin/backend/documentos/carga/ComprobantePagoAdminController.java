package com.banfieldpatin.backend.documentos.carga;

import java.util.Collections;
import java.util.HashMap;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.DocumentoMetadatos;
import com.banfieldpatin.backend.documentos.TipoDocumento;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Carga por ADMIN del comprobante de pago de licencia de un deportista (U22-7a). Mismo circuito que la carga familiar
 * (preautorización antes del cuerpo, antivirus, almacenamiento privado, idempotencia y CSRF); una única parte
 * {@code archivo}, sin temporada ni reemplazo. El comprobante no lo ve la familia ni entra en la bandeja de revisión; se usa
 * para registrar el pago ({@code POST …/licencias/{licenciaId}/pago}).
 */
@RestController
@RequestMapping("/api/admin/deportistas/{id}/comprobantes-pago")
public class ComprobantePagoAdminController {
  private final ObjectProvider<CargaDocumentalService> servicios;

  public ComprobantePagoAdminController(ObjectProvider<CargaDocumentalService> servicios) {
    this.servicios = servicios;
  }

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<DocumentoMetadatos> cargar(
      @PathVariable UUID id,
      @RequestHeader("Idempotency-Key") UUID idempotencia,
      @RequestPart("archivo") MultipartFile archivo,
      HttpServletRequest request)
      throws Exception {
    var servicio = servicios.getIfAvailable();
    if (servicio == null) throw ErrorCarga.indisponible();
    if (!(request.getAttribute(PreautorizacionCargaFiltro.CONTEXTO)
        instanceof ContextoCarga contexto)) throw ErrorCarga.indisponible();
    var conteos = new HashMap<String, Integer>();
    for (var part : request.getParts()) conteos.merge(part.getName(), 1, Integer::sum);
    if (!conteos.keySet().equals(java.util.Set.of("archivo"))
        || conteos.get("archivo") != 1
        || Collections.list(request.getHeaders("Idempotency-Key")).size() != 1)
      throw ErrorCarga.invalido();
    var resultado =
        servicio.cargar(
            contexto,
            id,
            TipoDocumento.COMPROBANTE_PAGO_LICENCIA,
            null,
            idempotencia,
            archivo,
            DatosSolicitud.de(request));
    return ResponseEntity.status(resultado.repetida() ? HttpStatus.OK : HttpStatus.CREATED)
        .body(resultado.documento());
  }
}
