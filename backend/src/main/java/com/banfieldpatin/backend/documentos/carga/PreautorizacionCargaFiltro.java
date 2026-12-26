package com.banfieldpatin.backend.documentos.carga;

import com.banfieldpatin.backend.compartido.error.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Se instala después de AuthorizationFilter y antes del DispatcherServlet/multipart. No se registra
 * como filtro servlet duplicado.
 */
public final class PreautorizacionCargaFiltro extends OncePerRequestFilter {
  static final String CONTEXTO = PreautorizacionCargaFiltro.class.getName();
  private static final Pattern RUTA =
      Pattern.compile("^/api/familia/(deportistas|tutores)/([^/]+)/documentos(?:/([^/]+)/reemplazo)?$");
  /** Comprobante de pago de licencia que carga ADMIN (U22-7a): mismo circuito, dueño deportista, sin reemplazo. */
  private static final Pattern RUTA_ADMIN =
      Pattern.compile("^/api/admin/(deportistas)/([^/]+)/comprobantes-pago()$");
  /** Plantillas de la lista de buena fe (U10-BIS): sin dueño que validar, con la misma cuota de recepción. */
  private static final String RUTA_PLANTILLAS = "/api/admin/lista-buena-fe/plantillas";
  private final ObjectProvider<CargaDocumentalService> proveedor;
  private final JsonMapper json;
  private final boolean plantillasHabilitadas;

  /** {@code plantillasHabilitadas}: con la bandera apagada, su carga se rechaza sin leer el cuerpo. */
  public PreautorizacionCargaFiltro(
      ObjectProvider<CargaDocumentalService> proveedor, JsonMapper json, boolean plantillasHabilitadas) {
    this.proveedor = proveedor;
    this.json = json;
    this.plantillasHabilitadas = plantillasHabilitadas;
  }

  private static String ruta(HttpServletRequest request) {
    return request
        .getRequestURI()
        .substring(request.getContextPath().length())
        .replaceAll(";[^/]*", "");
  }

  static boolean esCarga(HttpServletRequest request) {
    return "POST".equals(request.getMethod()) && coincidencia(ruta(request)) != null;
  }

  private static java.util.regex.Matcher coincidencia(String ruta) {
    var familia = RUTA.matcher(ruta);
    if (familia.matches()) return familia;
    var admin = RUTA_ADMIN.matcher(ruta);
    return admin.matches() ? admin : null;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var match = coincidencia(ruta(request));
    boolean cargaPlantilla = RUTA_PLANTILLAS.equals(ruta(request));
    if (!"POST".equals(request.getMethod()) || (match == null && !cargaPlantilla)) {
      if (esMultipart(request)) {
        responder(
            response,
            new ExcepcionNegocio(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "TIPO_NO_SOPORTADO",
                "Este endpoint no procesa archivos."));
      } else {
        chain.doFilter(request, response);
      }
      return;
    }
    CargaDocumentalService servicio = proveedor.getIfAvailable();
    // Antes del cuerpo: seguridad y cuota de recepción (U6b). El permiso de procesamiento se toma
    // en el servicio, con el archivo ya recibido, para que un cliente lento no lo retenga (U6).
    boolean recibiendo = false;
    try {
      if (cargaPlantilla && !plantillasHabilitadas)
        throw new ExcepcionNegocio(
            HttpStatus.SERVICE_UNAVAILABLE,
            "PLANTILLAS_DESHABILITADAS",
            "Las plantillas no están habilitadas.");
      if (servicio == null) throw ErrorCarga.indisponible();
      if (!(SecurityContextHolder.getContext().getAuthentication()
          instanceof JwtAuthenticationToken auth))
        throw new ExcepcionNegocio(HttpStatus.UNAUTHORIZED, "NO_AUTENTICADO", "Sesión requerida.");
      if (match != null) request.setAttribute(CONTEXTO, preautorizar(servicio, match, auth));
      // Con resolve-lazily el multipart solo se lee en el controlador: sin cuota, 429 sin cuerpo.
      if (!servicio.entrarRecepcion()) throw ErrorCarga.ocupada();
      recibiendo = true;
      chain.doFilter(request, response);
    } catch (ExcepcionNegocio ex) {
      responder(response, ex);
    } finally {
      if (recibiendo) servicio.salirRecepcion();
    }
  }

  private static ContextoCarga preautorizar(
      CargaDocumentalService servicio, java.util.regex.Matcher match, JwtAuthenticationToken auth) {
    UUID atleta;
    try {
      atleta = UUID.fromString(match.group(2));
    } catch (IllegalArgumentException ex) {
      throw new ExcepcionNegocio(
          HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida.");
    }
    if (match.group(3) != null && !match.group(3).isEmpty()) {
      // Reemplazo (U18): el predecesor viaja en la ruta y se valida antes de leer el cuerpo.
      try {
        UUID.fromString(match.group(3));
      } catch (IllegalArgumentException ex) {
        throw new ExcepcionNegocio(
            HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida.");
      }
    }
    var contexto = ContextoCarga.desde(auth.getToken());
    // `atleta` es el id del dueño de la ruta: un deportista, o un tutor (U19, /familia/tutores/...).
    if (match.group(1).equals("tutores")) servicio.preautorizarTutor(contexto, atleta);
    else servicio.preautorizar(contexto, atleta);
    return contexto;
  }

  static boolean esMultipart(HttpServletRequest request) {
    String tipo = request.getContentType();
    return tipo != null
        && tipo.stripLeading().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/");
  }

  private void responder(HttpServletResponse response, ExcepcionNegocio ex) throws IOException {
    response.setStatus(ex.getEstado().value());
    response.setContentType("application/json");
    response.setHeader("Cache-Control", "no-store");
    json.writeValue(
        response.getOutputStream(),
        new ErrorRespuesta(ex.getCodigo(), ex.getMessage(), ex.getDetalles()));
  }
}
