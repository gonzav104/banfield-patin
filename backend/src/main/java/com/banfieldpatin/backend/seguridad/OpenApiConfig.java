package com.banfieldpatin.backend.seguridad;

import static java.util.Map.entry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.banfieldpatin.backend.compartido.error.DetalleError;
import com.banfieldpatin.backend.compartido.error.ErrorRespuesta;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Contrato OpenAPI (RNF-14) generado por springdoc a partir de los controladores. Esta clase solo agrega lo que el codigo
 * no puede inferir y NO cambia ninguna regla de autorizacion, CSRF ni sesion (eso sigue en {@link SeguridadConfig}):
 * <ul>
 * <li>esquemas de seguridad: la cookie de sesion y el header CSRF;</li>
 * <li>el modelo de error compartido {@link ErrorRespuesta} ({@code {codigo, mensaje, detalles}});</li>
 * <li>por operacion: el codigo de exito real (201 y 204; springdoc documenta {@code ResponseEntity} como 200), los
 * errores propios de la ruta y los transversales (401, 403, 503, 400), y un {@code operationId} estable.</li>
 * </ul>
 * La tabla {@link #RUTAS} es el unico lugar donde se escriben a mano los codigos; {@code OpenApiRutasTest} exige que cada
 * ruta {@code /api/**} de la aplicacion figure en ella y que los 201 coincidan con los controladores, de modo que no se
 * desactualice en silencio. Los ejemplos se omiten a proposito: ningun dato con apariencia real (DNI, email, token).
 */
@Configuration
public class OpenApiConfig {

	/** Cookie HttpOnly con el JWT (el nombre sale de la configuracion). */
	public static final String ESQUEMA_SESION = "sesionCookie";
	/** Header que repite el valor de la cookie XSRF-TOKEN en toda solicitud que escribe. */
	public static final String ESQUEMA_CSRF = "csrfHeader";
	static final String CABECERA_CSRF = "X-XSRF-TOKEN";
	static final String ESQUEMA_ERROR = "ErrorRespuesta";

	/** Rutas sin sesion (la cadena las deja pasar); las que escriben siguen exigiendo CSRF. */
	private static final Set<String> PUBLICAS = Set.of("GET /api/auth/csrf", "POST /api/auth/login",
			"POST /api/auth/admin/login", "POST /api/auth/invitaciones/validar", "POST /api/auth/registro/invitacion");

	/** Descarga auditada (U16): devuelve el archivo binario y, aunque es GET, exige la cabecera CSRF (D2). */
	static final String DESCARGA_ADMIN = "GET /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/archivo";

	/** Descarga auditada de un DNI de un tutor (U19): mismas reglas que la del deportista. */
	static final String DESCARGA_TUTOR = "GET /api/admin/tutores/{tutorId}/documentos/{documentoId}/archivo";

	/** Lecturas que exigen la cabecera CSRF por una decision propia de la ruta (no cambia la cadena global). */
	private static final Set<String> LECTURAS_CON_CSRF = Set.of(DESCARGA_ADMIN, DESCARGA_TUTOR);

	/** Cualquier sesion vale, incluso un ADMIN con MFA pendiente. */
	private static final Set<String> CUALQUIER_SESION = Set.of("GET /api/auth/me", "POST /api/auth/logout");

	/**
	 * Codigo de exito (200 por defecto) y errores propios de cada ruta, con el formato {@code "ESTADO CODIGO"}. Los errores
	 * transversales (401/403/503, 400 por cuerpo o parametros) se agregan aparte segun la politica de la ruta.
	 */
	static final Map<String, Ruta> RUTAS = Map.ofEntries(
			// --- Autenticacion y segundo factor
			entry("GET /api/auth/csrf", ruta(200)),
			entry("POST /api/auth/login", ruta(200, "401 CREDENCIALES_INVALIDAS")),
			entry("POST /api/auth/admin/login", ruta(200, "401 CREDENCIALES_INVALIDAS")),
			entry("POST /api/auth/logout", ruta(204)),
			entry("GET /api/auth/me", ruta(200)),
			entry("POST /api/auth/admin/mfa/enrolar", ruta(200, "409 MFA_ESTADO_INVALIDO")),
			entry("POST /api/auth/admin/mfa/confirmar", ruta(200, "401 CODIGO_MFA_INVALIDO", "409 MFA_ESTADO_INVALIDO")),
			entry("POST /api/auth/admin/mfa/verificar", ruta(200, "401 CODIGO_MFA_INVALIDO", "409 MFA_ESTADO_INVALIDO")),
			entry("POST /api/admin/usuarios/{id}/mfa/reiniciar",
					ruta(204, "403 MFA_AUTOREINICIO_NO_PERMITIDO", "404 USUARIO_NO_ENCONTRADO")),
			// --- Invitaciones y registro
			entry("POST /api/auth/invitaciones/validar", ruta(200, "400 INVITACION_NO_DISPONIBLE")),
			entry("POST /api/auth/registro/invitacion",
					ruta(201, "400 INVITACION_NO_DISPONIBLE", "409 EMAIL_YA_REGISTRADO")),
			entry("POST /api/admin/invitaciones", creada("404 FAMILIA_NO_ENCONTRADA")),
			entry("GET /api/admin/invitaciones", ruta(200)),
			entry("GET /api/admin/invitaciones/{id}", ruta(200, "404 INVITACION_NO_ENCONTRADA")),
			entry("POST /api/admin/invitaciones/{id}/revocar",
					ruta(200, "404 INVITACION_NO_ENCONTRADA", "409 INVITACION_NO_REVOCABLE")),
			entry("GET /api/admin/deportistas/{id}/documentos", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/admin/tutores/{id}/documentos", ruta(200, "404 TUTOR_NO_ENCONTRADO")),
			entry("GET /api/admin/documentos/pendientes", ruta(200)),
			entry("GET /api/admin/deportistas/{id}/checklist-documental", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/familia/deportistas/{id}/checklist-documental", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/admin/deportistas/{id}/temporadas/{temporadaId}/apto-fisico",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA")),
			entry("GET /api/familia/deportistas/{id}/temporadas/{temporadaId}/apto-fisico",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA")),
			entry("POST /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/revision",
					ruta(200, "404 DOCUMENTO_NO_ENCONTRADO", "409 DOCUMENTO_NO_VIGENTE",
							"409 EDICION_DESACTUALIZADA", "409 TRANSICION_DOCUMENTO_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA", "409 VERSION_DOCUMENTO_AGOTADA")),
			entry("PUT /api/admin/deportistas/{deportistaId}/documentos/{documentoId}/datos-apto",
					ruta(200, "404 DOCUMENTO_NO_ENCONTRADO", "409 DOCUMENTO_NO_VIGENTE", "409 EDICION_DESACTUALIZADA",
							"409 APTO_NO_CORREGIBLE", "409 CONFLICTO_CONCURRENCIA", "409 VERSION_DOCUMENTO_AGOTADA")),
			entry(DESCARGA_ADMIN, ruta(200, "403 CSRF_INVALIDO", "404 DOCUMENTO_NO_ENCONTRADO",
					"409 INTEGRIDAD_NO_VERIFICABLE", "429 DESCARGA_OCUPADA", "502 INTEGRIDAD_FALLIDA",
					"503 DESCARGA_NO_DISPONIBLE")),
			entry("POST /api/admin/tutores/{tutorId}/documentos/{documentoId}/revision",
					ruta(200, "404 DOCUMENTO_NO_ENCONTRADO", "409 DOCUMENTO_NO_VIGENTE",
							"409 EDICION_DESACTUALIZADA", "409 TRANSICION_DOCUMENTO_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA", "409 VERSION_DOCUMENTO_AGOTADA")),
			entry(DESCARGA_TUTOR, ruta(200, "403 CSRF_INVALIDO", "404 DOCUMENTO_NO_ENCONTRADO",
					"409 INTEGRIDAD_NO_VERIFICABLE", "429 DESCARGA_OCUPADA", "502 INTEGRIDAD_FALLIDA",
					"503 DESCARGA_NO_DISPONIBLE")),
			entry("GET /api/familia/deportistas/{id}/documentos", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
            // U22-7a: comprobante de pago de licencia que carga ADMIN (mismo circuito que la carga familiar).
            entry("POST /api/admin/deportistas/{id}/comprobantes-pago", ruta(201, "404 DEPORTISTA_NO_ENCONTRADO", "409 DEPORTISTA_INACTIVO", "409 OPERACION_NO_REPETIBLE o OPERACION_EN_CURSO", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_INVALIDO", "429 CARGA_OCUPADA", "503 CARGA_NO_DISPONIBLE, RESULTADO_CARGA_INCIERTO o EMPADRONAMIENTO_DESHABILITADO")),
            entry("POST /api/familia/deportistas/{id}/documentos", ruta(201, "404 DEPORTISTA_NO_ENCONTRADO", "409 OPERACION_NO_REPETIBLE o OPERACION_EN_CURSO", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_INVALIDO", "429 CARGA_OCUPADA", "503 CARGA_NO_DISPONIBLE o RESULTADO_CARGA_INCIERTO")),
            entry("POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo", ruta(201, "404 DEPORTISTA_NO_ENCONTRADO o DOCUMENTO_NO_ENCONTRADO", "409 OPERACION_NO_REPETIBLE o OPERACION_EN_CURSO", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_INVALIDO", "429 CARGA_OCUPADA", "503 CARGA_NO_DISPONIBLE o RESULTADO_CARGA_INCIERTO")),
            entry("POST /api/familia/tutores/{id}/documentos", ruta(201, "404 TUTOR_NO_ENCONTRADO", "409 OPERACION_NO_REPETIBLE o OPERACION_EN_CURSO", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_INVALIDO", "429 CARGA_OCUPADA", "503 CARGA_NO_DISPONIBLE o RESULTADO_CARGA_INCIERTO")),
            entry("POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo", ruta(201, "404 TUTOR_NO_ENCONTRADO o DOCUMENTO_NO_ENCONTRADO", "409 OPERACION_NO_REPETIBLE o OPERACION_EN_CURSO", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_INVALIDO", "429 CARGA_OCUPADA", "503 CARGA_NO_DISPONIBLE o RESULTADO_CARGA_INCIERTO")),
			entry("GET /api/familia/tutores/{id}/documentos", ruta(200, "404 TUTOR_NO_ENCONTRADO")),
			entry("GET /api/familia/documentos/disponibilidad", ruta(200)),
			// --- M14: módulos que se ofrecen a la sesión
			entry("GET /api/modulos", ruta(200)),
			// --- Familias
			entry("GET /api/admin/familias", ruta(200)),
			entry("GET /api/admin/familias/listado", ruta(200)),
			entry("POST /api/admin/familias", creada()),
			entry("GET /api/admin/familias/{id}", ruta(200, "404 FAMILIA_NO_ENCONTRADA")),
			entry("PUT /api/admin/familias/{id}", ruta(200, "404 FAMILIA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/familias/{id}/activar", ruta(200, "404 FAMILIA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/familias/{id}/desactivar", ruta(200, "404 FAMILIA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			// --- Tutores
			entry("POST /api/admin/familias/{familiaId}/tutores",
					creada("404 FAMILIA_NO_ENCONTRADA", "409 FAMILIA_INACTIVA", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("GET /api/admin/tutores/{id}", ruta(200, "404 TUTOR_NO_ENCONTRADO")),
			entry("PUT /api/admin/tutores/{id}", ruta(200, "404 TUTOR_NO_ENCONTRADO", "409 FAMILIA_INACTIVA",
					"409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/tutores/{id}/activar",
					ruta(200, "404 TUTOR_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/tutores/{id}/desactivar",
					ruta(200, "404 TUTOR_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			// --- Deportistas
			entry("GET /api/admin/deportistas", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			entry("POST /api/admin/deportistas",
					creada("409 DNI_DUPLICADO", "409 DNI_RESERVADO_POR_INACTIVO", "409 CUIL_DUPLICADO")),
			entry("GET /api/admin/deportistas/{id}", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("PUT /api/admin/deportistas/{id}", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "409 DNI_DUPLICADO",
					"409 DNI_RESERVADO_POR_INACTIVO", "409 CUIL_DUPLICADO",
					"409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/deportistas/{id}/activar", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO",
					"409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/deportistas/{id}/desactivar", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO",
					"409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA")),
			// --- Perfil propio y vínculo cuenta ↔ tutor (U21-BIS C1)
			entry("GET /api/familia/mi-perfil", ruta(200)),
			entry("POST /api/familia/mi-perfil", ruta(200,
					"409 PERFIL_YA_EXISTE, TOPE_TUTORES_ALCANZADO o TUTOR_DUPLICADO", "404 PERFIL_NO_ENCONTRADO",
					"503 AUTOSERVICIO_PERFIL_DESHABILITADO")),
			entry("PUT /api/familia/mi-perfil", ruta(200, "404 PERFIL_NO_ENCONTRADO",
					"409 EDICION_DESACTUALIZADA, IDENTIDAD_VERIFICADA, IDENTIDAD_CON_DNI_APROBADO o TUTOR_DUPLICADO",
					"503 AUTOSERVICIO_PERFIL_DESHABILITADO")),
			entry("POST /api/familia/mi-perfil/reclamar-tutor", ruta(200, "404 PERFIL_NO_ENCONTRADO",
					"409 PERSONA_NO_DISPONIBLE", "503 AUTOSERVICIO_PERFIL_DESHABILITADO")),
			// --- Contacto y domicilio de un deportista propio (U21-BIS C5-1)
			entry("GET /api/familia/deportistas/{id}/contacto", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("PUT /api/familia/deportistas/{id}/contacto", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO",
					"409 CONTACTO_REQUIERE_SOLICITUD, EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA",
					"503 AUTOSERVICIO_CONTACTO_DESHABILITADO")),
			// --- Otros adultos de la familia y verificación administrativa (U21-BIS C2)
			entry("GET /api/familia/tutores", ruta(200)),
			// 201 sin Location: el adulto no tiene una dirección propia para la familia (se lee en el listado).
			entry("POST /api/familia/tutores", ruta(201, "404 FAMILIA_NO_ENCONTRADA",
					"409 TOPE_TUTORES_ALCANZADO, TUTOR_DUPLICADO o IDEMPOTENCY_KEY_REUTILIZADA",
					"503 AUTOSERVICIO_TUTORES_DESHABILITADO")),
			entry("PUT /api/familia/tutores/{id}", ruta(200, "404 TUTOR_NO_ENCONTRADO o FAMILIA_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, PERFIL_PROPIO, TUTOR_CON_CUENTA, IDENTIDAD_VERIFICADA, IDENTIDAD_CON_DNI_APROBADO o TUTOR_DUPLICADO",
					"503 AUTOSERVICIO_TUTORES_DESHABILITADO")),
			entry("GET /api/admin/tutores/por-verificar", ruta(200)),
			entry("POST /api/admin/tutores/{id}/verificacion", ruta(200, "404 TUTOR_NO_ENCONTRADO",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE, FAMILIA_INACTIVA o CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/tutores/verificacion-lote", ruta(200)),
			// --- Solicitudes de deportistas de la propia familia (U21-BIS C3-A)
			entry("GET /api/familia/solicitudes/deportistas", ruta(200, "503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO")),
			entry("GET /api/familia/solicitudes/deportistas/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO")),
			entry("POST /api/familia/solicitudes/deportistas", creada("404 SOLICITUD_NO_ENCONTRADA",
					"409 OPERACION_NO_REPETIBLE, TOPE_SOLICITUDES_ALCANZADO o CONFLICTO_CONCURRENCIA",
					"429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO")),
			entry("PUT /api/familia/solicitudes/deportistas/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"409 SOLICITUD_ABIERTA_DUPLICADA, EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO")),
			entry("DELETE /api/familia/solicitudes/deportistas/{id}", ruta(204, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO")),
			// U21-BIS C5-2: solicitudes de corrección; no modifican al deportista.
			entry("GET /api/familia/solicitudes/correcciones", ruta(200, "503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			entry("GET /api/familia/solicitudes/correcciones/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			entry("POST /api/familia/solicitudes/correcciones", creada("404 SOLICITUD_NO_ENCONTRADA",
					"409 OPERACION_NO_REPETIBLE, SOLICITUD_ABIERTA_DUPLICADA, TOPE_SOLICITUDES_ALCANZADO o CONFLICTO_CONCURRENCIA",
					"429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO", "503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			entry("PUT /api/familia/solicitudes/correcciones/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA", "503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			entry("DELETE /api/familia/solicitudes/correcciones/{id}", ruta(204, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA", "503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			// U21-bis/C4 T1: solicitudes de responsabilidad, no vigencias ni permisos.
			entry("GET /api/familia/solicitudes/responsabilidades", ruta(200, "503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO")),
			entry("GET /api/familia/solicitudes/responsabilidades/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO")),
			entry("POST /api/familia/solicitudes/responsabilidades", creada("404 SOLICITUD_NO_ENCONTRADA",
					"409 OPERACION_NO_REPETIBLE, SOLICITUD_ABIERTA_DUPLICADA, RESPONSABILIDAD_YA_VIGENTE, TOPE_SOLICITUDES_ALCANZADO o CONFLICTO_CONCURRENCIA",
					"429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO", "503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO")),
			entry("PUT /api/familia/solicitudes/responsabilidades/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA", "503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO")),
			entry("DELETE /api/familia/solicitudes/responsabilidades/{id}", ruta(204, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE o CONFLICTO_CONCURRENCIA", "503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO")),
			entry("GET /api/admin/solicitudes-familiares", ruta(200,
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO, AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO o AUTOSERVICIO_CORRECCIONES_DESHABILITADO")),
			entry("GET /api/admin/solicitudes-familiares/{id}", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO, AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO, AUTOSERVICIO_CORRECCIONES_DESHABILITADO o CONEXION_RESOLUCION_NO_DISPONIBLE")),
			entry("POST /api/admin/solicitudes-familiares/{id}/resolucion", ruta(200, "404 SOLICITUD_NO_ENCONTRADA",
					"409 EDICION_DESACTUALIZADA, ESTADO_INCOMPATIBLE, COINCIDENCIA_NO_DISPONIBLE, VINCULO_PROPIO_INACTIVO,"
							+ " DNI_DUPLICADO, DNI_RESERVADO_POR_INACTIVO, CUIL_DUPLICADO, RESOLUCION_NO_DISPONIBLE,"
							+ " FAMILIA_INACTIVA, DATOS_INCOMPLETOS, FECHA_NACIMIENTO_INVALIDA, RESPONSABILIDAD_NO_ELEGIBLE, RESPONSABILIDAD_YA_VIGENTE, VINCULO_NO_ACTIVO, ADULTO_NO_ELEGIBLE, TUTOR_DUPLICADO o CONFLICTO_CONCURRENCIA",
					"503 AUTOSERVICIO_SOLICITUDES_DESHABILITADO, AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO, AUTOSERVICIO_CORRECCIONES_DESHABILITADO, ALTA_RESPONSABLES_DESHABILITADA o CONEXION_RESOLUCION_NO_DISPONIBLE")),
			// --- Cuentas de acceso de una familia (U21-BIS C0)
			entry("GET /api/admin/familias/{familiaId}/cuentas", ruta(200, "404 FAMILIA_NO_ENCONTRADA")),
			entry("POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/desactivar",
					ruta(200, "404 FAMILIA_NO_ENCONTRADA o CUENTA_NO_ENCONTRADA", "503 GESTION_CUENTAS_DESHABILITADA")),
			entry("POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/reactivar",
					ruta(200, "404 FAMILIA_NO_ENCONTRADA o CUENTA_NO_ENCONTRADA", "503 GESTION_CUENTAS_DESHABILITADA")),
			// --- Vinculos
			entry("GET /api/admin/familias/{familiaId}/deportistas", ruta(200, "404 FAMILIA_NO_ENCONTRADA")),
			entry("GET /api/admin/deportistas/{deportistaId}/familias", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/admin/deportistas/{deportistaId}/vinculos", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/admin/deportistas/{deportistaId}/vinculos-tutores", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/vinculos-tutores",
					ruta(201, "404 DEPORTISTA_NO_ENCONTRADO o TUTOR_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA",
							"409 ESTADO_INCOMPATIBLE o RESPONSABLE_YA_VIGENTE o IDEMPOTENCY_KEY_REUTILIZADA",
							"503 ALTA_RESPONSABLES_DESHABILITADA")),
			entry("PUT /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}",
					ruta(200, "404 RESPONSABLE_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA",
							"409 ESTADO_INCOMPATIBLE")),
			entry("POST /api/admin/deportistas/{deportistaId}/vinculos-tutores/{vigenciaId}/revocar",
					ruta(200, "404 RESPONSABLE_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA o CONFLICTO_CONCURRENCIA",
							"409 ESTADO_INCOMPATIBLE")),
			entry("POST /api/admin/familias/{familiaId}/deportistas",
					ruta(200, "404 FAMILIA_NO_ENCONTRADA", "404 DEPORTISTA_NO_ENCONTRADO", "409 FAMILIA_INACTIVA",
							"409 EDICION_DESACTUALIZADA", "409 DEPORTISTA_INACTIVO", "409 VINCULO_PRINCIPAL_EN_CONFLICTO",
							"409 CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/revocar",
					ruta(200, "404 VINCULO_NO_ENCONTRADO", "409 EDICION_DESACTUALIZADA", "409 VINCULO_NO_ACTIVO",
							"409 CONFLICTO_CONCURRENCIA")),
			entry("POST /api/admin/familias/{familiaId}/deportistas/{deportistaId}/principal",
					ruta(200, "404 FAMILIA_NO_ENCONTRADA", "404 VINCULO_NO_ENCONTRADO", "409 FAMILIA_INACTIVA",
							"409 EDICION_DESACTUALIZADA", "409 VINCULO_NO_ACTIVO", "409 VINCULO_PRINCIPAL_EN_CONFLICTO",
							"409 CONFLICTO_CONCURRENCIA")),
			// --- Temporadas
			entry("GET /api/admin/temporadas", ruta(200)),
			entry("POST /api/admin/temporadas", creada("409 TEMPORADA_ANIO_DUPLICADO")),
			entry("GET /api/admin/temporadas/{id}", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			entry("POST /api/admin/temporadas/{id}/activar",
					ruta(200, "404 TEMPORADA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA")),
			// --- Datos deportivos por temporada
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "409 DEPORTISTA_INACTIVO",
							"409 DEPORTISTA_TEMPORADA_DUPLICADA", "409 NUMERO_CORREDOR_DUPLICADO")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA")),
			entry("PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA", "409 NUMERO_CORREDOR_DUPLICADO",
							"409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA")),
			entry("GET /api/admin/temporadas/{temporadaId}/deportistas", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			// --- Empadronamiento federativo (U22-1): solo ADMIN; el historial lo escribe la base
			// U22-4: presentación federativa del apto; solo ADMIN, historial escrito por la base
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 PRESENTACION_APTO_NO_ENCONTRADA")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "409 DEPORTISTA_INACTIVO",
							"409 EMPADRONAMIENTO_NO_CONFIRMADO", "409 APTO_NO_VIGENTE_APROBADO", "409 PRESENTACION_APTO_YA_ABIERTA",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion/transicion",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 PRESENTACION_APTO_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA", "409 ENVIO_FEDERATIVO_PENDIENTE", "409 TRANSICION_NO_PERMITIDA",
							"409 DEPORTISTA_INACTIVO", "409 EMPADRONAMIENTO_NO_CONFIRMADO", "409 APTO_NO_VIGENTE_APROBADO",
							"409 APTO_DISTINTO_DEL_PREPARADO", "409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			// U22-8: preparación asistida (datos personales; lectura auditada, no envía nada).
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"409 FORMULARIO_SIN_PERFIL")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/documentos.zip",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 DOCUMENTO_NO_ENCONTRADO", "409 FORMULARIO_SIN_PERFIL", "409 PREPARACION_DESACTUALIZADA",
							"409 PAQUETE_SIN_DOCUMENTOS", "409 PAQUETE_DEMASIADO_GRANDE", "409 INTEGRIDAD_NO_VERIFICABLE",
							"429 DESCARGA_OCUPADA", "502 INTEGRIDAD_FALLIDA", "503 DESCARGA_NO_DISPONIBLE")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/entrega",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "409 FORMULARIO_SIN_PERFIL",
							"409 ENVIO_NO_HABILITADO", "409 PREPARACION_DESACTUALIZADA", "409 PREPARACION_INCOMPLETA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/documentos/{documentoId}",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "409 FORMULARIO_SIN_PERFIL",
							"409 ENVIO_NO_HABILITADO", "409 PREPARACION_DESACTUALIZADA", "409 PREPARACION_INCOMPLETA",
							"503 EMPADRONAMIENTO_DESHABILITADO",
							"404 DOCUMENTO_NO_ENCONTRADO", "409 INTEGRIDAD_NO_VERIFICABLE", "429 DESCARGA_OCUPADA",
							"502 INTEGRIDAD_FALLIDA", "503 DESCARGA_NO_DISPONIBLE")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 EMPADRONAMIENTO_NO_ENCONTRADO", "404 PRESENTACION_APTO_NO_ENCONTRADA", "409 FORMULARIO_SIN_PERFIL",
							"409 ENVIO_FEDERATIVO_PENDIENTE", "409 TRAMITE_NO_LISTO", "409 PREPARACION_DESACTUALIZADA",
							"409 PREPARACION_INCOMPLETA", "409 RESOLUCION_REQUERIDA", "409 APTO_DISTINTO_DEL_PREPARADO",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}/envios/{envioId}/resolucion",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 EMPADRONAMIENTO_NO_ENCONTRADO", "404 PRESENTACION_APTO_NO_ENCONTRADA",
							"404 ENVIO_FEDERATIVO_NO_ENCONTRADO", "409 FORMULARIO_SIN_PERFIL", "409 EDICION_DESACTUALIZADA",
							"409 TRANSICION_NO_PERMITIDA", "409 REQUISITOS_INCOMPLETOS", "409 DEPORTISTA_INACTIVO",
							"409 EMPADRONAMIENTO_NO_CONFIRMADO", "409 APTO_NO_VIGENTE_APROBADO", "409 APTO_DISTINTO_DEL_PREPARADO",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			// U22-2: checklist federativo calculado (lectura, disponible con el empadronamiento apagado).
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/checklist-federativo",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 EMPADRONAMIENTO_NO_ENCONTRADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA", "409 DEPORTISTA_INACTIVO", "409 LICENCIA_COMPETITIVA_REQUERIDA",
							"409 EMPADRONAMIENTO_YA_ABIERTO", "409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento/transicion",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 EMPADRONAMIENTO_NO_ENCONTRADO",
							"409 EDICION_DESACTUALIZADA", "409 ENVIO_FEDERATIVO_PENDIENTE", "409 TRANSICION_NO_PERMITIDA",
							"409 REQUISITOS_INCOMPLETOS", "409 CONFLICTO_CONCURRENCIA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			// --- Licencias competitivas (U22-3): solo ADMIN; una vigente por deportista y temporada
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA",
							"404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA", "409 DEPORTISTA_INACTIVO", "409 LICENCIA_YA_REGISTRADA",
							"409 ARANCEL_NO_CONFIGURADO", "409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/cambio",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 DEPORTISTA_INACTIVO", "409 CAMBIO_LICENCIA_NO_PERMITIDO", "409 CAMBIO_LICENCIA_EN_CURSO",
							"409 ARANCEL_NO_CONFIGURADO", "409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transicion",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA", "409 TRANSICION_NO_PERMITIDA", "409 CONFLICTO_CONCURRENCIA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/efectivizar",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA", "409 TRANSICION_NO_PERMITIDA", "409 LICENCIA_NO_APROBADA",
							"409 PAGO_LICENCIA_INCOMPLETO", "409 CONFLICTO_CONCURRENCIA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/cancelar",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA", "409 TRANSICION_NO_PERMITIDA", "409 CAMBIO_LICENCIA_NO_CANCELABLE",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/pago",
					creada("404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 PAGO_LICENCIA_NO_PERMITIDO", "409 PAGO_LICENCIA_YA_REGISTRADO", "409 COMPROBANTE_PAGO_INVALIDO",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			// U22-7a: aranceles de licencia por temporada y tipo.
			entry("GET /api/admin/temporadas/{temporadaId}/aranceles", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			entry("PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}",
					ruta(200, "404 TEMPORADA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			// U22-5: panel de empadronamiento de la temporada (lectura).
			entry("GET /api/admin/temporadas/{temporadaId}/empadronamientos", ruta(200, "400 SOLICITUD_INVALIDA", "404 TEMPORADA_NO_ENCONTRADA")),
			// U22-7b: transferencias del club a la federación por licencia y resumen por temporada.
			entry("GET /api/admin/temporadas/{temporadaId}/transferencias-federacion", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			entry("GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion",
					creada("400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"409 TRANSFERENCIA_SIN_PAGO", "409 TRANSFERENCIA_YA_REGISTRADA", "409 CONFLICTO_CONCURRENCIA",
							"503 EMPADRONAMIENTO_DESHABILITADO")),
			entry("POST /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion/{transferenciaId}/anulacion",
					ruta(200, "400 VALIDACION", "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA", "404 LICENCIA_NO_ENCONTRADA",
							"404 TRANSFERENCIA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA", "409 TRANSICION_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA", "503 EMPADRONAMIENTO_DESHABILITADO")),
			// --- Competencias (F6-1 y F6-2): solo ADMIN
			entry("GET /api/admin/competencias", ruta(200, "404 TEMPORADA_NO_ENCONTRADA")),
			entry("POST /api/admin/competencias", creada("404 TEMPORADA_NO_ENCONTRADA", "409 CONFLICTO_CONCURRENCIA",
					"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("PUT /api/admin/competencias/{id}",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "404 TEMPORADA_NO_ENCONTRADA", "409 EDICION_DESACTUALIZADA",
							"409 COMPETENCIA_NO_EDITABLE", "409 CAMPO_NO_EDITABLE", "409 COMPETENCIA_CON_CONVOCADOS",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}/candidatos", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("GET /api/admin/competencias/{id}/convocatorias", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("GET /api/admin/competencias/{id}/historial", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("POST /api/admin/competencias/{id}/convocatorias",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"404 DEPORTISTA_NO_ENCONTRADO",
							"409 COMPETENCIA_NO_EDITABLE",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/convocatorias/todos",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"409 COMPETENCIA_NO_EDITABLE",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/desconvocar",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"404 CONVOCATORIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 COMPETENCIA_NO_EDITABLE",
							"409 CONVOCATORIA_NO_VIGENTE",
							"409 COMPETENCIA_SIN_CONVOCADOS",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/publicar",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 TRANSICION_NO_PERMITIDA",
							"409 COMPETENCIA_SIN_CONVOCADOS",
							"409 FECHA_LIMITE_VENCIDA",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/cerrar",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 TRANSICION_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/finalizar",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 TRANSICION_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/cancelar",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 TRANSICION_NO_PERMITIDA",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			// ADMIN home (F9-2)
			entry("GET /api/admin/inicio", ruta(200)),
			entry("GET /api/admin/aptos/pendientes", ruta(200)),
			// FAMILIA home tasks (F9-3)
			entry("GET /api/familia/pendientes", ruta(200)),
			// Audit trail (F9-4)
			entry("GET /api/admin/auditoria", ruta(200)),
			entry("GET /api/admin/auditoria/filtros", ruta(200)),
			// Athlete summary (F9-1)
			entry("GET /api/admin/deportistas/{id}/resumen",
					ruta(200, "404 DEPORTISTA_NO_ENCONTRADO", "404 TEMPORADA_NO_ENCONTRADA")),
			// Consolidado, respuesta de ADMIN e historial (F6-4)
			entry("GET /api/admin/competencias/{id}/consolidado", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("PUT /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/respuesta",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA",
							"404 CONVOCATORIA_NO_ENCONTRADA",
							"409 EDICION_DESACTUALIZADA",
							"409 COMPETENCIA_NO_EDITABLE",
							"409 CONVOCATORIA_NO_VIGENTE",
							"409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}/convocatorias/{convocatoriaId}/historial",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "404 CONVOCATORIA_NO_ENCONTRADA")),
			// --- Lista de buena fe (F7-2)
			entry("GET /api/admin/lista-buena-fe/responsables", ruta(200)),
			entry("PUT /api/admin/lista-buena-fe/responsables/{funcion}",
					ruta(200, "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}/lista-buena-fe/datos", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("PUT /api/admin/competencias/{id}/lista-buena-fe/cabecera",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_EDITABLE", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("PUT /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_EDITABLE", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/lista-buena-fe/responsables/{funcion}/restablecer",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_EDITABLE", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}/lista-buena-fe/vista-previa",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_CERRADA")),
			entry("PUT /api/admin/competencias/{id}/lista-buena-fe/categorias/{convocatoriaId}",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "404 CONVOCATORIA_NO_ENCONTRADA",
							"409 COMPETENCIA_NO_CERRADA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("POST /api/admin/competencias/{id}/lista-buena-fe/borrador",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_CERRADA", "409 LISTA_INCOMPLETA", "409 PLANTILLA_NO_COMPATIBLE",
							"409 PLANTILLA_DANIADA", "503 ALMACEN_NO_DISPONIBLE")),
			entry("GET /api/admin/competencias/{id}/lista-buena-fe/versiones", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("POST /api/admin/competencias/{id}/lista-buena-fe/versiones",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_CERRADA", "409 LISTA_INCOMPLETA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"409 PLANTILLA_NO_COMPATIBLE", "409 PLANTILLA_DANIADA", "503 ALMACEN_NO_DISPONIBLE", "503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/admin/competencias/{id}/lista-buena-fe/versiones/{numero}/archivo",
					ruta(200, "403 CSRF_INVALIDO", "404 VERSION_NO_ENCONTRADA", "503 ALMACEN_NO_DISPONIBLE")),
			// --- Plantillas de la lista (U10-BIS B2)
			entry("GET /api/admin/lista-buena-fe/plantillas", ruta(200, "404 TEMPORADA_NO_ENCONTRADA", "503 PLANTILLAS_DESHABILITADAS")),
			entry("GET /api/admin/lista-buena-fe/plantillas/disponibles", ruta(200, "503 PLANTILLAS_DESHABILITADAS")),
			entry("POST /api/admin/lista-buena-fe/plantillas",
					ruta(201, "404 TEMPORADA_NO_ENCONTRADA", "409 CONFLICTO_CONCURRENCIA", "413 ARCHIVO_DEMASIADO_GRANDE", "422 ARCHIVO_PELIGROSO",
							"422 PLANTILLA_RECHAZADA", "429 CARGA_OCUPADA", "503 ALMACEN_NO_DISPONIBLE", "503 CARGA_NO_DISPONIBLE",
							"503 PLANTILLAS_DESHABILITADAS")),
			entry("GET /api/admin/lista-buena-fe/plantillas/{id}/original",
					ruta(200, "403 CSRF_INVALIDO", "404 PLANTILLA_NO_ENCONTRADA", "409 PLANTILLA_DANIADA", "503 ALMACEN_NO_DISPONIBLE",
							"503 PLANTILLAS_DESHABILITADAS")),
			entry("POST /api/admin/lista-buena-fe/plantillas/{id}/prueba",
					ruta(200, "404 PLANTILLA_NO_ENCONTRADA", "409 PLANTILLA_NO_COMPATIBLE", "409 PLANTILLA_DANIADA", "429 CARGA_OCUPADA",
							"503 ALMACEN_NO_DISPONIBLE", "503 PLANTILLAS_DESHABILITADAS")),
			entry("POST /api/admin/lista-buena-fe/plantillas/{id}/activacion",
					ruta(200, "404 PLANTILLA_NO_ENCONTRADA", "409 PLANTILLA_SIN_PRUEBA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 PLANTILLAS_DESHABILITADAS")),
			entry("POST /api/admin/lista-buena-fe/plantillas/{id}/retiro",
					ruta(200, "404 PLANTILLA_NO_ENCONTRADA", "409 PLANTILLA_NO_VIGENTE", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 PLANTILLAS_DESHABILITADAS")),
			// --- Portal de FAMILIA (solo lectura)
			entry("GET /api/familia/competencias", ruta(200)),
			entry("GET /api/familia/competencias/{id}", ruta(200, "404 COMPETENCIA_NO_ENCONTRADA")),
			entry("PUT /api/familia/competencias/{id}/deportistas/{deportistaId}/respuesta",
					ruta(200, "404 COMPETENCIA_NO_ENCONTRADA", "409 COMPETENCIA_NO_EDITABLE", "409 CONVOCATORIA_NO_VIGENTE",
							"409 FECHA_LIMITE_VENCIDA", "409 EDICION_DESACTUALIZADA", "409 CONFLICTO_CONCURRENCIA",
							"503 COMPETENCIAS_DESHABILITADAS")),
			entry("GET /api/familia/mi-familia", ruta(200, "404 FAMILIA_NO_ENCONTRADA")),
			entry("GET /api/familia/deportistas", ruta(200)),
			entry("GET /api/familia/deportistas/{id}", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/familia/deportistas/{deportistaId}/temporadas", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}",
					ruta(200, "404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA")),
			entry("GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento",
					ruta(200, "404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA")),
			entry("GET /api/familia/deportistas/{deportistaId}/ficha", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")),
			entry("GET /api/familia/deportistas/{deportistaId}/responsables", ruta(200, "404 DEPORTISTA_NO_ENCONTRADO")));

	/** Respuestas con un secreto de un solo uso: nunca se cachean y no se vuelven a mostrar. */
	private static final Map<String, String> DESCRIPCIONES = Map.of(
			"POST /api/admin/invitaciones",
			"Crea una invitacion. La respuesta es la UNICA que contiene el token en claro (se muestra una sola vez; "
					+ "solo se guarda su hash) y lleva Cache-Control: no-store.",
			"POST /api/auth/admin/mfa/enrolar",
			"Enrola el TOTP del ADMIN. El secreto y la URI otpauth se devuelven una sola vez (Cache-Control: no-store) "
					+ "y no se registran en logs ni auditoria. Solo con el token de MFA pendiente.",
			"GET /api/modulos",
			"Que modulos se ofrecen al rol y la escuela (o familia) de la sesion: ACTIVO (operacion habilitada) o CONSULTA "
					+ "(apagada, el backend permite leer y hay datos). Una clave ausente no se ofrece. accesoPlantillas (ADMIN): "
					+ "ACTIVO si puede cargar plantillas, CONSULTA si solo puede leer las que ya hay. Solo informa: cada "
					+ "operacion conserva su autorizacion. Cache-Control: no-store.",
			DESCARGA_TUTOR,
			"Descarga un DNI vigente de un tutor (ADMIN con MFA completo y cabecera CSRF); las mismas verificaciones, "
					+ "auditoria y cabeceras que la descarga del deportista. La familia no descarga documentos.",
			DESCARGA_ADMIN,
			"Descarga un documento vigente del deportista (ADMIN con MFA completo y cabecera CSRF). Antes de enviar "
					+ "un solo byte verifica el tamano y el SHA-256 completo contra la carga publicada y registra la "
					+ "auditoria DOCUMENTO_DESCARGADO; ese evento acredita la autorizacion y el inicio de la entrega, "
					+ "pero no acredita la recepción completa por parte del cliente. Respuesta attachment con nombre "
					+ "neutro, Cache-Control: no-store, X-Content-Type-Options: nosniff y CSP sandbox.");

	/** Codigo de exito y errores propios de una ruta. */
	record Ruta(int exito, boolean location, List<String> errores) {
	}

	private static Ruta ruta(int exito, String... errores) {
		return new Ruta(exito, false, List.of(errores));
	}

	/** 201 con el header Location del recurso creado (el registro por invitacion responde 201 SIN Location). */
	private static Ruta creada(String... errores) {
		return new Ruta(201, true, List.of(errores));
	}

	@Bean
	OpenAPI contratoBanfieldPatin(CookieSesion cookieSesion) {
		return new OpenAPI()
				.info(new Info().title("Banfield Patín Carrera - API").version("1.0")
						.description("Contrato de la API REST del backend. Errores: siempre {codigo, mensaje, detalles}. "
								+ "Una ruta con otro metodo HTTP responde 405 METODO_NO_PERMITIDO (no se lista por operacion)."))
				.schemaRequirement(ESQUEMA_SESION, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
						.in(SecurityScheme.In.COOKIE).name(cookieSesion.nombre())
						.description("JWT en cookie HttpOnly; se obtiene con los POST de login (o el segundo factor)."))
				.schemaRequirement(ESQUEMA_CSRF, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
						.in(SecurityScheme.In.HEADER).name(CABECERA_CSRF)
						.description("Valor de la cookie XSRF-TOKEN (se emite con GET /api/auth/csrf). "
								+ "Obligatorio en toda ruta que escribe y en la descarga administrativa de documentos."));
	}

	/** Un {@code operationId} legible y estable (springdoc agrega sufijos numericos a los nombres repetidos). */
	@Bean
	OperationCustomizer identificadorEstable() {
		return (operacion, metodo) -> {
			String controlador = metodo.getBeanType().getSimpleName().replaceFirst("Controller$", "");
			operacion.setOperationId(controlador + "_" + metodo.getMethod().getName());
			return operacion;
		};
	}

	@Bean
	OpenApiCustomizer politicaDeRutasYErrores() {
		return openApi -> {
			registrarModeloDeError(openApi);
			if (openApi.getPaths() == null) {
				return;
			}
			openApi.getPaths().forEach((ruta, item) -> item.readOperationsMap()
					.forEach((metodo, operacion) -> personalizar(metodo.name() + " " + ruta, operacion)));
		};
	}

	private static void registrarModeloDeError(OpenAPI openApi) {
		if (openApi.getComponents() == null) {
			openApi.setComponents(new Components());
		}
		Map<String, Schema> modelo = new LinkedHashMap<>(ModelConverters.getInstance(true).readAll(ErrorRespuesta.class));
		modelo.putAll(ModelConverters.getInstance(true).readAll(DetalleError.class));
		modelo.forEach((nombre, esquema) -> openApi.getComponents().addSchemas(nombre, esquema));
	}

	private static void personalizar(String clave, Operation operacion) {
		Ruta ruta = RUTAS.get(clave);
		if (ruta == null) {
			// Una ruta nueva sin entrada en la tabla se documenta con lo inferido; OpenApiRutasTest la rechaza.
			return;
		}
		boolean escribe = !clave.startsWith("GET ");
		boolean csrf = escribe || LECTURAS_CON_CSRF.contains(clave);
		boolean publica = PUBLICAS.contains(clave);
		boolean mfa = clave.contains(" /api/auth/admin/mfa/");

		Map<Integer, Set<String>> errores = new TreeMap<>();
		ruta.errores().forEach(e -> agregar(errores, Integer.parseInt(e.substring(0, 3)), e.substring(4)));
		if (operacion.getRequestBody() != null) {
			agregar(errores, 400, "VALIDACION");
		}
		if (operacion.getRequestBody() != null || (operacion.getParameters() != null && !operacion.getParameters().isEmpty())) {
			agregar(errores, 400, "SOLICITUD_INVALIDA");
		}
		if (csrf) {
			agregar(errores, 403, "CSRF_INVALIDO");
		}
		if (!publica) {
			agregar(errores, 401, "NO_AUTENTICADO");
			agregar(errores, 503, "SERVICIO_NO_DISPONIBLE");
			if (!CUALQUIER_SESION.contains(clave)) {
				agregar(errores, 403, "ACCESO_DENEGADO");
			}
		}

		ApiResponses respuestas = new ApiResponses();
		ApiResponse exito = clave.equals(DESCARGA_ADMIN) || clave.equals(DESCARGA_TUTOR) ? archivo() : exito(operacion, ruta);
		respuestas.addApiResponse(String.valueOf(ruta.exito()), exito);
		errores.forEach((estado, codigos) -> respuestas.addApiResponse(String.valueOf(estado),
				respuestaDeError(estado, codigos)));
        if (clave.equals("POST /api/familia/deportistas/{id}/documentos")
                || clave.equals("POST /api/admin/deportistas/{id}/comprobantes-pago")
                || clave.equals("POST /api/familia/deportistas/{id}/documentos/{documentoId}/reemplazo")
                || clave.equals("POST /api/familia/tutores/{id}/documentos")
                || clave.equals("POST /api/familia/tutores/{id}/documentos/{documentoId}/reemplazo")) {
            respuestas.addApiResponse("200", new ApiResponse().description("Repetición de una carga confirmada, sin duplicado.").content(exito.getContent()).headers(exito.getHeaders()));
        }
		if (clave.equals("POST /api/admin/lista-buena-fe/plantillas")) {
			parametrosAlFormulario(operacion);
			respuestas.addApiResponse("200", new ApiResponse().description("El mismo archivo ya estaba cargado: devuelve esa revisión, sin cambios.")
					.content(exito.getContent()));
		}
		if (clave.equals("POST /api/familia/solicitudes/deportistas")) {
			respuestas.addApiResponse("200", new ApiResponse()
					.description("Solicitud abierta propia para ese DNI (o repetición de ese resultado), sin cambios.")
					.content(exito.getContent()));
		}
		if (clave.equals("POST /api/familia/solicitudes/correcciones")) {
			respuestas.addApiResponse("200", new ApiResponse()
					.description("Solicitud abierta propia del mismo tipo y datos para ese deportista (o repetición del resultado original).")
					.content(exito.getContent()));
		}
		if (clave.equals("POST /api/familia/solicitudes/responsabilidades")) {
			respuestas.addApiResponse("200", new ApiResponse()
					.description("Solicitud abierta propia con las mismas referencias y tipo (o repetición del resultado original).")
					.content(exito.getContent()));
		}
		operacion.setResponses(respuestas);

		operacion.setSecurity(seguridad(publica, csrf));
		if (DESCRIPCIONES.containsKey(clave)) {
			operacion.setDescription(DESCRIPCIONES.get(clave));
		} else if (mfa) {
			operacion.setDescription("Solo con el token de MFA pendiente (un ADMIN con sesion completa recibe 403).");
		} else if (clave.startsWith("GET /api/auth/me")) {
			operacion.setDescription("Identidad de la sesion actual; vale tambien con MFA pendiente.");
		}
	}

	/** springdoc publica como parámetros de la URL los datos que acompañan al archivo en el formulario. */
	private static void parametrosAlFormulario(Operation operacion) {
		Schema<?> formulario = operacion.getRequestBody().getContent().get("multipart/form-data").getSchema();
		operacion.getParameters().forEach(p -> {
			formulario.addProperty(p.getName(), p.getSchema());
			formulario.addRequiredItem(p.getName());
		});
		operacion.setParameters(null);
	}

	private static void agregar(Map<Integer, Set<String>> errores, int estado, String codigo) {
		errores.computeIfAbsent(estado, e -> new LinkedHashSet<>()).add(codigo);
	}

	/** Reutiliza el cuerpo que springdoc infirio del tipo de retorno y solo corrige el codigo de exito. */
	private static ApiResponse exito(Operation operacion, Ruta ruta) {
		ApiResponse inferida = operacion.getResponses() == null ? null : operacion.getResponses().get("200");
		if (inferida == null && operacion.getResponses() != null) {
			inferida = operacion.getResponses().values().stream().findFirst().orElse(null);
		}
		ApiResponse exito = new ApiResponse();
		switch (ruta.exito()) {
			case 204 -> exito.description("Sin contenido");
			case 201 -> {
				exito.description("Creado");
				if (inferida != null) {
					exito.content(inferida.getContent());
				}
				if (ruta.location()) {
					exito.addHeaderObject("Location", new Header().description("Ruta del recurso creado")
							.schema(new Schema<String>().types(Set.of("string"))));
				}
			}
			default -> {
				exito.description("OK");
				if (inferida != null) {
					exito.content(inferida.getContent());
				}
			}
		}
		return exito;
	}

	/** 200 binario: el tipo es el registrado del documento (PDF, JPEG o PNG), siempre como adjunto. */
	private static ApiResponse archivo() {
		Content contenido = new Content();
		for (String tipo : List.of("application/pdf", "image/jpeg", "image/png")) {
			contenido.addMediaType(tipo, new MediaType().schema(new Schema<String>().types(Set.of("string")).format("binary")));
		}
		return new ApiResponse().description("OK. Bytes verificados del documento.").content(contenido)
				.addHeaderObject("Content-Disposition", new Header()
						.description("attachment con nombre neutro (tipo documental y extension, sin datos de personas)")
						.schema(new Schema<String>().types(Set.of("string"))));
	}

	private static ApiResponse respuestaDeError(int estado, Set<String> codigos) {
		Schema<?> modelo = new Schema<>().$ref("#/components/schemas/" + ESQUEMA_ERROR);
		return new ApiResponse().description("Error " + estado + ". codigo: " + String.join(" | ", codigos))
				.content(new Content().addMediaType("application/json", new MediaType().schema(modelo)));
	}

	private static List<SecurityRequirement> seguridad(boolean publica, boolean csrf) {
		List<SecurityRequirement> requisitos = new ArrayList<>();
		SecurityRequirement requisito = new SecurityRequirement();
		if (!publica) {
			requisito.addList(ESQUEMA_SESION);
		}
		if (csrf) {
			requisito.addList(ESQUEMA_CSRF);
		}
		// Una lista vacia es explicita en OpenAPI: sin requisitos de seguridad (ruta publica de lectura).
		if (!requisito.isEmpty()) {
			requisitos.add(requisito);
		}
		return requisitos;
	}
}
