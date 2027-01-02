# Seguridad — Banfield Patín Carrera

Estrategia de autenticación y control de acceso implementada en el backend (`backend/`, Spring Boot 4 / Spring Security 7).
Este documento describe lo que el código hace hoy; los puntos abiertos están en la sección 13. El contrato de rutas de familias, deportistas y vínculos está en [FAMILIAS-DEPORTISTAS.md](FAMILIAS-DEPORTISTAS.md).

## 1. Resumen de la estrategia

- Roles: `ADMIN` y `FAMILIA`. Sin Supabase Auth: la autenticación es propia del backend.
- Sesión: un único JWT HS256 emitido por el backend, entregado **solo** en una cookie `HttpOnly`. Sin refresh token.
  El token nunca viaja en el cuerpo de una respuesta ni se guarda en `localStorage`.
- Protección CSRF activa para todo `POST/PUT/PATCH/DELETE`, incluidos login y registro.
- Las cuentas ADMIN no se crean por HTTP: solo con el bootstrap por entorno (sección 8).
- Las cuentas ADMIN exigen segundo factor TOTP (RNF-03, sección 9): la contraseña sola no abre una sesión de ADMIN.
- Las cuentas FAMILIA solo se crean consumiendo una invitación emitida por un ADMIN (sección 7). No hay registro libre.
- La escuela nunca la envía el cliente: sale de la configuración (login), de la invitación (registro) o del JWT (resto).
- Cada solicitud autenticada revalida en la base que la sesión sigue vigente (usuario, escuela y familia activos, rol y familia coherentes
  con el token), sin cache: una desactivación rige desde la siguiente solicitud (sección 2, «Revalidación de la sesión en cada solicitud»).

## 2. JWT y cookie de sesión

| Aspecto | Valor |
|---|---|
| Algoritmo | HS256 con un secreto compartido (`JWT_SECRET`, base64, mínimo 32 bytes decodificados) |
| Claims | `iss`, `sub` (id de usuario), `iat`, `exp`, `jti`, `rol`, `escuela_id`, `familia_id` (solo FAMILIA) y `mfa` (solo ADMIN: `PENDIENTE` o `COMPLETADA`) y `mfa_renovado` (solo en el token pendiente renovado al enrolar, sección 9) y `version_sesion` (entero, V19: generación de sesiones de la cuenta; ver «Revalidación»). Sin email ni datos personales |
| Duración | `JWT_DURACION`, por defecto `PT8H` (se valida entre `PT5M` y `PT24H`). El token de un ADMIN con MFA pendiente dura `MFA_DURACION_PENDIENTE`, por defecto `PT5M` (entre `PT1M` y `PT15M`) |
| Cookie | Nombre `BP_SESION` (configurable), `HttpOnly`, `Path=/`, `Max-Age` igual a la duración del JWT |
| `Secure` | `AUTH_COOKIE_SECURE`; el valor por defecto de la aplicación es `true`. Solo el perfil `dev` y los ejemplos locales lo desactivan |
| `SameSite` | `AUTH_COOKIE_SAME_SITE`: `Lax` por defecto; `Strict` o `None`. `None` exige `Secure=true` (si no, la aplicación no arranca) |
| Lectura | Solo desde la cookie. Un `Authorization: Bearer` se ignora. Las rutas públicas de autenticación ignoran la cookie para que una cookie vencida no impida iniciar sesión |

Un token vencido, manipulado, firmado con otra clave, con `alg=none` o con un claim faltante produce `401`. Un token de ADMIN
sin claim `mfa` válido (`PENDIENTE` o `COMPLETADA`), por ejemplo uno emitido antes de existir el MFA, también produce `401`.

### Revalidación de la sesión en cada solicitud

Un JWT válido (firma, vencimiento, emisor y claims) no basta: en **cada** solicitud autenticada, sin ningún cache, se consulta la base y la sesión
solo es vigente si:

- el usuario (`sub`) existe y está activo;
- su escuela está activa;
- el `rol` y el `familia_id` del token coinciden con la fila del usuario (un token de ADMIN de quien hoy es FAMILIA, o con la familia de otro, se rechaza);
- para un token de FAMILIA, la familia existe en esa escuela y está activa (desactivar una familia cierra la sesión de todos sus usuarios).
- la `version_sesion` del token es la vigente de la cuenta (`usuario.version_sesion`, V19). Quitar el acceso a una cuenta la incrementa **en la misma
  sentencia** que la desactiva y nunca retrocede (trigger): todo token anterior queda revocado para siempre, sin depender de la hora ni de la
  precisión del `iat`, y reactivar la cuenta no lo revive. Un login emite la versión de la cuenta activa leída con su fila tomada (`FOR NO KEY UPDATE`); la
  renovación del token de MFA pendiente y la sesión completa heredan la del token presentado. Un token **sin** el claim (emitido por un backend
  anterior a este contrato) se lee como versión 0: vale mientras la cuenta nunca haya sido revocada y deja de valer con la primera revocación.
  Un claim presente que no es un entero no negativo es un token mal formado (`401`).

| Resultado de la revalidación | Respuesta |
|---|---|
| Sesión no vigente (cualquier causa anterior) | `401 NO_AUTENTICADO` y la cookie `BP_SESION` se **borra** (`Max-Age=0`, mismos atributos que `/api/auth/me`) |
| La base no responde (cualquier `DataAccessException`: caída, tiempo de espera del pool) | `503 SERVICIO_NO_DISPONIBLE` y la cookie **no** se toca: el estado de la sesión es desconocido y un `401` cerraría sesiones durante una caída. El error se registra sin token ni ids |
| Token inválido (firma, vencimiento, claims) | `401 NO_AUTENTICADO` de siempre, sin consulta a la base y sin borrar la cookie |

- **Alcance:** todas las rutas autenticadas (`/api/admin/**`, `/api/familia/**`, `/api/auth/me`, `/api/auth/logout`, las de MFA) y también los tokens con
  MFA pendiente (un ADMIN desactivado no puede enrolar, confirmar ni verificar). Las rutas públicas (`/api/auth/csrf`, los logins, `invitaciones/validar`,
  `registro/invitacion`) y los anónimos nunca llegan a la consulta: el resolver devuelve `null` para ellos. Cerrar sesión con una sesión muerta responde
  `401` y borra la cookie (sin evento `LOGOUT`).
- **Implementación:** el filtro de bearer sigue armado a mano (no `oauth2ResourceServer()`, que desactiva CSRF para tokens en cookie) y su `ProviderManager`
  contiene un decorador, `ProveedorJwtSesionVigente`, que envuelve al `JwtAuthenticationProvider`: primero el delegado valida el JWT y solo después se llama al
  puerto `VerificadorSesionVigente`, implementado por `SesionVigenteJdbc`. Los fallos los resuelve `ManejadorFalloToken` (registrado con
  `setAuthenticationFailureHandler`). La sesión muerta se rechaza antes de que exista un `SecurityContext`. El orden de la cadena no cambia: CSRF se evalúa
  antes (un `POST` sin token CSRF recibe `403` aunque la sesión esté muerta).
- **Falla cerrado:** el verificador es un bean obligatorio de la cadena de seguridad (sin alternativa opcional): si falta, la aplicación no arranca en lugar
  de dejar pasar a todos. Una excepción que no sea de acceso a datos tampoco autentica (error `500`).
- **Costo:** una sola sentencia SQL por solicitud autenticada, solo búsquedas por clave primaria sobre tablas de pocas filas, con `JdbcClient` en
  auto-commit (sin `BEGIN`/`COMMIT` ni Hibernate). El costo es el viaje de ida y vuelta a la base (unos pocos ms en la misma región; hasta ~40 ms entre
  regiones), contra el objetivo de RNF-06 de p95 ≤ 500 ms. No hay cache ni TTL: la obsolescencia es cero.
- **Autenticación sin estado, con una salvedad:** el JWT sigue siendo la única credencial, no hay sesión en servidor ni refresh token, y escalar no cambia
  (la base es compartida). Pero la autenticación ya no es autocontenida: «válida» significa «JWT válido **y** principal activo en la base», por lo que
  cada solicitud autenticada depende de la disponibilidad de la base (`503` si cae) y el camino de autenticación hace I/O. Es el intercambio buscado:
  revocación en la siguiente solicitud en lugar de hasta 8 h.
- No requiere migración. `GET /api/auth/me` conserva su propia recarga del usuario (redundante para decidir el `401`, pero arma el cuerpo).

## 3. CSRF, SameSite y CORS

- CSRF con el soporte SPA de Spring Security: cookie `XSRF-TOKEN` legible por el frontend y header `X-XSRF-TOKEN`.
  El frontend obtiene la cookie con `GET /api/auth/csrf` antes del primer `POST`. Un `POST` sin token válido recibe `403 CSRF_INVALIDO`.
- Tras iniciar o cerrar sesión se descarta el token CSRF anterior; el frontend vuelve a pedir `/api/auth/csrf`.
- `SameSite=Lax` es la postura por defecto y es suficiente si el frontend y la API comparten sitio. Si se despliegan en sitios
  distintos hará falta `SameSite=None; Secure` y CORS explícito; CSRF sigue siendo la defensa principal en ese caso.
- Despliegue preferido: mismo origen detrás de un reverse proxy. Entonces `CORS_ORIGENES_PERMITIDOS` queda vacío y CORS
  permanece desactivado.
- Si se configura CORS: orígenes explícitos (nunca comodín), `allowCredentials=true`, métodos `GET/POST/PUT/PATCH/DELETE`
  y solo los headers `Content-Type`, `X-XSRF-TOKEN` e `Idempotency-Key` (exigido por la carga documental). Esa cabecera
  no amplía orígenes ni reemplaza CSRF.

## 4. Matriz 401 / 403

| Situación | Respuesta |
|---|---|
| Sin sesión (o sesión inválida) en una ruta privada | `401 NO_AUTENTICADO` |
| JWT válido pero sesión no vigente en la base (usuario, escuela o familia inactivos o inexistentes; rol o familia que no coinciden) | `401 NO_AUTENTICADO` y la cookie de sesión se borra |
| La base no responde al revalidar la sesión | `503 SERVICIO_NO_DISPONIBLE`, sin borrar la cookie |
| Autenticado con el rol equivocado | `403 ACCESO_DENEGADO` |
| Falta o no coincide el token CSRF | `403 CSRF_INVALIDO` |
| `/api/admin/**` | solo `ADMIN` con sesión completa (`mfa=COMPLETADA`); un ADMIN con MFA pendiente recibe `403` |
| `/api/familia/**` | solo `FAMILIA` |
| `/api/auth/me`, `/api/auth/logout` | autenticado (también un ADMIN con MFA pendiente) |
| `/api/auth/admin/mfa/**` | solo un ADMIN con MFA pendiente (autoridad `MFA_PENDIENTE`); un ADMIN con sesión completa o FAMILIA reciben `403` |
| `/api/auth/csrf`, `login`, `admin/login`, `invitaciones/validar`, `registro/invitacion` | públicas (las de `POST` siguen exigiendo CSRF) |
| `/v3/api-docs` (y `/v3/api-docs.yaml`) | especificación OpenAPI (RNF-14): **pública solo con el perfil `dev`** (y solo `GET`); en cualquier otro perfil exige `ADMIN` con sesión completa (anónimo `401`, FAMILIA o ADMIN con MFA pendiente `403`) y pasa por la misma revalidación central de sesión. Con el perfil `prod` la ruta no existe (sección 4.1) |
| Cualquier otra ruta | exige `ADMIN` o `FAMILIA` con sesión completa; denegada por defecto (`401` si es anónimo, `403` con MFA pendiente) |

Todos los errores son JSON `{codigo, mensaje, detalles}`; nunca HTML ni trazas de pila.

### 4.1 Especificación OpenAPI (`/v3/api-docs`, RNF-14)

Se genera con `springdoc-openapi-starter-webmvc-api` 3.1.1 (solo el módulo de la especificación; **no** se incluye Swagger UI, y `springdoc.swagger-ui.enabled=false`
en todos los perfiles). OpenAPI **no cambia** ninguna regla de autorización, CSRF ni sesión de la API: solo agrega la ruta de la especificación fuera de `/api/**`.

| Perfil | `GET /v3/api-docs` | Cómo se logra |
|---|---|---|
| `dev` | `200` aun sin sesión (solo `GET`; cualquier otro método sigue las reglas generales) | `SeguridadConfig`: `permitAll` solo si el perfil `dev` está activo |
| sin `dev` ni `prod` (por ejemplo, un entorno de pruebas o staging) | `401` anónimo; `403` FAMILIA o ADMIN con MFA pendiente; `200` ADMIN con sesión completa; sesión no vigente `401` + cookie borrada; base caída `503` | `hasRole("ADMIN")`, igual que `/api/admin/**`, tras la revalidación central |
| `prod` | la ruta no existe (`404` con un ADMIN, `401` anónimo, `403` FAMILIA) | `application-prod.yml`: `springdoc.api-docs.enabled=false` |

- El perfil `prod` se activa con `SPRING_PROFILES_ACTIVE=prod` en el despliegue de producción. Si no se activara, la ruta sigue siendo solo para `ADMIN` con sesión
  completa (nunca pública fuera de `dev`).
- El documento se acota a `/api/**` (`springdoc.paths-to-match`): no muestra actuator, `/error` ni rutas de prueba. No contiene ejemplos ni valores con apariencia real. Los
  únicos campos de secretos son los previstos: el token de la invitación recién creada y el secreto TOTP del enrolamiento (una sola vez), el token CSRF y las contraseñas
  de las solicitudes de login y registro. Una prueba (`OpenApiSinDatosSensiblesTest`) fija esa lista.
- Se obtiene con `curl --cookie "BP_SESION=<sesión de ADMIN>" http://host/v3/api-docs` o, en `dev`, sin cookie.

### 4.2 Módulos ofrecidos a la sesión (`GET /api/modulos`, M14)

Sin parámetros y solo con sesión completa (anónimo `401`; ADMIN con segundo factor pendiente `403`). Responde
`{"modulos": {"<clave>": "ACTIVO" | "CONSULTA"}}` con `Cache-Control: no-store`. Una clave ausente no se ofrece.

- `ACTIVO`: la bandera está encendida (y lo que la operación además necesite: la carga documental exige almacenamiento, y la del
  ADMIN, que hoy es solo el comprobante de pago, exige también empadronamiento).
- `cargaPlantillas` (solo ADMIN) acompaña a `plantillas`: cargar una plantilla y generar su prueba procesan un archivo, y exigen además
  la carga documental con almacenamiento; leerlas y activarlas no.
- `accesoPlantillas` (solo ADMIN) dice qué puede hacer la sesión en la sección de plantillas, para ofrecer su acceso aunque
  Competencias esté oculta: `ACTIVO` si puede cargar (plantillas y carga habilitadas, aunque todavía no haya ninguna), `CONSULTA`
  si no puede cargar y la escuela tiene alguna plantilla guardada, ausente en el resto. Con las plantillas apagadas no se ofrece:
  sus lecturas se rechazan. La tabla se consulta solo cuando no se puede cargar. El menú, el enlace dentro de Competencias y la
  pantalla abierta por su dirección siguen esta misma clave.
- `confirmacionLista` (solo ADMIN): confirmar la versión definitiva de la lista de buena fe guarda su archivo y exige almacenamiento.
- `CONSULTA`: la bandera está apagada, el backend permite hoy leer ese módulo y la escuela (ADMIN) o la familia (FAMILIA) tiene
  datos. Se comprueba con un único `EXISTS` acotado por módulo apagado, filtrado por la escuela o familia de la sesión.
- Si las lecturas se rechazan con la bandera apagada, la clave se omite. El endpoint no habilita ni relaja ninguna lectura o
  escritura: cada operación conserva su autorización y su bandera.

Solo informa las claves del rol y capacidades visibles; no expone almacenamiento, arranque ni configuración interna. Si el rol
de la aplicación no puede leer una tabla (instalación sin el script de permisos de un módulo apagado), ese módulo se omite y
se registra una advertencia.

### Aislamiento de FAMILIA en el portal de solo lectura

El portal (`/api/familia/**`, detalle en [FAMILIAS-DEPORTISTAS.md](FAMILIAS-DEPORTISTAS.md)) aplica estas reglas, cada una fijada por pruebas:

- **Una sola sentencia con el alcance.** La autorización de cada lectura es el `WHERE` de **una** consulta que une vínculo, familia y deportista por id **y** escuela
  y exige vínculo `ACTIVO` y familia activa (`FamiliaDeportistaRepository.ALCANCE_FAMILIA`, `FamiliaRepository.buscarDelPortal`). Nunca se carga un deportista para
  comparar después en Java: no hay ventana entre leer y comprobar ni un predicado que pueda olvidarse. La identidad (escuela y familia) sale solo del JWT; un
  `familiaId` o `escuelaId` en la solicitud se ignora, y una cuenta FAMILIA sin familia no recibe datos.
- **404 uniforme, sin oráculo de existencia.** Un deportista de otra familia, de otra escuela, con vínculo revocado, pendiente o rechazado, o inexistente produce el
  mismo `404 DEPORTISTA_NO_ENCONTRADO`, con el mismo mensaje fijo y el mismo cuerpo byte a byte (`FamiliaPortalHttpDbTest`). Los DTO del portal omiten
  `escuelaId`, `esPrincipal`, datos del vínculo, marcas de tiempo y el DNI y el estado del tutor. Un deportista inactivo con vínculo `ACTIVO` es visible con
  `activo=false` (la inactividad deportiva no revoca el acceso); con vínculo revocado, no.
- **Datos deportivos anuales (`temp-3`).** `GET /api/familia/deportistas/{deportistaId}/temporadas[/{temporadaId}]` aplica la misma regla: el `WHERE` de una sola sentencia con el alcance de la familia (`ALCANCE_FAMILIA_JOINS` + `ALCANCE_FAMILIA_FILTRO`, cuyo texto conjunto es idéntico al anterior a partirlo y está fijado por `AlcanceFamiliaTest`) más la visibilidad: solo años menores o iguales al de la temporada activa de la escuela, y ninguno sin temporada activa. Un único `404` por endpoint para cualquier causa (cuerpo idéntico byte a byte), sin diagnosticar; un deportista propio sin temporadas visibles da `200 []`. Ver [TEMPORADAS.md](TEMPORADAS.md) sección 9.
- **Ficha mínima (`FE-04`).** `GET /api/familia/deportistas/{deportistaId}/ficha` devuelve una **lista cerrada** de campos (nombre, apellido, `edad`, `activo` y la temporada
  vigente) para que los datos sensibles innecesarios **no salgan del servidor**: no incluye DNI, CUIL, **fecha de nacimiento** (se envía solo la edad, calculada en
  `America/Argentina/Buenos_Aires`), nacionalidad, domicilio, teléfono ni correo, y la proyección interna que lleva la fecha para calcularla nunca se serializa. Son dos sentencias,
  **ambas con el alcance completo de la familia** (la segunda no confía en la primera), en una transacción de solo lectura `REPEATABLE_READ`: una respuesta `200` es siempre la de **una
  instantánea** en la que el vínculo era `ACTIVO`; una revocación confirmada **entre** las dos sentencias no se ve en esa solicitud (no produce un `404` ni una mezcla) y la
  solicitud siguiente da el `404` uniforme (`FamiliaPortalFichaDbTest`). Los demás casos de no acceso dan el mismo `404` byte a byte que el detalle
  (`FamiliaPortalFichaHttpDbTest`). **Riesgo residual:** `GET /api/familia/deportistas/{id}` (15 campos, con DNI, CUIL, fecha de nacimiento y domicilio) sigue existiendo, sin
  consumidor en las pantallas y sin cambios.
- **Sin escritura y sin auditoría.** No existe ninguna ruta que escriba bajo `/api/familia/` (`InventarioRutasTest`); cualquier otro método da `405` (con CSRF) o `403 CSRF_INVALIDO`.
  Las lecturas del portal no se auditan.
- **La revalidación central cubre al usuario y a la familia.** El portal no repite el `exists` de usuario: la revalidación de la sesión (sección 2) corre antes de
  cualquier controlador, es más estricta (usuario, escuela y familia activos, rol y familia coherentes) y no tiene cache. Una familia inactiva, un usuario
  desactivado o un vínculo revocado rigen desde la siguiente solicitud con el mismo token (matriz de JWT viejo en `FamiliaPortalHttpDbTest`). `f.activa = true` se
  conserva en la consulta como defensa en profundidad y se prueba a nivel de repositorio.
- **Espera de bloqueos acotada en cada transacción que toma un bloqueo de fila; no hay límite global.** Hay dos casos, con el mismo mecanismo
  (`LockTimeoutTransaccion`, que ejecuta `SET LOCAL lock_timeout` dentro de la transacción en curso): las transacciones de **vínculos** que toman
  `FOR UPDATE` sobre el deportista (vincular, revocar, cambiar principal; `banfield.vinculos.lock-timeout`) y las de **temporadas** que toman
  `FOR NO KEY UPDATE` (activar una temporada bloquea la fila de la escuela; editar los datos deportivos bloquea la fila de `deportista_temporada`;
  `banfield.temporadas.lock-timeout`). Ambas propiedades valen por defecto `PT3S`, entre 100 ms y 30 s (fuera de rango la aplicación no arranca). El límite
  vale solo hasta el fin de esa transacción, no se filtra a otras ni al pool y ninguna otra operación lo usa. Al vencer, o ante un *deadlock*, se responde
  `409 CONFLICTO_CONCURRENCIA` con un mensaje fijo propio de cada módulo (sin SQL, ids ni trazas), una sola línea `WARN` con la operación y la clase de la
  excepción, y la transacción se revierte sin escribir ni auditar. Detalle de temporadas en [TEMPORADAS.md](TEMPORADAS.md) secciones 3 y 8.
  Además, la edición de datos deportivos exige la revisión de la fila (`versionEsperada`, V10): una edición armada sobre una lectura vieja recibe `409 EDICION_DESACTUALIZADA` y no pisa el cambio posterior (ya no gana la última escritura).
- **DNI enmascarado en los listados ADMIN (O8).** Los listados de deportistas y los tutores anidados en el detalle de familia exponen `dniEnmascarado` (últimos 3 dígitos, resto `•`, mismo largo); el DNI completo solo viaja en los detalles individuales autorizados y, en el portal, en el detalle del propio deportista. Detalle y guardas en [FAMILIAS-DEPORTISTAS.md](FAMILIAS-DEPORTISTAS.md) sección 11.
- **Logs sin DNI ni CUIL aunque el nivel raíz sea DEBUG.** `application.yml` apaga el logger JDBC de Hibernate (`org.hibernate.orm.jdbc.error: OFF`, que de otro modo
  registra el mensaje de PostgreSQL con los valores de la clave) y fija en `INFO` los resolutores MVC `ExceptionHandlerExceptionResolver` y
  `ResponseStatusExceptionResolver`, que a `DEBUG` imprimen «Resolved [excepción]» con el mensaje completo. `DefaultHandlerExceptionResolver` emite esa línea a
  nivel `WARN`, por lo que `INFO` no la silenciaría; no se fija porque es inalcanzable (el `@ExceptionHandler(Exception)` de `ManejadorGlobalErrores` resuelve antes
  cualquier excepción de un controlador). Las violaciones de restricciones dejan una sola línea saneada (restricción, operación y clase). Pruebas:
  `ConfiguracionLoggingTest` (lee el `application.yml` real) y `LoggingExcepcionesTratadasTest` (raíz forzada a DEBUG, con controles negativos).

## 5. Login y protección contra enumeración

- `POST /api/auth/login` autentica solo `FAMILIA`; `POST /api/auth/admin/login` autentica solo `ADMIN`. La ruta de ADMIN no
  se publica ni se enlaza desde la interfaz pública. Un login de ADMIN correcto **no** devuelve una sesión completa: emite un
  token con `mfa=PENDIENTE` (sección 9).
- Email y contraseña incorrectos, usuario inexistente, rol equivocado para esa ruta, usuario/familia/escuela inactivos y
  bloqueo por intentos devuelven **la misma** respuesta `401 CREDENCIALES_INVALIDAS`. El motivo real solo queda en auditoría.
- Cuando el email no existe (o la clave está bloqueada) se ejecuta igualmente una comparación contra un hash ficticio para
  igualar tiempos.
- Un `404`, `409` o mensaje distinto nunca revela si un email existe. La única excepción es el registro con invitación válida:
  un email repetido en esa escuela responde `409 EMAIL_YA_REGISTRADO`, y solo quien posee la invitación llega a ese punto.

### Limitación de intentos (en memoria)

- Clave `ip|email`; por defecto 5 fallos en una ventana de 15 minutos bloquean la clave 15 minutos
  (`LOGIN_MAX_INTENTOS`, `LOGIN_VENTANA`, `LOGIN_BLOQUEO`). Un éxito reinicia el contador. Máximo 10.000 claves en memoria.
- Un intento bloqueado recibe la misma respuesta `401` que una credencial inválida, aunque la contraseña sea correcta. No hay `429`
  ni `Retry-After`, para no revelar el estado de la cuenta.
- El estado vive en la memoria de cada instancia: se pierde al reiniciar y no se comparte entre instancias. Es una mitigación,
  no un control de tipo WAF.
- `POST /api/auth/invitaciones/validar` usa su propia instancia del limitador, por IP; el bloqueo responde el error uniforme
  de invitación (`400 INVITACION_NO_DISPONIBLE`).
- La IP es `getRemoteAddr()`. Detrás de un proxy hay que configurar `server.forward-headers-strategy` para que sea la IP real;
  el backend no confía en un `X-Forwarded-For` crudo.

## 6. Contraseñas

- Hash con `DelegatingPasswordEncoder` (bcrypt por defecto, prefijo `{bcrypt}`); se re-hashea al iniciar sesión si el
  algoritmo queda desactualizado.
- Política: mínimo 10 caracteres, máximo 72 bytes UTF-8 (límite de bcrypt) y no vacía. Un valor que no cumple da `400` con el campo
  `password`, sin repetir el valor.
- Las contraseñas, los tokens, los códigos TOTP y los secretos MFA no se escriben en logs, auditoría, errores ni respuestas.
- Las búsquedas de los listados administrativos (`busqueda`) pueden contener nombres de menores y viajan en la query de un `GET`. La aplicación no las
  escribe en logs. Los logs de acceso del hosting, CDN o proxy quedan fuera de su control: configurarlos para omitir la query
  de `/api/admin/*` es **requisito obligatorio antes de producción** (Fase 10, `docs/ROADMAP.md` §1.3).

## 7. Invitaciones de registro FAMILIA

Un ADMIN emite la invitación (a una familia existente o creando una familia nueva en la misma operación). La persona
responsable la consume en `POST /api/auth/registro/invitacion`.

- Token de 256 bits (`SecureRandom`, Base64 URL sin relleno). Solo se guarda su SHA-256; el texto en claro se devuelve **una sola vez**
  en la respuesta de creación (`Cache-Control: no-store`) y nunca aparece en listados, logs ni auditoría.
- El token viaja en el cuerpo (`POST`), nunca en la URL de una petición, para que no quede en logs de acceso.
- **Enlace de registro (`enlaceRegistro`): `{FRONTEND_URL_BASE}/registro/invitacion#{token}`.** El token va en el *fragmento*,
  que el navegador no envía en ninguna petición: no llega al servidor de la SPA, proxies, CDN ni sus logs, ni viaja en `Referer`.
  El frontend lo lee una vez, lo retira de la barra de direcciones antes de validar, lo envía solo en el cuerpo de
  `invitaciones/validar` y `registro/invitacion`, y no lo guarda en el navegador (`Referrer-Policy: no-referrer` en la SPA).
- **Compatibilidad temporal con enlaces anteriores** (`/registro/invitacion/{token}`, ya no se generan): el frontend todavía los
  acepta. **Riesgo residual:** en esos enlaces el token viaja en la ruta de la petición del documento HTML, así que pudo quedar en
  logs de acceso del servidor web/CDN/proxy y en el historial del navegador. Mitigación: revocar y reemitir las invitaciones
  pendientes emitidas con el formato anterior (o esperar a que venzan: máximo 30 días) y retirar la compatibilidad pasado ese
  plazo. Mientras tanto, en producción: excluir o redactar la ruta `/registro/invitacion/*` en los logs de acceso del hosting,
  CDN y proxy, restringir quién puede leerlos y purgar los logs que ya la contengan. El hosting de la SPA debe enviar el header
  HTTP `Referrer-Policy: no-referrer` (además del `<meta>`), para que ninguna subpetición del documento lleve la URL como `Referer`.
- `FRONTEND_URL_BASE` debe ser una URL absoluta `http(s)` sin credenciales, query ni fragmento (si no, la aplicación no arranca).
  Con el perfil `prod` es **obligatoria y debe ser `https`** (`VerificadorUrlFrontendProduccion`): el enlace se comparte por
  canales externos y no puede apuntar a un origen no confiable.
- Vigencia por defecto 7 días, máximo 30 (`banfield.invitaciones.vigencia-por-defecto` / `vigencia-maxima`; también por variable
  de entorno con el nombre del *relaxed binding*, por ejemplo `BANFIELD_INVITACIONES_VIGENCIA_MAXIMA`).
- Estado derivado, no almacenado: `USADA` > `REVOCADA` > `EXPIRADA` > `PENDIENTE`. El ADMIN puede revocar una invitación pendiente
  o vencida; revocar una ya revocada es idempotente; una usada da `409 INVITACION_NO_REVOCABLE`.
- Una invitación desconocida, vencida, revocada, usada, con formato inválido o con escuela/familia inactivas produce siempre
  `400 INVITACION_NO_DISPONIBLE`, con el mismo cuerpo, tanto al validar como al registrar.
- Uso único y atómico: en una sola transacción se bloquea la fila de la invitación (`SELECT ... FOR UPDATE`), se inserta el usuario y
  luego un `UPDATE` condicional marca la invitación como usada y debe afectar exactamente una fila. Un email duplicado en la escuela
  responde `409` y revierte todo: la invitación sigue pendiente. La base lo respalda con un `CHECK` (`usado_en` y `usuario_id` van juntos).
- El rol `FAMILIA` lo fija el servidor; `familia_id` y `escuela_id` salen de la invitación. Campos `rol`, `escuelaId`, `familiaId` o
  `activo` enviados por el cliente se ignoran. El email sugerido en la invitación no se impone.
- El registro responde `201` **sin** iniciar sesión (sin cookie): la persona entra luego por `/api/auth/login`. No se verifica el correo
  en el MVP.
- Punto de extensión `VinculacionPorInvitacion` (sin efecto por defecto) para el vínculo con deportistas de RF-04; este cambio no
  escribe `familia_deportista` ni acepta `deportistaId`.
- Las migraciones `V1`–`V4` forman la secuencia vigente y no se editan una vez aplicadas; cualquier cambio posterior va en una migración nueva.
  Un test compara el SHA-256 de `V1` y `V2`. `V3__crear_usuario_mfa.sql` (secreto TOTP cifrado, sección 9) y
  `V4__restricciones_familia_deportista.sql` (restricciones de vínculo familia-deportista) son aditivas; `V4` quedó aplicada en Supabase el 2026-10-05.

## 8. Bootstrap del primer ADMIN

Ninguna ruta HTTP crea administradores. La primera cuenta se crea al arrancar con una variable de entorno explícita. El proceso es idempotente.

1. Definir en el entorno del backend (nunca en Git): `BOOTSTRAP_ADMIN_HABILITADO=true`, `BOOTSTRAP_ADMIN_EMAIL`,
   `BOOTSTRAP_ADMIN_NOMBRE`, `BOOTSTRAP_ADMIN_APELLIDO` y `BOOTSTRAP_ADMIN_PASSWORD` (cumple la política de la sección 6).
2. Arrancar la aplicación una vez. Si la configuración es inválida el arranque falla sin imprimir la contraseña.
3. Verificar el acceso en `/api/auth/admin/login`.
4. Volver a `BOOTSTRAP_ADMIN_HABILITADO=false` y **borrar** `BOOTSTRAP_ADMIN_PASSWORD` del entorno.

Comportamiento: si el email ya existe en la escuela no hace nada (no cambia la contraseña); si ya hay `max_administradores`
(2 en Banfield) administradores activos, no crea otro, avisa en el log y el arranque continúa. Registra el evento `ADMIN_BOOTSTRAP`.
Por defecto está desactivado y no corre en el perfil de pruebas. La cuenta se crea con `mfa_habilitado=false`: en su primer login
enrola el segundo factor (sección 9). Conviene hacerlo de inmediato (ver el riesgo de la ventana de enrolamiento en la sección 13).

## 9. Segundo factor (MFA TOTP) de ADMIN

Cumple RNF-03. Todo ADMIN necesita contraseña **y** un código TOTP de su aplicación autenticadora (Google Authenticator, Authy,
1Password, etc.). FAMILIA no usa MFA y su login no cambia. Decisión: TOTP ahora, solo ADMIN, sin códigos de respaldo.

### Implementación

- RFC 6238 solo con el JDK, sin librería nueva: HMAC-SHA1, 6 dígitos, paso de 30 s, Base32 de RFC 4648 propio. Se acepta el
  paso actual y uno de margen a cada lado (±1, es decir ±30 s de desfase de reloj).
- Anti-repetición: se guarda `ultimo_paso_usado` y un código de un paso menor o igual se rechaza. La actualización es un `UPDATE`
  condicional atómico: dos peticiones simultáneas con el mismo código dejan pasar solo a una.
- Comparación de tiempo constante; el formato del código es exactamente 6 dígitos ASCII (otro formato da `400 VALIDACION`).
- Un código incorrecto, vencido, repetido o bloqueado por intentos devuelve **siempre** `401 CODIGO_MFA_INVALIDO` con el mismo
  cuerpo. El motivo real (`CODIGO`, `REPETIDO`, `BLOQUEO`) solo queda en auditoría (`MFA_FALLO`).
- Limitador de intentos por usuario (en memoria, instancia propia, mismos parámetros `LOGIN_MAX_INTENTOS`, `LOGIN_VENTANA`, `LOGIN_BLOQUEO`;
  clave = id de usuario). El código se evalúa igual con el usuario bloqueado, de modo que el bloqueo no se distingue por la respuesta.
- Secreto en reposo: 20 bytes aleatorios cifrados con **AES-256-GCM** (nonce aleatorio de 12 bytes, AAD = id del usuario) en
  `gestion_patin.usuario_mfa.secreto_cifrado` (migración `V3`). La clave sale de `MFA_CLAVE_CIFRADO` (base64 de exactamente 32 bytes,
  sin valor por defecto; si falta o es inválida la aplicación no arranca, igual que `JWT_SECRET`). El secreto en claro, el código y la
  URI `otpauth` nunca se escriben en logs ni en auditoría; solo se devuelven una vez al enrolar (`Cache-Control: no-store`).
- `usuario.mfa_habilitado` (V1) pasa a `true` al confirmar y a `false` al reiniciar, en la misma transacción que la fila de `usuario_mfa`.

### Estados de sesión de un ADMIN

| Estado | Cómo se llega | Qué puede hacer |
|---|---|---|
| Sin sesión | — | login (`POST /api/auth/admin/login`) |
| **MFA pendiente** (`mfa=PENDIENTE`, vida `MFA_DURACION_PENDIENTE`, 5 min por defecto) | contraseña correcta | `GET /api/auth/me` (devuelve `mfaPendiente=true` y `mfaEnrolado`), `POST /api/auth/logout` y `POST /api/auth/admin/mfa/**`. Todo lo demás `403`; no tiene `ROLE_ADMIN` |
| **Sesión completa** (`mfa=COMPLETADA`, vida `JWT_DURACION`) | confirmar o verificar el código | `/api/admin/**` y el resto de rutas de ADMIN |

### Endpoints (todos `POST`, con CSRF)

| Ruta | Requiere | Efecto |
|---|---|---|
| `/api/auth/admin/mfa/enrolar` | token pendiente, MFA aún no confirmado | Genera el secreto, lo guarda cifrado sin confirmar y devuelve `{otpauthUri, secretoBase32}` una sola vez. Repetirlo antes de confirmar reemplaza el secreto sin confirmar. Si termina bien y el token no es ya una renovación, responde además con una **cookie `BP_SESION` renovada** (ver «Renovación del token pendiente»). Ya confirmado: `409 MFA_ESTADO_INVALIDO`, sin cookie |
| `/api/auth/admin/mfa/confirmar` `{codigo}` | token pendiente y enrolamiento sin confirmar | Verifica el primer código, activa el MFA y emite la **sesión completa** (cookie nueva) |
| `/api/auth/admin/mfa/verificar` `{codigo}` | token pendiente y MFA confirmado | Verifica el código y emite la **sesión completa** |
| `/api/admin/usuarios/{id}/mfa/reiniciar` | sesión completa de ADMIN | Reinicia el MFA de **otro** ADMIN de la misma escuela (`204`). Un `id` propio da `403 MFA_AUTOREINICIO_NO_PERMITIDO`; de otra escuela, de FAMILIA o inexistente, `404 USUARIO_NO_ENCONTRADO` |

Secuencia del frontend: `GET /api/auth/csrf` → `POST /api/auth/admin/login` → `GET /api/auth/csrf` (el login descarta el token CSRF anterior)
→ según `mfaEnrolado` de la respuesta: `POST .../mfa/enrolar` y `POST .../mfa/confirmar`, o `POST .../mfa/verificar` → `GET /api/auth/csrf`
otra vez (la sesión completa también rota el CSRF). El `secretoBase32` o la URI `otpauth` se muestran como QR y se descartan.

### Renovación del token pendiente al enrolar

Instalar y escanear la app autenticadora puede llevar más que `MFA_DURACION_PENDIENTE` (5 min por defecto), así que el token emitido en el login
podía vencer antes de `confirmar` (`401 NO_AUTENTICADO`, que ni llega a registrar `MFA_FALLO`). Para darle al enrolamiento su propia ventana:

- Un `POST /api/auth/admin/mfa/enrolar` **exitoso** responde con una `Set-Cookie: BP_SESION` nueva: mismo usuario y escuela, `mfa=PENDIENTE`,
  `mfa_renovado=true`, `iat` = ahora y `exp` = ahora + `MFA_DURACION_PENDIENTE` (mismos atributos de cookie de siempre, `Max-Age` = esa duración).
  La ventana por defecto del login (5 min) **no se ensanchó**; se agrega una segunda, que empieza al enrolar.
- El token renovado sigue siendo **solo pendiente**: autoridad `MFA_PENDIENTE`, sin `ROLE_ADMIN` (`/api/admin/**` da `403`); el validador sigue rechazando un
  token de ADMIN sin `mfa` válido. `confirmar` lo canjea por la sesión completa (`mfa=COMPLETADA`, sin `mfa_renovado`) igual que antes; `verificar` no cambia.
- La cookie se arma **después** de que el servicio vuelve (y con él se confirma la transacción). Con `409`, `401`, `403`, `4xx/5xx` o si falla la
  auditoría/base (rollback), la respuesta **no trae** `Set-Cookie`.
- **Tope: una sola renovación por inicio de sesión.** Un token que ya tiene `mfa_renovado=true` puede volver a llamar a `enrolar` (el re-enrolamiento sigue siendo
  idempotente y reemplaza el secreto sin confirmar) pero la respuesta **no extiende** la ventana: no hay `Set-Cookie`. Así un token pendiente robado no se
  puede mantener vivo repitiendo `enrolar`.
- **Vida pendiente máxima desde el login:** 2 × `MFA_DURACION_PENDIENTE` (10 min por defecto; el caso extremo es enrolar justo antes de vencer el token del login),
  más el margen de 60 s del validador JWT sobre el vencimiento de cada token (en la práctica hasta ~11 min). Pasado eso: `401 NO_AUTENTICADO`; el ADMIN vuelve a
  iniciar sesión y a enrolar (el nuevo `enrolar` reemplaza el secreto sin confirmar, así que hay que escanear de nuevo el QR nuevo).
- Sin estado en servidor ni migración: el tope viaja en el claim firmado `mfa_renovado`.
- Riesgo residual: durante esa ventana ampliada quien robe la cookie pendiente (HttpOnly, `Secure`) y conozca la contraseña ya la tenía; con ella solo podría enrolar su
  propio secreto **antes** de la confirmación legítima. Es el mismo riesgo del «Ventana de enrolamiento» (sección 13), acotado a ≤ 2 × TTL.

### Reinicio y recuperación (sin códigos de respaldo)

- **Un ADMIN pierde su dispositivo:** el otro ADMIN llama a `/api/admin/usuarios/{id}/mfa/reiniciar`. Se borra la fila de `usuario_mfa`,
  `mfa_habilitado=false` y se levanta el bloqueo por intentos; en su próximo login el ADMIN vuelve a enrolar. Queda el evento `MFA_REINICIADO`
  con el actor. Un ADMIN **no puede** reiniciar su propio MFA: con una sesión robada permitiría saltarse el segundo factor.
  El reinicio no cierra las sesiones ya emitidas del afectado (su JWT sigue válido hasta vencer, hasta 8 h).
- **Se pierden los dispositivos de todos los ADMIN (o hay un único ADMIN):** intervención manual en la base por quien tenga acceso a ella
  (SQL de Supabase o `psql`), **sin ningún secreto ni código**; reemplazar `<UUID_DEL_ADMIN>` por el id del usuario:

  ```sql
  BEGIN;
  DELETE FROM gestion_patin.usuario_mfa WHERE usuario_id = '<UUID_DEL_ADMIN>';
  UPDATE gestion_patin.usuario SET mfa_habilitado = false WHERE id = '<UUID_DEL_ADMIN>';
  COMMIT;
  ```

  Es una operación fuera de banda y **no genera evento de auditoría**: debe dejarse constancia aparte. Después, el ADMIN inicia sesión y enrola de nuevo.
- **Se pierde o rota `MFA_CLAVE_CIFRADO`:** los secretos guardados dejan de descifrar (la verificación falla con error interno, nunca acepta un código).
  Hay que reiniciar el MFA de todos los ADMIN con el SQL anterior (sin el `WHERE`, para todos los de la escuela). No hay rotación de clave sin reenrolar.
- Un secreto copiado a la fila de otro usuario no sirve para saltarse el MFA: el id del usuario es el AAD del cifrado, así que no descifra.

### Gestión de cuentas familiares por ADMIN (U21-BIS C0)

- `GET /api/admin/familias/{familiaId}/cuentas` lista las cuentas FAMILIA de esa familia (nombre, apellido, correo, si está activa, último
  ingreso y alta; nunca contraseña, rol, datos de MFA ni de sesiones) e informa `gestionHabilitada`.
- `POST /api/admin/familias/{familiaId}/cuentas/{cuentaId}/desactivar` y `/reactivar` (CSRF): idempotentes, expresan el estado final y se
  aplican con un `UPDATE` condicional (dos ADMIN a la vez dejan un solo cambio auditado). Solo cuentas FAMILIA de una familia de la escuela
  del ADMIN; la familia y la cuenta se exigen juntas: una cuenta de otra familia o escuela, un ADMIN o un id inexistente dan el mismo
  `404 CUENTA_NO_ENCONTRADA` (familia ajena: `404 FAMILIA_NO_ENCONTRADA`).
- **Sesiones ya iniciadas:** desactivar las corta desde la siguiente solicitud y las revoca para siempre (`version_sesion`, V19); reactivar no
  las revive y exige un nuevo inicio de sesión. Cada persona de una familia tiene credenciales y versión propias: quitar el acceso a una no
  afecta a las demás. Repetir la acción no cambia la versión ni vuelve a auditar; si la auditoría falla, no se aplica ni la desactivación ni la
  revocación (misma transacción).
- **Baja de una familia o de una escuela (V20):** desactivar una familia o una escuela incrementa la `version_sesion` de **todas las cuentas
  de su alcance** (las de la familia; todas las de la escuela, ADMIN incluido) en la misma transacción que el cambio de estado, mediante triggers
  que se disparan solo en la transición activa → inactiva: repetir la baja, reactivar o editar otros campos no incrementan nada ni duplican la
  auditoría. Reactivar no revive ningún token anterior (hay que ingresar de nuevo). No tocan `usuario.activo`: una cuenta desactivada a mano
  sigue desactivada al reactivar su familia o escuela; ni afectan a otras familias, escuelas ni a los deportistas (un deportista compartido sigue
  activo y el vínculo de la otra familia, intacto). Bloqueos: la baja de una familia toma primero las cuentas en orden de id y después la
  familia (el mismo orden de la carga documental: escuela → cuenta → familia); el login toma escuela (`FOR SHARE`), cuenta (`FOR NO KEY UPDATE`) y
  familia (`FOR SHARE`) y rechaza si alguna dejó de estar activa, de modo que una cuenta creada mientras corre la baja no puede emitir una sesión
  que sobreviva. La baja directa por SQL de una familia (sin pasar por el servicio) toma familia → cuentas: es válida pero puede cruzarse con una
  carga en curso (deadlock detectado por PostgreSQL, una de las dos reintenta). El runtime no puede dar de baja una escuela (solo
  `UPDATE(actualizado_en)`): es una operación de mantenimiento con el rol propietario.
- **Carga documental en curso:** cada paso (reserva, inicio, publicación) exige la versión del token de esa solicitud bajo el mismo
  `FOR SHARE` de la cuenta: una carga iniciada antes de quitar el acceso no publica aunque la cuenta se reactive mientras transfiere
  (el archivo sigue el camino de limpieza/reconciliación de siempre). Los pasos son transacciones cortas; la transferencia a Storage no
  retiene bloqueos.
- **Login concurrente con la desactivación:** el login lee la `version_sesion` de la cuenta activa con su fila tomada (`FOR NO KEY UPDATE`, el mismo bloqueo que su
  escritura del último acceso: dos logins simultáneos se serializan sin deadlock) hasta el commit: si la desactivación llegó antes, el login se rechaza como cuenta inactiva; si llega después, espera al login y su incremento
  revoca el token recién emitido. Además la entidad `Usuario` ya no escribe `activo` (`updatable = false`): guardar el último acceso no
  puede deshacer una desactivación (antes, Hibernate reescribía la columna completa).
- Las escrituras están detrás de `CUENTAS_GESTION_HABILITADA` (`false` por defecto → `503 GESTION_CUENTAS_DESHABILITADA`).
- `GET /api/admin/invitaciones?familiaId=…` filtra las invitaciones de una familia de la escuela (una familia ajena da una página vacía).
- La pertenencia de una cuenta (familia, escuela, rol) no cambia (V18): no existe reasignación entre familias.

### Perfil propio y vínculo cuenta ↔ tutor (U21-BIS C1)

- `GET /api/familia/mi-perfil` devuelve `{habilitado, perfil, personasSinCuenta}`; `POST` (crea), `PUT` (edita con `versionEsperada`) y
  `POST /api/familia/mi-perfil/reclamar-tutor` («soy esta persona») escriben. Escuela, familia y cuenta salen del token; el cuerpo es cerrado
  (cualquier otra propiedad: `400`). El DNI solo sale enmascarado; las respuestas llevan `Cache-Control: no-store`.
- **Declarar no autoriza:** ningún camino toca `familia_deportista`, roles ni responsabilidades. El acceso sigue siendo por familia. El reclamo es
  una **declaración**, no acredita identidad ni representación legal, y no cambia los datos del tutor.
- **Identidad vs contacto:** nombre, apellido y DNI son identidad; teléfono, correo y parentesco, contacto. Mientras el tutor no esté `VERIFICADO` la
  persona corrige todo; con identidad `VERIFICADA` el cambio de identidad se rechaza (`409 IDENTIDAD_VERIFICADA`) y queda reservado a la solicitud
  de corrección de un corte posterior.
- **Concurrencia:** la edición exige la revisión vista (`409 EDICION_DESACTUALIZADA`); el reclamo es un `UPDATE` condicional (tutor de MI familia,
  activo, sin cuenta, misma revisión): uno gana y los demás reciben el mismo `409 PERSONA_NO_DISPONIBLE` que un tutor ajeno, inexistente, inactivo
  o ya reclamado (sin oráculo). Una cuenta tiene a lo sumo un perfil (índice único): no hace falta ningún tope.
- **La base impone la coherencia (V21):** `usuario_id` nulo ⇔ `vinculo_cuenta` nulo; la cuenta es de la misma familia que el tutor (FK compuesta).
- **Invitación a un tutor concreto:** `POST /api/admin/invitaciones` acepta `tutorId` (solo con `familiaId`): el tutor debe ser de esa familia, estar
  activo y sin cuenta (`409 TUTOR_NO_DISPONIBLE` sin distinguir el motivo). Al registrarse, la cuenta nace vinculada y `VERIFICADA` (declarado por
  ADMIN); si otra persona lo reclamó mientras tanto, el registro sigue sin vínculo (`tutorVinculado:false` en la auditoría).
- **Asociar la cuenta no es verificar la identidad.** `tutor.verificacion` (los DATOS) y `tutor.vinculo_cuenta` (la CUENTA) son independientes:
  reclamar «soy yo» deja la cuenta `DECLARADO` («sin confirmar») aunque los datos del tutor estén `VERIFICADO`, y la invitación dirigida de ADMIN
  deja la cuenta `VERIFICADO` sin tocar nunca `tutor.verificacion`. El perfil informa `cuentaConfirmada` para que la pantalla no diga «el club
  confirmó que sos vos» cuando solo hubo un reclamo. Quien reclama a un tutor antes de que se acepte una invitación dirigida a él conserva su
  vínculo `DECLARADO` y no gana permisos ni confirmación; la invitación se registra igual **sin asociación** y el listado de invitaciones de ADMIN
  lo muestra (`asociacionDePersona`: `PENDIENTE`, `ASOCIADA` o `NO_ASOCIADA`, además de `tutorId` y de la auditoría `tutorVinculado:false`).
- **Identidad cargada por el club:** un tutor con datos `VERIFICADO` no cambia su nombre, apellido ni DNI desde el portal, tampoco después de
  reclamarlo. Cambiar la identidad de un perfil todavía no verificado no cambia el estado de sus documentos (desde C5-5 avanza la versión
  de sus copias vigentes del DNI) y queda auditado con los **nombres** de los campos de identidad cambiados, de modo que ADMIN puede revisarlo.
  Desde C2 la identidad con un DNI vigente `APROBADO` también queda respaldada (ver la sección siguiente): la limitación de C1 («si una identidad
  cambia después de aprobar un DNI, el documento sigue aprobado») ya no puede producirse desde el portal.
- Bandera `AUTOSERVICIO_PERFIL_HABILITADO` (`false` por defecto): apagada, se puede consultar y las escrituras responden `503
  AUTOSERVICIO_PERFIL_DESHABILITADO`. Auditoría: `PERFIL_DECLARADO`, `PERFIL_ACTUALIZADO`, `TUTOR_RECLAMADO` (ids y nombres de campo, nunca valores).

### Otros adultos de la familia y verificación administrativa (U21-BIS C2)

- **Rutas:** `GET/POST /api/familia/tutores` y `PUT /api/familia/tutores/{id}` (FAMILIA); `GET /api/admin/tutores/por-verificar`,
  `POST /api/admin/tutores/{id}/verificacion` y `POST /api/admin/tutores/verificacion-lote` (ADMIN con MFA). Escuela, familia y cuenta salen del
  token; cuerpos cerrados (`400` sin eco); respuestas familiares `no-store`; la familia nunca recibe el DNI completo.
- **Declarar no autoriza:** cargar o editar un adulto no crea cuentas, vínculos (`familia_deportista`), responsabilidades (`tutor_deportista`) ni
  roles. Verificar tampoco: es una marca sobre los datos.
- **Tres planos separados:** identidad **declarada** (`tutor.verificacion = DECLARADO`, lo cargó la familia), identidad **verificada**
  (`VERIFICADO`, solo ADMIN, con la revisión que vio) y **asociación con una cuenta** (`usuario_id` + `vinculo_cuenta`, C1). Ninguno implica a otro.
- **Alcance y privacidad:** solo adultos ACTIVOS de la propia familia; otro id (otra familia o escuela, inactivo, inexistente) es el mismo
  `404 TUTOR_NO_ENCONTRADO`. Los duplicados se buscan **solo en la propia familia** (mismo DNI, o mismo nombre y apellido cuando falta un DNI;
  el correo no cuenta porque una familia suele compartirlo) y el `409 TUTOR_DUPLICADO` no dice cuál; nunca se consulta otra familia, así que
  no hay oráculo de DNI. Solo ADMIN ve en la bandeja cuántos adultos de **otras** familias tienen el mismo DNI.
- **Qué edita la familia:** adultos sin cuenta. Su propio perfil, desde «Mis datos» (`409 PERFIL_PROPIO` por esta ruta: así rigen la
  bandera y la auditoría de C1); un adulto con cuenta propia actualiza sus datos él mismo (`409 TUTOR_CON_CUENTA`). El contacto
  siempre, también el de un adulto verificado que cargó el club (diseño §4.3; queda auditado con los nombres de los campos): ningún
  flujo usa `tutor.email` para invitar, el correo de una invitación lo escribe ADMIN. La identidad solo si no está **respaldada**.
- **Salvaguarda de identidad:** la identidad está respaldada si el tutor está `VERIFICADO` **o** tiene un DNI (`DNI_TUTOR_FRENTE`/`DORSO`)
  vigente `APROBADO`. La familia no puede cambiarla por ningún camino (`409 IDENTIDAD_VERIFICADA` / `409 IDENTIDAD_CON_DNI_APROBADO`, también
  en «Mis datos» de C1); la corrección pasa por el club. Los documentos vigentes del tutor se leen `FOR SHARE`, de modo que una aprobación
  concurrente se serializa con la edición (probado con `pg_blocking_pids`). El historial documental no se modifica. **Aprobar la imagen de un
  DNI no verifica la identidad de su titular:** para U22, «identidad verificada» es exclusivamente `tutor.verificacion = VERIFICADO`.
- **Carga documental de adultos declarados:** sigue las reglas vigentes (U19): la familia gestiona los DNI de los tutores activos de su familia,
  declarados incluidos; cargarlos no los verifica.
- **Tope (provisorio):** `AUTOSERVICIO_TOPE_TUTORES_POR_FAMILIA` = 10 adultos ACTIVOS con origen FAMILIA por familia, contando el perfil propio
  de C1 (ningún camino de escritura familiar lo elude). Es transaccional: las altas de una familia se serializan con un bloqueo consultivo
  (`pg_advisory_xact_lock`) tomado después de la familia `FOR SHARE`, que no bloquea logins ni cargas documentales. No limita la composición
  familiar: los adultos que carga el club no cuentan, y ADMIN puede dar de baja los que sobran. **El valor debe validarse con el club antes de
  producción.** Los topes de solicitudes de deportistas se definen en C3.
- **Concurrencia:** orden de bloqueos familia `FOR SHARE` → bloqueo consultivo (solo altas y ediciones familiares) → tutor `FOR NO KEY UPDATE`
  → documentos `FOR SHARE`, el mismo orden tutor → documento que la carga documental; la verificación de ADMIN no toma el bloqueo consultivo.
  Edición con `versionEsperada` (`409 EDICION_DESACTUALIZADA`); alta repetible con `Idempotency-Key` (misma clave y datos: el original; otros
  datos: `409 IDEMPOTENCY_KEY_REUTILIZADA`).
- **Verificación:** `VERIFICAR` u `OBSERVAR` (motivo obligatorio, ≤ 500, visible para la familia) con la revisión vista; pedir el estado que ya
  tiene no cambia nada (doble clic). Solo se observa lo `DECLARADO` u `OBSERVADO`: una identidad verificada no se reabre a la familia
  (`409 ESTADO_INCOMPATIBLE`; la corrige ADMIN en la ficha). Un `OBSERVADO` corregido por la familia vuelve a `DECLARADO` y a la bandeja.
  Un bloqueo vencido responde `409 CONFLICTO_CONCURRENCIA`. **Lote:** solo `VERIFICAR` y solo desde `DECLARADO`, hasta 50 tutores
  distintos, cada uno en su propia transacción con su revisión y su resultado (`VERIFICADO`, `YA_VERIFICADO`, `EDICION_DESACTUALIZADA`,
  `TUTOR_NO_ENCONTRADO`, `ESTADO_INCOMPATIBLE`, `FAMILIA_INACTIVA`, `OCUPADO`, `ERROR` ante una falla inesperada de ese tutor, que si ocurrió al confirmar deja un resultado incierto: reintentar es seguro); el lote
  dura a lo sumo unos 15 s más una espera de bloqueo, y los tutores no alcanzados vuelven `NO_PROCESADO` para reintentarlos.
- **Auditoría:** `TUTOR_DECLARADO`, `TUTOR_ACTUALIZADO_POR_FAMILIA` (nombres de campos), `TUTOR_VERIFICADO` y `TUTOR_OBSERVADO` (familia,
  estado anterior, `lote`); nunca valores personales ni el motivo.
- **V22 (aditiva):** `verificado_por`/`verificado_en`, `motivo_observacion`, `idempotencia`/`huella_alta`, con CHECK que atan cada estado a
  sus columnas e índice único de la clave por cuenta. Sin concesiones nuevas (permisos por tabla).
- Bandera `AUTOSERVICIO_TUTORES_HABILITADO` (`false` por defecto): apagada, la familia consulta y las escrituras responden
  `503 AUTOSERVICIO_TUTORES_DESHABILITADO`. La bandeja de ADMIN no depende de la bandera (no es superficie familiar).

### U21-BIS C5-1: contacto y domicilio de un deportista propio

- **Alcance:** teléfono, domicilio, complemento, localidad, partido y código postal. Ni identidad, ni `emailFederativo` (excluido
  hasta confirmar su finalidad con el club), ni estado, vínculos o temporadas.
- **Exclusividad:** la familia edita directo solo si el deportista está activo y ninguna otra familia tiene un vínculo `ACTIVO`.
  En cualquier otro caso responde `409 CONTACTO_REQUIERE_SOLICITUD` con un único texto neutro. **Riesgo residual aceptado:**
  `editable=false` en un deportista activo permite inferir que el cambio pasa por el club; no revela quién ni por qué.
- **Concurrencia:** la escritura toma el mismo bloqueo explícito de la fila del deportista que toda operación de vínculos y decide
  pertenencia, exclusividad y revisión después de obtenerlo, con espera acotada. La serialización depende de ese bloqueo compartido
  (`FOR NO KEY UPDATE`, que la clave foránea de un vínculo nuevo no espera por sí sola): toda escritura futura de vínculos debe
  tomarlo. Una cuenta sin vínculo se rechaza antes de bloquear. Una edición familiar avanza `version`, así que un formulario ADMIN
  viejo recibe `409`.
- **Auditoría:** `DEPORTISTA_CONTACTO_ACTUALIZADO_POR_FAMILIA` con `familiaId` y nombres de campos; nunca valores.
- **Sin migración ni concesiones nuevas.** Bandera `AUTOSERVICIO_CONTACTO_HABILITADO` (`false` por defecto): apagada, la familia
  consulta y la escritura responde `503 AUTOSERVICIO_CONTACTO_DESHABILITADO`.

### U21-BIS C5-2: solicitudes familiares de corrección

- **Alcance:** pedir la corrección de identidad (nombre, apellido, DNI, CUIL, fecha de nacimiento) o de contacto y domicilio de un
  deportista con vínculo `ACTIVO` propio. No modifica al deportista; solo la aprobación de ADMIN (C5-3) lo hace.
- **Sin oráculo:** crear o corregir solo comprueba el vínculo propio. No compara con el deportista ni busca DNI, CUIL o solicitudes de
  otras familias: respuesta, estado y sentencias son iguales exista o no la coincidencia.
- **Lecturas:** el detalle propio enmascara el DNI y no devuelve el CUIL. Sin vínculo `ACTIVO` no entrega nada del deportista, tampoco
  lo propuesto ni el detalle del motivo.
- **Escrituras:** solo por las funciones `SECURITY DEFINER` de V26, serializadas sobre la fila de la familia con espera acotada;
  aplicar `backend/ops/postgresql/autorizar-runtime-c5.sql`. El rol de runtime no escribe las tablas.
- **Auditoría:** `SOLICITUD_CORRECCION_CREADA`, `_CORREGIDA` y `_CANCELADA`, sin valores, huellas ni claves.
- Bandera `AUTOSERVICIO_CORRECCIONES_HABILITADO` (`false` por defecto): apagada, todas las rutas responden
  `503 AUTOSERVICIO_CORRECCIONES_DESHABILITADO`.

### U21-BIS C5-3: resolución administrativa de correcciones

- **Alcance:** ADMIN con MFA, de la escuela de la sesión, lista, compara, aprueba, observa o rechaza. Las coincidencias de DNI o
  CUIL con otros deportistas existen solo en el detalle ADMIN. La bandera `AUTOSERVICIO_CORRECCIONES_HABILITADO` también cierra estas rutas.
- **Privilegio:** la única escritura es `c5_resolver_solicitud_admin` (`SECURITY DEFINER`, `search_path` fijo), ejecutable solo por
  `banfield_resolucion_admin` sobre la conexión dedicada; aplicar `backend/ops/postgresql/autorizar-runtime-c5-resolucion.sql`.
  El rol de runtime no puede ejecutarla y la función vuelve a exigir un ADMIN activo de la escuela.
- **Atomicidad:** versiones esperadas de la solicitud y de la ficha, bloqueos acotados (familia primero) y ficha, documentos,
  solicitud y auditoría en una sola transacción.
- **DNI:** un cambio efectivo de identidad devuelve a `CARGADO` el DNI aprobado del deportista.
- **Auditoría:** `SOLICITUD_CORRECCION_APROBADA`, `_OBSERVADA`, `_RECHAZADA` y `DOCUMENTO_DNI_DEVUELTO_A_REVISION` (conserva quién
  y cuándo había aprobado). Nombres de campos, nunca valores; tampoco se repiten en errores ni en registros.

### U21-BIS C5-4: corrección de identidad de adultos verificados (pedido de la familia)

- **Alcance:** pedir la corrección de nombre, apellido o DNI de un adulto activo y `VERIFICADO` de la propia familia. Un adulto con
  cuenta propia solo desde esa cuenta. Cualquier otro caso es el mismo `404`. No modifica al adulto ni concede accesos.
- **Sin oráculo:** crear o corregir solo comprueba que el adulto sea elegible; no compara sus datos ni busca duplicados.
- **Lecturas:** DNI enmascarado. Si el adulto deja de ser elegible para la cuenta que lee, no se entrega nada suyo.
- **Escrituras:** solo por las funciones `SECURITY DEFINER` de V28; aplicar `backend/ops/postgresql/autorizar-runtime-c5-adultos.sql`.
  El rol de runtime no escribe las tablas.
- Auditoría y bandera como en C5-2.

### U21-BIS C5-4: resolución administrativa de correcciones de adultos

- **Alcance:** ADMIN con MFA, de la escuela de la sesión. Las coincidencias con otros adultos existen solo en su detalle.
- **Privilegio:** la única escritura es `c5_resolver_solicitud_adulto_admin` (V29, `SECURITY DEFINER`, `search_path` fijo), ejecutable
  solo por `banfield_resolucion_admin`; aplicar `backend/ops/postgresql/autorizar-runtime-c5-adultos-resolucion.sql`.
- **Condiciones al aprobar:** familia activa, adulto activo y `VERIFICADO`, la misma condición de cuenta del pedido y sin otro
  adulto igual en la familia. Bloqueos en el orden de las escrituras de adultos (familia, consultivo, tutor, documentos).
- **Efectos:** nombre, apellido y DNI propuestos; el adulto sigue `VERIFICADO` por quien aprobó; el DNI aprobado vuelve a
  revisión. No concede ni cambia cuentas, vínculos ni vigencias.
- **Auditoría:** las acciones de C5-3, con `tutorId` y nombres de campos; nunca valores.

### U21-BIS C5-5: integridad documental ante cambios de identidad

- **Identidad:** del deportista, nombre, apellido, DNI, CUIL y fecha de nacimiento; del adulto, nombre, apellido y DNI. Contacto,
  parentesco y verificación no cuentan.
- **Versiones (V30):** ante un cambio efectivo, por cualquier camino (solicitud aprobada, edición ADMIN o edición familiar), avanza la
  versión de toda copia vigente del DNI de esa persona, también las pendientes: una revisión con la versión anterior responde
  `409 EDICION_DESACTUALIZADA`.
- **DNI aprobado:** la edición ADMIN directa aplica la misma política que las solicitudes (vuelve a `CARGADO`, auditoría
  `DOCUMENTO_DNI_DEVUELTO_A_REVISION` con quién y cuándo había aprobado, sin valores). La verificación del adulto no cambia.
- **Sin cambios:** apto físico, otros documentos, versiones no vigentes, archivos e historial; no se crean documentos.
- **Concurrencia:** el cambio bloquea la persona y después sus documentos (el orden de cargas y resoluciones). Una revisión
  simultánea pierde con `409` o su aprobación vuelve a revisión; una espera vencida responde `409 CONFLICTO_CONCURRENCIA` sin escribir.
- **Sin concesiones nuevas:** el runtime ya actualiza `documento`.

## 10. Auditoría

Tabla `auditoria` (escritura por `JdbcClient`). Eventos: `LOGIN_EXITOSO`, `LOGIN_FALLIDO`, `LOGOUT`, `ADMIN_BOOTSTRAP`,
`FAMILIA_CREADA`, `INVITACION_CREADA`, `INVITACION_REVOCADA`, `REGISTRO_POR_INVITACION`, `REGISTRO_FALLIDO` y los de MFA:
`MFA_ENROLADO`, `MFA_CONFIRMADO`, `MFA_VERIFICADO`, `MFA_FALLO` (con `etapa` y `motivo`, nunca el código) y `MFA_REINICIADO` (actor = el ADMIN que reinicia,
recurso = el ADMIN afectado). `USUARIO_DESACTIVADO` y `USUARIO_REACTIVADO` (actor = ADMIN, recurso = la cuenta, detalle = solo la familia). Un `LOGIN_EXITOSO` de ADMIN solo prueba la contraseña: la sesión completa queda marcada por `MFA_CONFIRMADO` o `MFA_VERIFICADO`.

- Los eventos de éxito comparten la transacción del cambio de negocio; los de fallo usan una transacción propia y su error
  de escritura se ignora, de modo que una falla de auditoría no cambia la respuesta genérica.
- `LOGOUT` es de mejor esfuerzo: si la auditoría falla, el cierre de sesión igualmente expira la cookie.
- El detalle nunca incluye contraseñas, tokens ni hashes (las claves con esas palabras se descartan). Los emails de intentos
  fallidos se guardan enmascarados; para cuentas desconocidas `usuario_id` queda nulo.

### 10.x Listas de buena fe (F7)

- Los archivos APM y Nacional llevan el DNI completo de menores: solo ADMIN de la escuela los genera o descarga, con CSRF en el borrador, la confirmación y también en la descarga por GET; respuestas `no-store` y nombres sin datos personales.
- Auditoría: `LISTA_GENERADA`, `LISTA_VERSION_CONFIRMADA`, `LISTA_VERSION_DESCARGADA` y `LISTA_CATEGORIA_AJUSTADA`, sin datos de participantes.
- Las versiones definitivas quedan en el almacenamiento privado sin borrado desde la aplicación; la base rechaza modificarlas. El plazo de retención de esos archivos no está definido.

### 10.y Consulta y conservación de la auditoría (F9)

- `GET /api/admin/auditoria` (paginada; filtros por fecha, acción, recurso y usuario) y `/filtros`: solo ADMIN de su escuela, con MFA.
- No se exponen IP, navegador ni `detalle`. El rol runtime tampoco puede leerlos: `autorizar-runtime-f9.sql` concede `SELECT` por columnas.
- Cada consulta de eventos se registra como `AUDITORIA_CONSULTADA`, con los filtros usados y nunca con los resultados.
- **Conservación:** los eventos no se borran automáticamente y el runtime no tiene `UPDATE` ni `DELETE`, así que se cumple el mínimo de 12 meses de RNF-05. La política definitiva de retención y depuración se resuelve en la Fase 10.
- **Para habilitar:** ejecutar `autorizar-runtime-f9.sql` como `banfield_schema_owner` después de `autorizar-runtime-f7.sql`.

## 11. Variables de entorno

Los valores reales van solo en `backend/.env` (ignorado por Git) o en los secretos de la infraestructura. `backend/.env.example`
contiene únicamente valores ficticios.

| Variable | Obligatoria | Descripción |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | sí | Conexión a PostgreSQL (Supabase, pooler de sesión) |
| `JWT_SECRET` | sí, sin valor por defecto | Base64 de al menos 32 bytes (`openssl rand -base64 48`). Si falta, está en blanco, no es base64 o es corta, la aplicación no arranca |
| `JWT_DURACION` | no | Duración ISO-8601 de la sesión, `PT8H` por defecto |
| `MFA_CLAVE_CIFRADO` | sí, sin valor por defecto | Base64 de **exactamente 32 bytes** (`openssl rand -base64 32`): clave AES-256 que cifra el secreto TOTP. Si falta, está en blanco, no es base64 o no mide 32 bytes, la aplicación no arranca. Se guarda como secreto de infraestructura, separada de la base de datos |
| `MFA_DURACION_PENDIENTE` | no | Vida del token de un ADMIN con MFA pendiente, `PT5M` por defecto (entre `PT1M` y `PT15M`) |
| `AUTH_COOKIE_NOMBRE` | no | Nombre de la cookie de sesión, `BP_SESION` |
| `AUTH_COOKIE_SECURE` | no | `true` por defecto; `false` solo para desarrollo local sin HTTPS |
| `AUTH_COOKIE_SAME_SITE` | no | `Lax` (defecto), `Strict` o `None` (exige `Secure`) |
| `CORS_ORIGENES_PERMITIDOS` | no | Lista de orígenes separados por coma; vacío = CORS desactivado |
| `FRONTEND_URL_BASE` | **sí en `prod`** (https); no en otros perfiles | Base para generar `enlaceRegistro` (`{base}/registro/invitacion#{token}`, sección 7). Vacía fuera de `prod` = sin enlace |
| `ESCUELA_SLUG` | no | Escuela de esta instalación, `banfield-patin-san-pedro` |
| `LOGIN_MAX_INTENTOS`, `LOGIN_VENTANA`, `LOGIN_BLOQUEO` | no | Limitador de intentos: 5, `PT15M`, `PT15M` |
| `AUTOSERVICIO_PERFIL_HABILITADO` | no | `false` por defecto: la familia declara su perfil de tutor y reclama a una persona de su familia (U21-BIS C1) |
| `AUTOSERVICIO_CONTACTO_HABILITADO` | no | `false` por defecto: la familia edita el contacto y domicilio de los deportistas que son solo suyos (U21-BIS C5-1) |
| `AUTOSERVICIO_CORRECCIONES_HABILITADO` | no | `false` por defecto: la familia pide correcciones de identidad o contacto y ADMIN las resuelve (U21-BIS C5-2 y C5-3) |
| `AUTOSERVICIO_TOPE_CORRECCIONES_ABIERTAS`, `AUTOSERVICIO_CORRECCIONES_TOPE_CLAVES`, `AUTOSERVICIO_CORRECCIONES_PROTECCION_IDEMPOTENTE_DIAS` | no | 5 abiertas, 100 claves protegidas y 30 días por familia. Validar con el club antes de producción |
| `AUTOSERVICIO_TUTORES_HABILITADO` | no | `false` por defecto: la familia carga y edita a otros adultos de su familia (U21-BIS C2) |
| `AUTOSERVICIO_TOPE_TUTORES_POR_FAMILIA` | no | `10` (entre 1 y 100): adultos activos que una familia puede cargar sola, perfil propio incluido. Provisorio: validar con el club antes de producción |
| `EMPADRONAMIENTO_HABILITADO` | no | `false` por defecto: escrituras de empadronamiento, licencias, pagos, transferencias y envíos (U22) |
| `COMPETENCIAS_HABILITADAS` | no | `false` por defecto: las escrituras de competencias responden `503 COMPETENCIAS_DESHABILITADAS` (F6) |
| `LISTA_PLANTILLAS_HABILITADAS` | no | `false` por defecto: toda la API de plantillas, también las lecturas, responde `503 PLANTILLAS_DESHABILITADAS` (U10-BIS) |
| `FEDERACION_CORREO_INSTITUCIONAL`, `FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID`, `FEDERACION_FORMULARIO_APTO_ID` | no | Vacías por defecto (U22). El resto de las variables de U22 y el orden de despliegue: `docs/U22-EMPADRONAMIENTO.md`, §13 |
| `CUENTAS_GESTION_HABILITADA` | no | `false` por defecto: desactivar/reactivar cuentas familiares desde el panel ADMIN (U21-BIS C0) |
| `BOOTSTRAP_ADMIN_HABILITADO`, `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_NOMBRE`, `BOOTSTRAP_ADMIN_APELLIDO`, `BOOTSTRAP_ADMIN_PASSWORD` | no | Bootstrap del primer ADMIN (sección 8); desactivado por defecto |

## 12. Pruebas y convención de pruebas con base de datos

Solo datos sintéticos, también en evidencias y demostraciones: ver «Datos personales reales» en `AGENTS.md`.

- `./mvnw clean verify` (desde `backend/`) no necesita base de datos ni Docker: no abre `DataSource`, no ejecuta Flyway y no usa
  `@SpringBootTest`. Incluye pruebas unitarias y *slices* `@WebMvcTest` con servicios simulados, entre ellas las matrices 401/403,
  CSRF, atributos de cookie y rol forzado.
- Las pruebas que necesitan PostgreSQL real usan **Testcontainers** (contenedor `postgres:17-alpine` local y descartable, requiere
  Docker). Llevan la etiqueta JUnit `@Tag("db")` (a través de la anotación `@PruebaDb`), el `pom.xml` las excluye por defecto
  (`excludedGroups=db`) y solo corren con el perfil Maven `db-tests`:

  ```bash
  ./mvnw verify -Pdb-tests      # levanta el contenedor, aplica Flyway V1–V4 y lo elimina al terminar
  ```

  No se necesita configurar variables de entorno ni crear ninguna base: el contenedor es único por ejecución y lo comparten todas
  las pruebas `db`.
- Salvaguardas: aunque la base es un contenedor, las pruebas `db` rechazan cualquier host que no sea `localhost`, `127.0.0.1` o
  `::1` (por ejemplo, un `DOCKER_HOST` remoto) y cualquier base cuyo nombre no contenga `test`. **Nunca** se ejecutan contra
  Supabase ni contra una base compartida. Cubren: Flyway V1–V4, `ddl-auto=validate` de las entidades, restricciones de V2, V3 y V4,
  consultas JPQL, consumo atómico concurrente de invitaciones y el bootstrap del primer ADMIN (la auditoría exige que el usuario ya
  exista físicamente: `fk_auditoria_usuario_misma_escuela`, por eso el alta usa `saveAndFlush` antes de auditar),
  el repositorio y el servicio de MFA (upsert, `UPDATE` condicional concurrente, auditoría real) y el flujo completo de ADMIN (login pendiente → enrolar →
  confirmar con un código calculado por la prueba → sesión completa → `/me` → reinicio por otro ADMIN) con la aplicación entera (`@SpringBootTest` etiquetado `db`), y el flujo de FAMILIA por HTTP real (invitación → registro sin sesión → login → `/me`, invitación de un solo uso y sin token en la auditoría).
  La revalidación central de la sesión (sección 2) tiene su tabla de verdad contra la base (`SesionVigenteJdbcDbTest`) y su prueba por HTTP con la
  cadena de seguridad completa y cookies emitidas por el `ServicioTokens` real (`SesionVigenteHttpDbTest`: desactivar y reactivar usuario, escuela y
  familia entre dos solicitudes con el mismo token, MFA pendiente, base caída simulada en el `DataSource` y conteo de exactamente una sentencia por solicitud).
  Los `@WebMvcTest` que importan `SeguridadConfig` usan el sustituto `SesionVigenteDePrueba` (vigente por defecto, conmutable por prueba).
- Un test sin base de datos verifica que el pom excluye el grupo `db` por defecto y que toda prueba que abre un contexto con
  base de datos esté etiquetada.

## 13. Riesgos aceptados y requisitos pendientes

- **MFA de ADMIN (RNF-03) implementado con TOTP (sección 9).** Riesgos residuales aceptados:
  - **Ventana de enrolamiento:** una cuenta ADMIN nueva (por ejemplo la del bootstrap) no tiene segundo factor hasta que alguien confirma el primero; quien
    conozca su contraseña en ese intervalo puede enrolar **su** dispositivo. Mitigación operativa: el responsable enrola inmediatamente después del bootstrap.
    Una vez confirmado, el enrolamiento solo se reemplaza con un reinicio hecho por otro ADMIN.
  - **Token pendiente renovado:** `enrolar` renueva una vez la cookie pendiente; la vida pendiente total desde el login es ≤ 2 × `MFA_DURACION_PENDIENTE` (más 60 s de margen JWT por token). Una cookie pendiente robada
    permite, en ese lapso y conociendo la contraseña, enrolar un secreto propio antes de la confirmación legítima (sección 9).
  - **Sin códigos de respaldo:** perder el dispositivo exige que el otro ADMIN reinicie el MFA o una intervención manual en la base (sección 9).
  - **Bloqueo dirigido:** quien conozca la contraseña de un ADMIN puede provocar el bloqueo de sus intentos de MFA (por usuario, no por IP) durante la ventana
    de bloqueo; es una denegación de servicio temporal, no un acceso.
  - **Reinicio y sesiones vigentes:** reiniciar el MFA de un ADMIN no invalida su JWT ya emitido (hasta `JWT_DURACION`). Para cortarlo ya, rotar `JWT_SECRET`.
  - **Límites en memoria:** el limitador de MFA es por instancia (sección 5), y el secreto TOTP es simétrico: quien lea la base **y** `MFA_CLAVE_CIFRADO` puede generar códigos.
  - **Reloj:** el servidor debe tener la hora sincronizada (NTP); el margen es ±30 s.
- **Apto físico (U21): datos médicos mínimos de menores.** Se guardan la fecha de emisión, el nombre y la matrícula del médico (nunca contenido clínico) y el archivo en Storage privado. Garantías: lectura/carga/descarga con el mismo alcance que el DNI (sin ampliar permisos), 404 uniforme, descarga auditada, corrección ADMIN auditada solo con nombres de campos, y sin valores en logs, errores, auditoría ni `toString`. Con dos familias vinculadas al mismo deportista, ambas ven el estado y la vigencia, pero los datos del apto solo los ve la familia que cargó esa versión (procedencia `cargado_por`). Riesgos aceptados: (1) la procedencia depende de que `usuario.familia_id` no cambie: desde **V18** lo impide la base (trigger `trg_usuario_pertenencia`: la familia, la escuela, el rol y el id de una cuenta no cambian; `USUARIO_PERTENENCIA_INMUTABLE`) y el autor de un documento tampoco (`trg_documento_procedencia`, `DOCUMENTO_PROCEDENCIA_INMUTABLE`), para cualquier rol que escriba, incluido el runtime; no existe ningún mecanismo de reasignación entre familias; (2) **no hay política de retención ni borrado** de documentación médica vencida: **condición pendiente antes del despliegue** (plazo, borrado en Storage y en BD, auditoría); (3) la carga sigue apagada por defecto en producción (`DOCUMENTOS_CARGA_HABILITADA`).
- **CERRADO: un usuario desactivado ya no conserva su JWT.** Antes un usuario desactivado seguía autenticado con su JWT hasta su vencimiento (hasta 8 h por
  defecto) en todo endpoint salvo `/api/auth/me`. Ahora cada solicitud autenticada revalida la sesión en la base (sección 2, «Revalidación de la sesión en
  cada solicitud»): desactivar al usuario, a su escuela o (FAMILIA) a su familia corta la sesión en la **siguiente** solicitud (`401` y cookie borrada), y
  reactivarlo la restablece sin nuevo login mientras el token no haya vencido. Si la base no responde, `503` y la cookie queda intacta. Costo aceptado: una
  consulta por clave primaria por solicitud autenticada y dependencia de la base en cada una, sin cache.
- **Rotar `JWT_SECRET` cierra todas las sesiones** (todos los JWT emitidos dejan de validar). Es el procedimiento de emergencia.
- El limitador de intentos es por instancia y en memoria (sección 5).
- La IP real depende de la configuración del proxy (sección 5).
- **V1 y V2 ya están aplicadas en la base compartida (Supabase) y son inmutables** (un test fija el SHA-256 de ambas); cualquier cambio de
  esquema va en una migración nueva. **V3 (`usuario_mfa`) es aditiva y debe revisarse y probarse (humo controlado) antes de aplicarse en Supabase:
  Flyway la aplica sola en el primer arranque con esta versión, y la aplicación exige `MFA_CLAVE_CIFRADO` para arrancar.**
- Aún no existe auditoría consultable por ADMIN ni retención definida (RNF-05); este documento solo cubre los eventos de acceso e invitaciones.

### U22-1: empadronamiento federativo

- **Alcance:** solo ADMIN con MFA, de la escuela de la sesión; deportista o temporada ajenos son `404`. FAMILIA no tiene rutas.
- **Privilegio:** aplicar `backend/ops/postgresql/autorizar-runtime-u22-1.sql` al desplegar V31. El runtime inserta solo las columnas de
  alta y actualiza solo `estado`, `observaciones`, `version` y `actualizado_por`; no tiene `DELETE` ni `TRUNCATE` y solo lee el historial,
  que escribe un trigger `SECURITY DEFINER` (`search_path` fijo) del propietario.
- **Integridad:** V31 valida transiciones, CAS de versión, actor ADMIN activo de la escuela e identidad inmutable; el historial y el
  trámite no se modifican ni se borran, tampoco como propietario. El login compartido del runtime no identifica al usuario HTTP: el
  servicio toma actor y escuela de la sesión.
- **Auditoría:** `EMPADRONAMIENTO_ABIERTO` y `EMPADRONAMIENTO_TRANSICIONADO` con ids, acción y estados; nunca la observación.
- Bandera `EMPADRONAMIENTO_HABILITADO` (`false` por defecto): las escrituras responden `503 EMPADRONAMIENTO_DESHABILITADO`.

### U22-3: licencias competitivas

- **Alcance:** solo ADMIN con MFA, de la escuela de la sesión; deportista, temporada o licencia ajenos son `404`. FAMILIA no tiene rutas.
- **Privilegio:** aplicar `backend/ops/postgresql/autorizar-runtime-u22-3.sql` al desplegar V32 (sin él falla también abrir el
  trámite). El runtime inserta solo `escuela_id`, `deportista_id`, `temporada_id`, `tipo`, `situacion`, `reemplaza_a` y
  `actualizado_por`, y actualiza solo `estado`, `situacion`, `observaciones`, `version` y `actualizado_por`; sin `DELETE` ni
  `TRUNCATE`; el historial lo escribe un trigger `SECURITY DEFINER` (`search_path` fijo) del propietario.
- **Integridad:** V32 garantiza una sola licencia vigente (índice único parcial), altas solo Federativa o Nacional, cambio solo de
  Federativa vigente a Nacional, sin sustitución antes de que la nueva esté aprobada y sin reemplazo a medias (trigger diferido),
  identidad inmutable, CAS y actor ADMIN activo de la escuela. Licencias e historial no se borran, tampoco como propietario.
- **Cancelación (U22-3b, V33):** una solicitud de cambio pendiente y sin pago se cancela con motivo y confirmación explícita; V33
  solo admite `PENDIENTE_REEMPLAZO` en estado `PENDIENTE` → `CANCELADA` (terminal, con motivo por CHECK). Sin concesiones nuevas.
- **Aranceles y pagos (U22-7a, V34):** solo ADMIN configura aranceles y registra pagos (`ops/postgresql/autorizar-runtime-u22-7a.sql`,
  aplicar al desplegar V34). La base congela el importe de cada licencia desde su arancel (el runtime no lo escribe), admite un
  único pago por licencia por ese importe, con fecha no futura y un comprobante `COMPROBANTE_PAGO_LICENCIA` vigente del mismo
  deportista que no respalda otro pago, y bloquea la licencia al registrarlo: un pago y una cancelación simultáneos se serializan.
  Con pago no se cancela la solicitud de cambio y sin pago no se hace efectivo. Pagos y aranceles no se borran; los pagos no se
  modifican. La carga familiar no admite el tipo comprobante (lista cerrada en la carga). El comprobante lo carga solo ADMIN
  (V35, `POST /api/admin/deportistas/{id}/comprobantes-pago`): misma preautorización antes del cuerpo, CSRF, antivirus,
  almacenamiento privado e idempotencia que la carga familiar; ADMIN activo de la escuela con la versión de sesión vigente y
  deportista de la escuela; ADMIN solo puede cargar ese tipo. La familia no ve los comprobantes en su listado y la bandeja de
  revisión no los incluye. Un deportista inactivo no admite comprobantes nuevos. El registro del pago bloquea el comprobante
  (`FOR SHARE`, V36) hasta confirmar.
- **Auditoría:** `LICENCIA_REGISTRADA`, `LICENCIA_TRANSICIONADA`, `LICENCIA_CAMBIO_SOLICITADO`, `LICENCIA_CAMBIO_CANCELADO`, `LICENCIA_CAMBIO_EFECTIVIZADO`, `PAGO_LICENCIA_REGISTRADO` y `ARANCEL_LICENCIA_CONFIGURADO` con
  ids, tipo, acción y estados; nunca la observación. Misma bandera `EMPADRONAMIENTO_HABILITADO` (apagada).
- **Presentación del apto (U22-4, V38):** solo ADMIN abre y transiciona la presentación federativa en `apto_fisico`
  (`ops/postgresql/autorizar-runtime-u22-4.sql`, aplicar al desplegar V38): el runtime inserta y actualiza solo las columnas de la
  transición; la foto del apto, las fechas y el historial los escribe la base (historial con trigger `SECURITY DEFINER`, inmutable).
  La base exige actor ADMIN activo, CAS, transiciones válidas, deportista activo y trámite `EMPADRONADO`; desde marcar listo, además,
  apto vigente y aprobado del mismo deportista y temporada (el servicio ya lo exige al abrir); presentar exige el mismo documento
  preparado, en la misma versión. Nada se borra. La respuesta incluye los datos del
  médico (solo ADMIN, como los metadatos del apto); la auditoría no.
- **Transferencias a la federación (U22-7b, V39):** solo ADMIN registra y anula la marca de transferencia de una licencia pagada
  (`ops/postgresql/autorizar-runtime-u22-7b.sql`, aplicar al desplegar V39): el runtime inserta y anula solo las columnas de esas
  operaciones; el importe, las fechas de registro y anulación y las validaciones los fija la base (actor ADMIN activo, pago
  existente, fecha no futura ni anterior al pago, una vigente por licencia, anulación terminal con motivo y CAS). Nada se borra.
  Sin comprobantes ni integración con Drive. La auditoría no guarda la nota ni el motivo.

### U22-6: portal familiar de empadronamiento

Solo lectura. La familia ve el estado, los requisitos (código y estado) y sus licencias de un deportista con vínculo activo;
cualquier otra causa responde el mismo `404`. No viajan observaciones internas, comprobantes, identificadores ni DNI.

### U22-8: envío asistido a la federación

Solo ADMIN con MFA. El ADMIN revisa, habilita y pulsa «Enviar»; el sistema no envía. Un resultado sin confirmar queda
incierto y bloquea las transiciones manuales. La extensión solo recibe los datos de un envío habilitado, desde el origen del
panel, y no los conserva después de enviar. Aplicar `autorizar-runtime-u22-8.sql` al desplegar V40. Orden completo, variables y
limitaciones: `docs/U22-EMPADRONAMIENTO.md`, §13.

### F6: competencias

- **Alcance:** solo ADMIN con MFA (`/api/admin/competencias`), CSRF en las escrituras; la escuela y el actor salen de la sesión.
  Una competencia o temporada de otra escuela responde el mismo `404` que una inexistente.
- Bandera `COMPETENCIAS_HABILITADAS` (`false` por defecto): las escrituras responden `503 COMPETENCIAS_DESHABILITADAS`.
- **Privilegio:** aplicar `backend/ops/postgresql/autorizar-runtime-f6.sql` al desplegar V41. El runtime escribe solo las
  columnas necesarias de `competencia` e `inscripcion_competencia`, sin `DELETE`; los historiales los escriben triggers y el
  runtime solo los lee.
- La auditoría guarda ids, tipo y estado; nunca textos libres.

### U10-BIS: plantillas de la lista de buena fe

- **Alcance:** solo ADMIN (`/api/admin/lista-buena-fe/plantillas`). La escuela y el actor salen de la sesión; una plantilla o
  temporada de otra escuela responde el mismo `404` que una inexistente.
- **Temporadas con plantillas:** `GET …/plantillas/disponibles` devuelve pares de temporada y tipo de la escuela de la sesión, sin
  nombres de archivo ni contenido, con la misma autorización y bandera que el listado y `Cache-Control: no-store`.
- **Bandera** `LISTA_PLANTILLAS_HABILITADAS` (`false` por defecto): apagada, la carga se rechaza sin leer el archivo. El backend descartable de los E2E la enciende (`E2E_PLANTILLAS`), salvo en el shard 3.
- **Carga:** cabecera CSRF, cuota de recepción, antivirus y validación estructural, en ese orden, antes de guardar. Si el
  antivirus no responde, no se acepta. El nombre del archivo no se usa, no se guarda ni se registra.
- **Datos personales:** un archivo con datos de personas se rechaza. Los mensajes nombran la celda, nunca su valor.
- **Descarga:** original y prueba salen como adjunto con `Cache-Control: no-store`, y el original exige CSRF. Antes de entregar
  se comprueban tamaño y SHA-256.
- **Privilegio:** aplicar `backend/ops/postgresql/autorizar-runtime-u10bis.sql` después de V46 y de `autorizar-runtime-f7.sql`.
  El runtime solo inserta y lee; los triggers impiden modificar o borrar incluso al dueño de las tablas.
- **Generación de listas:** usa la vigente de la escuela de la sesión, la temporada y el tipo de la competencia. Antes de escribir
  se comprueban tamaño y SHA-256. Si falta, está dañada, no es compatible o no se puede leer, no se entrega ni se guarda nada, y
  nunca se usa otra. La auditoría de la lista agrega el id y la revisión de la plantilla.
- **Auditoría:** cargar, rechazar, descargar, probar, activar y retirar. Guarda temporada, tipo, revisión y motivos de rechazo.
