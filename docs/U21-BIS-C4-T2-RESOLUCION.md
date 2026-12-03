# U21-bis/C4 T2 — Contrato de resolución administrativa

**Estado: D15 y D16 implementadas y verificadas localmente; RDD pendiente.** No es un contrato desplegado. Base: `e3ae59f96df2a77e91d98c719d6119976d87254c`, revisión T1 reconocida `review-47811a6588179f2b`. No reabre T1 ni modifica C3.

## API y transiciones propuestas

| Ruta | C4 | Compatibilidad C3 |
|---|---|---|
| `GET /api/admin/solicitudes-familiares?tipo=RESPONSABILIDAD` | Misma paginación, filtros de familia y estado, y forma de bandeja existente. Cuenta y filtra únicamente C4 de la escuela autenticada. | Sin `tipo`, conserva `ALTA_DEPORTISTA`; no incluye C4 por defecto. |
| `GET /api/admin/solicitudes-familiares/{id}` | Según el tipo persistido y la escuela. Forma C4: `{solicitud, solicitanteId, tutorId, deportistaId, tipoDeclarado, elegible, motivoCodigo, motivoDetalle, resultadoVigenciaId, referencias?}`. `referencias` es el campo nominal opcional descrito en `U21-BIS-C4-RESPONSABILIDADES.md`. El resultado y los motivos son nulos si no aplican; `elegible` es una lectura informativa, no una autorización. No trae datos de familias vecinas ni, fuera de esos nombres, datos personales de las fichas. | Mismo detalle, errores y forma C3, sin nuevos campos C4. |
| `POST /api/admin/solicitudes-familiares/{id}/resolucion` | Cuerpo cerrado: `{accion, versionEsperada, motivoCodigo?, motivoDetalle?}`. Versión decimal en cadena, como en C3. No acepta tipo, actor, escuela, familia ni personas aportadas por el cliente. Éxito `200`: `{id, estado, version, resultadoVigenciaId}`; versión decimal incrementada y resultado no nulo solo al confirmar. | Mismas acciones, validación y representación C3; conservar también los errores con C3 apagado y el orden observable de validación. |

Todas requieren ADMIN con sesión y MFA vigentes; POST requiere CSRF. Lecturas `no-store`. El listado usa el filtro explícito; detalle y POST despachan por tipo persistido consultado con el alcance de la escuela. El resolver vuelve a comprobar tipo, rol, estados y alcance en la transacción. Ante ID sin tipo visible, se conserva la precedencia histórica de la bandera C3 para sus lecturas y acciones; `CONFIRMAR`, acción exclusiva C4, devuelve un 404 uniforme para ID ajeno o inexistente. El procesamiento C3 no acepta `CONFIRMAR` ni cambia de DTO. Probar regresión diferencial de los contratos compartidos contra `e3ae59f`.

| Acción C4 | Transición desde PENDIENTE | Datos adicionales |
|---|---|---|
| `CONFIRMAR` | `APROBADA`, crea una vigencia nueva | No acepta motivo ni detalle; exige elegibilidad vigente y ambas banderas. |
| `OBSERVAR` | `OBSERVADA` | Motivo D13 y detalle recortado obligatorio de 1 a 500 caracteres, sin datos de fichas. |
| `RECHAZAR` | `RECHAZADA` | Motivo D13 obligatorio; no acepta detalle. |

Motivos: `DATOS_INCOMPLETOS`, `NO_PUDIMOS_VERIFICAR`, `CONTACTE_AL_CLUB`. Ninguna acción ADMIN resuelve desde `OBSERVADA` ni terminal: en `OBSERVADA` la familia puede reenviar o retirar según T1. Perder elegibilidad bloquea confirmar pero no observar o rechazar (D12). **D16 — Vigencia preexistente o concurrente:** aun si coincide el tipo declarado, no adoptar, reemplazar ni revocar la vigencia existente, ni rechazar la solicitud automáticamente. Responder `409 RESPONSABILIDAD_YA_VIGENTE` y no cambiar estado, versión, resultado ni auditoría.

- `400` validación del cuerpo, acción y motivo; `401/403` sesión, autorización, MFA o CSRF según la política existente; `404 SOLICITUD_NO_ENCONTRADA` uniforme para ID inexistente o de otra escuela.
- `409 EDICION_DESACTUALIZADA` para versión obsoleta; `409 ESTADO_INCOMPATIBLE` para estado no resoluble; `409 RESPONSABILIDAD_NO_ELEGIBLE` al confirmar tras perder elegibilidad; `409 RESPONSABILIDAD_YA_VIGENTE` para vigencia preexistente/concurrente; `409 CONFLICTO_CONCURRENCIA` ante bloqueo ocupado, vencimiento del plazo o aislamiento. Sin reintento automático de la decisión humana.
- C4 apagado: `503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO` para consulta y acciones C4. C4 activo y alta administrativa de responsables apagada: se permite consultar, observar y rechazar; confirmar falla con `503 ALTA_RESPONSABLES_DESHABILITADA`. C3 mantiene su bandera y errores actuales, sin depender de C4 ni de la bandera de alta de responsables.
- Conexión dedicada ausente, incorrecta o sin permiso: `503 CONEXION_RESOLUCION_NO_DISPONIBLE`, sin recurrir al rol común. Fallo de auditoría/infraestructura: se revierte la transacción y se devuelve error genérico, sin SQL, PII ni metadatos de permisos (`500 ERROR_INTERNO` si la causa no es un privilegio o bloqueo identificado).

## Persistencia, permisos y auditoría

V25, libre en la base, exclusivamente aditiva. Mantener el sobre C3/C4 y sus restricciones: al confirmar C4, `resultado_deportista_id` sigue apuntando al deportista ya vinculado. Guardar `resultadoVigenciaId` en una tabla de resultados C4 sin privilegios para el rol común, con una fila por solicitud y FK que impida asociar una vigencia de otra escuela, familia o par. No crear/editar `familia_deportista`. La rutina confirma únicamente si obtuvo una vigencia nueva; no adopta el resultado de un alta anterior. Guardar resultado antes de la transición del sobre dentro de la misma transacción y exigir su presencia para registrar `APROBADA` C4. Observación y rechazo no generan resultado de vigencia.

D15 autoriza únicamente `EXECUTE` sobre dos funciones nuevas acotadas, `c4_consultar_solicitud_admin` y `c4_resolver_solicitud_admin`, **solo** a `banfield_resolucion_admin`, sin opción de delegar. No añadir permisos a `banfield_runtime` ni a `PUBLIC`, DML directo sobre tablas, acceso a marcas privadas, membresías ni `EXECUTE` directo a la rutina de alta V16 para el login dedicado. Las funciones con propietario del esquema y `search_path` fijo comprueban el login real y el ADMIN activo de la escuela. El actor humano proviene de la sesión autenticada en Java: un UUID enviado por el cliente no autentica. El nuevo script de permisos se ejecutaría como propietario después de V25 y de los grants existentes, antes de habilitar C4; no es una instrucción de despliegue autorizada.

La función de resolución reutiliza internamente la primitiva de vigencias de V16 —no encadena el servicio Java de alta directa—. Conservar su evento de alta de vigencia. Adaptar por nueva migración la función de auditoría de V23.4 para que registre `SOLICITUD_RESPONSABILIDAD_<ESTADO>` y el ID del resultado cuando corresponda, sin texto libre ni valores de fichas en el evento. No cambiar códigos, payload ni login de la rama C3. Vigencia + resultado + transición versionada + auditoría se confirman juntos o se revierten juntos. Seleccionar la conexión dedicada antes del límite transaccional; no emplear una segunda conexión para el resultado ni la auditoría. T2 usa solo JDBC sobre el gestor y la fuente enrutada existentes; la resolución C3 conserva su camino JPA/JDBC. Verificar PID, usuario de sesión y transacción si intervienen ambos en un camino.

## Orden de bloqueos propuesto (requiere prueba en PostgreSQL)

C3 toma familia → solicitud → deportista. El alta directa de vigencia toma deportista → familia/tutor y luego marcas. No hay un único orden heredado. Mantener intactos ambos flujos y evitar añadir una espera inversa en T2:

1. Localizar por escuela y tipo; adquirir familia (`FOR NO KEY UPDATE`), luego la solicitud (`FOR UPDATE`). Serializa con corrección/retiro C4 y con resoluciones de la misma familia. Volver a leer estado, versión y alcance bajo esos bloqueos.
2. Solo al confirmar: deportista `FOR UPDATE NOWAIT`, luego tutor y vínculo con bloqueos de lectura que excluyan sus bajas/ediciones. Si el alta directa o la revocación ya tiene el deportista, la confirmación no espera con la familia tomada: devuelve conflicto y libera la transacción. Aplicar `lock_timeout` a las demás esperas. Revalidar familia, deportista, tutor y vínculo antes de crear.
3. La primitiva V16 toma sus marcas en orden familia → deportista → vínculo → tutor. No adquirir una vigencia antes de sus referencias. Las bajas conservan sus bloqueos padre → marca → vigencias. Si confirma primero, una revocación posterior cierra la vigencia con el mecanismo vigente; si la revocación o inactivación gana primero, una confirmación posterior no la abre.

El orden y sus modos no se consideran demostrados. Probar con dos conexiones reales las carreras en ambos sentidos y que el conflicto nunca deja escrituras ni auditoría parcial.

## Evidencia y seguimientos

- **T2 directo:** R1-001 informa la separación de confianza del nuevo resolver, sin cambiar la vía familiar T1. R2-001 aporta el orden de grants, que se documentará también para V25. R3-001 informa pruebas de detalle bajo credenciales reales; el caso específico del detalle familiar T1 queda como seguimiento separado.
- **Fuera de T2:** R3-002 (repeticiones entre dos cuentas en T1) y R4-001 (medición predespliegue de V24 con tráfico C3). Preservar todos los avisos C3; no reabrir T1.
- Verificación exigida: RED/GREEN, unitarias, WebMvc/OpenAPI, PostgreSQL 17 real con roles y fallos, escenarios de la autorización, suites normal y DB global nuevas, verificador independiente y consentimiento RDD al nuevo candidato. Riesgos 1/2/3/4: migración, seguridad, contrato compartido y concurrencia.

Antes de un despliegue futuro, medir los bloqueos de V25 sobre tablas existentes con datos representativos y validar el orden de grants en el entorno destino. No se modifica ni activa producción.

## Decisiones D15 y D16 aprobadas

### D15 — Privilegios del rol dedicado

Autorizo conceder exclusivamente EXECUTE a banfield_resolucion_admin sobre las dos nuevas funciones acotadas de C4:

- Consulta del detalle administrativo.
- Resolución administrativa.

Condiciones obligatorias:

- Sin nuevos accesos directos a tablas.
- Sin nuevos privilegios para banfield_runtime ni PUBLIC.
- Sin ampliar membresías de roles.
- Sin modificar los contratos ni privilegios existentes de C3.
- Mantener ADMIN, MFA, CSRF y aislamiento por escuela como parte de la frontera de confianza.
- Si se utiliza SECURITY DEFINER, garantizar propietario apropiado, search_path seguro, referencias calificadas y revocación explícita de EXECUTE a PUBLIC dentro de la migración.
- Evitar ventanas intermedias de permisos excesivos durante la aplicación de V25.
- Demostrar los permisos efectivos mediante PostgreSQL 17 real y conexiones con los roles correspondientes.

### D16 — Responsabilidad ya vigente

Si al confirmar una solicitud existe una vigencia tutor–deportista, devolver HTTP 409 con código RESPONSABILIDAD_YA_VIGENTE, incluso cuando coincida el tipo declarado.

En ese escenario:

- No modificar ni reemplazar la vigencia.
- No modificar el estado ni la versión de la solicitud.
- No registrar una confirmación exitosa.
- No modificar permisos, vínculos familiares, identidad ni cuentas.
- Permitir que ADMIN posteriormente observe o rechace la solicitud mediante una nueva acción explícita.

Respetar el formato de errores vigente.

### Concurrencia

Autorizo evaluar e implementar el orden de bloqueos propuesto:

familia → solicitud → deportista con NOWAIT → tutor y vínculo → marcas de V16.

Este orden es una hipótesis técnica que debe demostrarse mediante PostgreSQL 17 real.

Verificá especialmente:

- Alta administrativa directa concurrente.
- Doble confirmación.
- Revocación del vínculo.
- Inactivación del tutor.
- Corrección y retiro concurrentes.
- Fallos de adquisición NOWAIT y rollback.
- Ausencia de modificaciones parciales.
- Ausencia de regresiones en las operaciones existentes de C3 y de vigencias.

No introducir reintentos automáticos que reproduzcan una decisión administrativa sin nueva confirmación del usuario.

Si el orden propuesto resulta incompatible con las invariantes existentes, detenete y presentá la evidencia y una alternativa.
