package com.banfieldpatin.backend.documentos.carga;

import com.banfieldpatin.backend.compartido.error.ExcepcionNegocio;
import com.banfieldpatin.backend.compartido.web.DatosSolicitud;
import com.banfieldpatin.backend.documentos.*;
import com.banfieldpatin.backend.documentos.apto.MetadatosApto;
import com.banfieldpatin.backend.documentos.almacen.*;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Orquesta fases sin transacción exterior; ninguna excepción retiene respuestas o causas del
 * proveedor.
 */
public final class CargaDocumentalService {
  record Resultado(DocumentoMetadatos documento, boolean repetida) {}

  private static final MetadatosApto.Solicitado SIN_APTO = new MetadatosApto.Solicitado(null, null, null);

  private final OperacionesCargaJdbc operaciones;
  private final PreparadorDocumento preparador;
  private final ClamAvPrivado scanner;
  private final AlmacenDocumentos almacen;
  private final Semaphore cupos;
  private final Semaphore recepciones;

  CargaDocumentalService(
      OperacionesCargaJdbc operaciones, CargaPropiedades p, AlmacenDocumentos almacen) {
    this.operaciones = operaciones;
    this.preparador = new PreparadorDocumento(p);
    this.scanner = new ClamAvPrivado(p);
    this.almacen = almacen;
    this.cupos = new Semaphore(p.concurrencia());
    this.recepciones = new Semaphore(p.recepciones());
  }


  /**
   * Cuota de recepción (U6b), separada del procesamiento: la toma el filtro después de la seguridad
   * y antes de que se lea el cuerpo; la libera el mismo filtro al terminar la solicitud.
   */
  boolean entrarRecepcion() {
    return recepciones.tryAcquire();
  }

  void salirRecepcion() {
    recepciones.release();
  }

  /**
   * Para un archivo de otro módulo que ya está en memoria (plantillas de la lista, U10-BIS): lo analiza el antivirus y,
   * solo si está limpio, ejecuta {@code tarea}. Las dos cosas dentro del mismo cupo de procesamiento, sin cola.
   */
  public <T> T trasEscanear(byte[] contenido, java.util.function.Supplier<T> tarea) {
    return conCupo(
        () -> {
          scanner.escanear(new java.io.ByteArrayInputStream(contenido));
          return tarea.get();
        });
  }

  /** Ejecuta {@code tarea} dentro del cupo de procesamiento; sin lugar, responde ocupado sin esperar. */
  public <T> T conCupo(java.util.function.Supplier<T> tarea) {
    if (!cupos.tryAcquire()) throw ErrorCarga.ocupada();
    try {
      return tarea.get();
    } finally {
      cupos.release();
    }
  }

  void preautorizarTutor(ContextoCarga c, UUID tutor) {
    try {
      operaciones.preautorizarTutor(c, tutor);
    } catch (ExcepcionNegocio ex) {
      throw ex;
    } catch (RuntimeException ex) {
      DiagnosticoCarga.fallo(null, "preautorizar", ex);
      throw ErrorCarga.indisponible();
    }
  }

  void preautorizar(ContextoCarga c, UUID atleta) {
    try {
      operaciones.preautorizar(c, atleta);
    } catch (ExcepcionNegocio ex) {
      throw ex;
    } catch (RuntimeException ex) {
      DiagnosticoCarga.fallo(null, "preautorizar", ex);
      throw ErrorCarga.indisponible();
    }
  }

  /**
   * Se invoca con el multipart ya recibido (el controlador resuelve sus partes antes): el permiso de
   * procesamiento se toma aquí, sin espera, y se libera exactamente una vez por cualquier salida.
   * Sin capacidad responde 429 de inmediato, antes de preparar temporales; no hay cola.
   */
  Resultado cargar(
      ContextoCarga c,
      UUID atleta,
      TipoDocumento tipo,
      UUID temporada,
      UUID idem,
      MultipartFile archivo,
      DatosSolicitud datos) {
    return cargar(c, atleta, tipo, temporada, SIN_APTO, idem, archivo, datos);
  }

  /** Carga inicial con los datos del apto (U21): se validan al reservar, junto con el tipo y la temporada. */
  Resultado cargar(
      ContextoCarga c,
      UUID atleta,
      TipoDocumento tipo,
      UUID temporada,
      MetadatosApto.Solicitado apto,
      UUID idem,
      MultipartFile archivo,
      DatosSolicitud datos) {
    if (!cupos.tryAcquire()) throw ErrorCarga.ocupada();
    try {
      return procesar(c, Propietario.deDeportista(atleta), tipo, temporada, null, apto, idem, archivo, datos);
    } finally {
      cupos.release();
    }
  }

  /** Reemplazo de un DNI OBSERVADO (U18): el mismo pipeline, con el predecesor como parte de la reserva. */
  Resultado reemplazar(
      ContextoCarga c,
      UUID atleta,
      UUID predecesor,
      UUID idem,
      MultipartFile archivo,
      DatosSolicitud datos) {
    return reemplazar(c, atleta, predecesor, SIN_APTO, idem, archivo, datos);
  }

  /** Reemplazo con los datos del apto de la nueva versión (U21): exigidos si el predecesor es un apto. */
  Resultado reemplazar(
      ContextoCarga c,
      UUID atleta,
      UUID predecesor,
      MetadatosApto.Solicitado apto,
      UUID idem,
      MultipartFile archivo,
      DatosSolicitud datos) {
    if (!cupos.tryAcquire()) throw ErrorCarga.ocupada();
    try {
      return procesar(c, Propietario.deDeportista(atleta), null, null, predecesor, apto, idem, archivo, datos);
    } finally {
      cupos.release();
    }
  }

  /** Carga inicial de un DNI de un tutor (U19): el mismo pipeline, con el tutor como dueño. */
  Resultado cargarTutor(
      ContextoCarga c, UUID tutor, TipoDocumento tipo, UUID idem, MultipartFile archivo, DatosSolicitud datos) {
    if (!cupos.tryAcquire()) throw ErrorCarga.ocupada();
    try {
      return procesar(c, Propietario.deTutor(tutor), tipo, null, null, SIN_APTO, idem, archivo, datos);
    } finally {
      cupos.release();
    }
  }

  /** Reemplazo de un DNI OBSERVADO de un tutor (U19). */
  Resultado reemplazarTutor(
      ContextoCarga c, UUID tutor, UUID predecesor, UUID idem, MultipartFile archivo, DatosSolicitud datos) {
    if (!cupos.tryAcquire()) throw ErrorCarga.ocupada();
    try {
      return procesar(c, Propietario.deTutor(tutor), null, null, predecesor, SIN_APTO, idem, archivo, datos);
    } finally {
      cupos.release();
    }
  }

  private Resultado procesar(
      ContextoCarga c,
      Propietario prop,
      TipoDocumento tipo,
      UUID temporada,
      UUID predecesor,
      MetadatosApto.Solicitado apto,
      UUID idem,
      MultipartFile archivo,
      DatosSolicitud datos) {
    OperacionesCargaJdbc.Operacion op = null;
    boolean transferencia = false;
    String fase = "preparar";
    ExcepcionNegocio resultado = null;
    try {
      if (TransactionSynchronizationManager.isActualTransactionActive())
        throw ErrorCarga.indisponible();
      try (var a = preparador.preparar(archivo)) {
        fase = "reservar";
        var reserva =
            predecesor == null
                ? (prop.esTutor()
                    ? operaciones.reservarTutor(c, prop.tutor(), tipo, idem, almacen.prepararDestino(), a)
                    : operaciones.reservar(c, prop.deportista(), tipo, temporada, apto, idem, almacen.prepararDestino(), a))
                : (prop.esTutor()
                    ? operaciones.reservarReemplazoTutor(c, prop.tutor(), predecesor, idem, almacen.prepararDestino(), a)
                    : operaciones.reservarReemplazo(
                        c, prop.deportista(), predecesor, apto, idem, almacen.prepararDestino(), a));
        if (reserva.publicada() != null) return new Resultado(reserva.publicada(), true);
        op = reserva.operacion();
        if (reserva.retomada()) DiagnosticoCarga.retomada(op.id(), op.estado());
        if (op.estado().equals("RECONCILIANDO")) {
          // Una transferencia incierta nunca se publica: la existencia no prueba integridad.
          transferencia = true;
          fase = "reconciliar";
          resultado = reconciliar(op);
          throw resultado;
        }
        if (op.estado().equals("ALMACENADA")) {
          // El objeto ya fue confirmado por Storage: se publica sin repetir la transferencia.
          transferencia = true;
          fase = "publicar";
          return new Resultado(operaciones.publicar(c, op, datos), false);
        }
        fase = "escanear";
        scanner.escanear(a.ruta);
        fase = "iniciar";
        op = operaciones.iniciar(c, op);
        transferencia = true;
        fase = "transferir";
        try (var contenido = java.nio.file.Files.newInputStream(a.ruta)) {
          almacen.crear(op.destino(), contenido, a.bytes, a.mime);
        }
        fase = "almacenada";
        op = operaciones.almacenada(op);
        fase = "publicar";
        return new Resultado(operaciones.publicar(c, op, datos), false);
      }
    } catch (ExcepcionNegocio ex) {
      if (ex == resultado) throw ex;
      // Un 409 con la operación ya reservada es una pérdida de CAS: anómalo, a diferencia de un 4xx del cliente.
      if (ex.getEstado().is5xxServerError() || op != null && ex.getEstado().value() == 409)
        DiagnosticoCarga.fallo(op == null ? null : op.id(), fase, ex);
      compensar(op, transferencia, fase, ex);
      throw ex;
    } catch (Exception ex) {
      DiagnosticoCarga.fallo(op == null ? null : op.id(), fase, ex);
      compensar(op, transferencia, fase, ex);
      throw transferencia ? ErrorCarga.incierto() : ErrorCarga.indisponible();
    }
  }

  /**
   * Resuelve una operación RECONCILIANDO cuya reserva mantiene esta solicitud. Existencia o ausencia
   * confirmadas la cierran sin publicar (409: reintentar con otra clave de idempotencia); un HEAD 404
   * no prueba que una transferencia anterior terminó, pero un objeto tardío queda huérfano y nunca
   * publicado. Un resultado incierto conserva RECONCILIANDO, libera la reserva y responde 503.
   */
  private ExcepcionNegocio reconciliar(OperacionesCargaJdbc.Operacion op) {
    InspeccionAlmacen.Estado estado;
    try {
      estado = almacen.inspeccionar(op.destino()).estado();
    } catch (RuntimeException ex) {
      estado = InspeccionAlmacen.Estado.INCIERTA;
    }
    if (estado == InspeccionAlmacen.Estado.INCIERTA) {
      DiagnosticoCarga.reconciliacion(op.id(), estado.name(), "RECONCILIANDO");
      operaciones.liberar(op);
      return ErrorCarga.incierto();
    }
    operaciones.cerrarReconciliada(op);
    DiagnosticoCarga.reconciliacion(op.id(), estado.name(), "CERRADA");
    return ErrorCarga.conflicto();
  }

  /**
   * Compensación según la fase. Antes de transferir se cierra; con la transferencia incierta se
   * marca RECONCILIANDO; con el objeto ya confirmado (publicar), un conflicto permanente cierra sin
   * publicar y un fallo transitorio conserva ALMACENADA liberando la reserva, para que el reintento
   * la publique (U4). La reconciliación resuelve su propio estado.
   */
  private void compensar(
      OperacionesCargaJdbc.Operacion op, boolean transferencia, String fase, Exception ex) {
    if (op == null || fase.equals("reconciliar")) return;
    if (!transferencia) operaciones.cerrarAntesDeTransferir(op);
    else if (!fase.equals("publicar")) operaciones.incierta(op);
    else if (permanente(ex)) {
      if (operaciones.cerrarConfirmada(op))
        DiagnosticoCarga.reconciliacion(op.id(), "CONFLICTO_" + ((ExcepcionNegocio) ex).getEstado().value(), "CERRADA");
    } else operaciones.liberar(op);
  }

  /** Sin acceso (403/404) o en conflicto (409): repetir la misma clave nunca podría publicarse. */
  private static boolean permanente(Exception ex) {
    return ex instanceof ExcepcionNegocio e
        && java.util.Set.of(403, 404, 409).contains(e.getEstado().value());
  }
}
