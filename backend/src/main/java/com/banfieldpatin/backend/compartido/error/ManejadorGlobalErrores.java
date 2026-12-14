package com.banfieldpatin.backend.compartido.error;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import jakarta.persistence.OptimisticLockException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Formato uniforme {codigo, mensaje, detalles}. Nunca expone trazas, clases ni valores enviados.
 */
@RestControllerAdvice
public class ManejadorGlobalErrores {

	private static final Logger log = LoggerFactory.getLogger(ManejadorGlobalErrores.class);
	static final String MENSAJE_CONCURRENCIA = "Otro cambio sobre el mismo deportista esta en curso. Reintentá en unos segundos.";
	static final String MENSAJE_CONCURRENCIA_COMPETENCIA = "Otro cambio sobre la misma competencia esta en curso. Reintentá en unos segundos.";

    /** El parser multipart puede incluir nombres o cuerpos en la causa: jamás usar el fallback con traza. */
    @ExceptionHandler({org.springframework.web.multipart.MultipartException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class})
    ResponseEntity<ErrorRespuesta> multipart(Exception ex) {
        boolean grande=ex instanceof org.springframework.web.multipart.MaxUploadSizeExceededException;
        return responder(grande?HttpStatus.PAYLOAD_TOO_LARGE:HttpStatus.BAD_REQUEST,
                ErrorRespuesta.de(grande?"ARCHIVO_DEMASIADO_GRANDE":"SOLICITUD_INVALIDA","Solicitud de archivo inválida."));
    }

	@ExceptionHandler(ExcepcionNegocio.class)
	ResponseEntity<ErrorRespuesta> negocio(ExcepcionNegocio e) {
		return responder(e.getEstado(), new ErrorRespuesta(e.getCodigo(), e.getMessage(), e.getDetalles()));
	}

	/**
	 * Una violacion de restriccion que ningun servicio tradujo a 409: 500 generico y UNA linea ERROR saneada (restriccion,
	 * operacion = metodo + patron de la ruta, clase de la excepcion). No se usa el manejador general porque este registra
	 * la traza completa, y el mensaje del servidor PostgreSQL incluye los valores de la clave (DNI, CUIL).
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorRespuesta> integridad(DataIntegrityViolationException e, HttpServletRequest request) {
		RestriccionViolada.registrarNoMapeada(operacion(request), e);
		return responder(HttpStatus.INTERNAL_SERVER_ERROR,
				ErrorRespuesta.de("ERROR_INTERNO", "Ocurrió un error inesperado."));
	}

	/**
	 * Una transaccion no obtuvo un bloqueo de la base: el {@code lock_timeout} de las transacciones de vinculos vencio
	 * (55P03, {@code CannotAcquireLockException}) o PostgreSQL eligio esta transaccion como victima de un deadlock (40P01,
	 * {@code DeadlockLoserDataAccessException}). La transaccion ya se revirtio: no quedo nada escrito ni auditado. 409 con
	 * un codigo y mensaje FIJOS (sin mensaje de PostgreSQL, ids, SQL ni traza) y UNA linea WARN con la operacion y la clase
	 * de la excepcion; el mensaje de la excepcion nombra tablas y filas y jamas se imprime.
	 */
	@ExceptionHandler(PessimisticLockingFailureException.class)
	ResponseEntity<ErrorRespuesta> concurrencia(PessimisticLockingFailureException e, HttpServletRequest request) {
		log.warn("Conflicto de concurrencia por bloqueo de base de datos (409): operacion={} excepcion={}", operacion(request),
				e.getClass().getName());
		String mensaje = request.getRequestURI().contains("/competencias") ? MENSAJE_CONCURRENCIA_COMPETENCIA
				: MENSAJE_CONCURRENCIA;
		return responder(HttpStatus.CONFLICT, ErrorRespuesta.de("CONFLICTO_CONCURRENCIA", mensaje));
	}

	/**
	 * {@code JdbcClient} no traduce los estados de bloqueo de PostgreSQL (55P03, 40P01, 40001): llegan sin clasificar. Son el
	 * mismo conflicto de arriba; cualquier otro estado sigue siendo un error interno.
	 */
	@ExceptionHandler(UncategorizedSQLException.class)
	ResponseEntity<ErrorRespuesta> sinClasificar(UncategorizedSQLException e, HttpServletRequest request) {
		String estado = e.getSQLException().getSQLState();
		if ("55P03".equals(estado) || "40P01".equals(estado) || "40001".equals(estado)) {
			return concurrencia(new CannotAcquireLockException(MENSAJE_CONCURRENCIA, e), request);
		}
		return inesperado(e);
	}

	/** Sin traza ni mensaje de Hibernate: pueden contener SQL o valores del recurso. */
	@ExceptionHandler({ OptimisticLockingFailureException.class, OptimisticLockException.class })
	ResponseEntity<ErrorRespuesta> edicionDesactualizada(Exception e, HttpServletRequest request) {
		log.warn("Edicion desactualizada (409): operacion={} excepcion={}", operacion(request), e.getClass().getName());
		return responder(HttpStatus.CONFLICT, ErrorRespuesta.de("EDICION_DESACTUALIZADA",
				"El registro fue modificado. Es necesario volver a cargarlo antes de guardar."));
	}

	/** Metodo HTTP + patron de la ruta (nunca la URL real, que puede llevar ids). */
	private static String operacion(HttpServletRequest request) {
		Object patron = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
		return request.getMethod() + " " + (patron == null ? "desconocida" : patron);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ErrorRespuesta> validacion(MethodArgumentNotValidException e) {
		List<DetalleError> detalles = e.getBindingResult().getAllErrors().stream()
				.map(err -> new DetalleError(
						err instanceof org.springframework.validation.FieldError fe ? fe.getField() : err.getObjectName(),
						err.getDefaultMessage()))
				.toList();
		return validacion(detalles);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ErrorRespuesta> validacionMetodo(HandlerMethodValidationException e) {
		List<DetalleError> detalles = e.getParameterValidationResults().stream()
				.flatMap(r -> r.getResolvableErrors().stream()
						.map(err -> new DetalleError(r.getMethodParameter().getParameterName(),
								err.getDefaultMessage())))
				.toList();
		return validacion(detalles);
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
			MethodArgumentTypeMismatchException.class })
	ResponseEntity<ErrorRespuesta> solicitudInvalida(Exception e) {
		return responder(HttpStatus.BAD_REQUEST,
				ErrorRespuesta.de("SOLICITUD_INVALIDA", "La solicitud no es válida."));
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ErrorRespuesta> metodo(HttpRequestMethodNotSupportedException e) {
		return responder(HttpStatus.METHOD_NOT_ALLOWED,
				ErrorRespuesta.de("METODO_NO_PERMITIDO", "Método no permitido."));
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ErrorRespuesta> tipoMedio(HttpMediaTypeNotSupportedException e) {
		return responder(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				ErrorRespuesta.de("TIPO_MEDIO_NO_SOPORTADO", "Tipo de contenido no soportado."));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<ErrorRespuesta> noEncontrado(NoResourceFoundException e) {
		return responder(HttpStatus.NOT_FOUND,
				ErrorRespuesta.de("RECURSO_NO_ENCONTRADO", "Recurso no encontrado."));
	}

	// Las excepciones de seguridad las resuelve la cadena de filtros (401/403 JSON).
	@ExceptionHandler({ AccessDeniedException.class, AuthenticationException.class })
	void seguridad(Exception e) throws Exception {
		throw e;
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorRespuesta> inesperado(Exception e) {
		log.error("Error interno no controlado", e);
		return responder(HttpStatus.INTERNAL_SERVER_ERROR,
				ErrorRespuesta.de("ERROR_INTERNO", "Ocurrió un error inesperado."));
	}

	private ResponseEntity<ErrorRespuesta> validacion(List<DetalleError> detalles) {
		return responder(HttpStatus.BAD_REQUEST,
				new ErrorRespuesta("VALIDACION", "Hay datos inválidos en la solicitud.", detalles));
	}

	private ResponseEntity<ErrorRespuesta> responder(HttpStatus estado, ErrorRespuesta cuerpo) {
		return ResponseEntity.status(estado).contentType(MediaType.APPLICATION_JSON).body(cuerpo);
	}
}
