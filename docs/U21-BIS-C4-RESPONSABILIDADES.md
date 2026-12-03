# U21-bis/C4 — Contrato familiar aprobado (T1)

Decisiones D10–D14: [registro ODD](../odd/tasks/u21-bis-c4.md). Este corte registra solicitudes, no vigencias ni permisos.

## API familiar

Ruta base: `/api/familia/solicitudes/responsabilidades`. Sesión FAMILIA vigente; CSRF en escrituras y `Cache-Control: no-store` en éxitos. Los cuerpos no admiten campos desconocidos.

| Operación | Entrada | Éxito |
|---|---|---|
| POST | `Idempotency-Key` UUID; `{tutorId, deportistaId, tipoDeclarado}` | `201` y Location si es nueva, `200` si reapunta a una abierta idéntica; `{id, estado}`. Replay devuelve el mismo estado HTTP, cuerpo y Location del éxito original. |
| GET | `page` y `size` (predeterminados 0 y 20, máximo 100 por página) | `200`: página de solicitudes propias, más recientes primero; cada fila puede incluir `referencias`. |
| GET /{id} | ID propio | `200`: estado, versión decimal como cadena, fechas, motivo, y identificadores y `referencias` únicamente si a la fecha de lectura existe acceso a ambas personas. Nunca leer ni devolver DNI, contacto u otros datos de las fichas. |
| PUT /{id} | `{tipoDeclarado, versionEsperada}` (versión decimal como cadena) | `200`: detalle tras corregir. No cambia el par tutor–deportista. |
| DELETE /{id} | `versionEsperada` en query | `204`: retiro lógico, incluso si se perdió la elegibilidad de las referencias mientras la sesión y la titularidad sigan vigentes. |

Se acepta el catálogo existente de tipos declarados: MADRE, PADRE, TUTOR_LEGAL, OTRO_RESPONSABLE y SIN_DETERMINAR. Un POST nuevo requiere tutor activo de la familia (también DECLARADO o sin cuenta) y deportista activo con vínculo ACTIVO. Cuerpo/parámetros inválidos: `400`; sesión/rol/CSRF: `401/403`. Referencia inaccesible, inactiva o inexistente, y solicitud ajena o inexistente: `404 SOLICITUD_NO_ENCONTRADA` uniforme. Pérdida de elegibilidad oculta en el detalle ambas referencias, el tipo y el detalle libre de observación; no cancela ni altera la solicitud. La lista expone metadatos de solicitudes y `referencias`, sin identificadores de personas ni motivos.

### `referencias` (N4/N7)

Campo opcional y aditivo de las lecturas de C4: `{adulto: {nombre, apellido}, deportista: {nombre, apellido}}`. Está en cada fila del listado familiar, en el detalle familiar (GET y respuesta de PUT) y en el detalle administrativo C4. Sirve solo para identificar la solicitud: no autoriza nada ni habilita consultas o permisos.

- FAMILIA: se resuelve en la misma sentencia que la solicitud (sin consultas por fila) y solo mientras `c4_referencias_elegibles` sea verdadera. Si cualquiera de las dos personas deja de ser accesible se omite el objeto completo, sin código ni error propio.
- ADMIN: mismo alcance que la ficha administrativa de la familia solicitante (adulto de esa familia y deportista con un vínculo a ella, en cualquier estado). Se lee en la conexión común después de autorizar el detalle en la conexión dedicada; el rol dedicado no recibe privilegios nuevos. Si alguna no se resuelve, se omite el objeto.
- Sin cambios: POST, DELETE, la resolución, la bandeja administrativa, las respuestas idempotentes guardadas, C3, la persistencia (sin migración), las cuotas, la auditoría y la concurrencia.

`409`: `OPERACION_NO_REPETIBLE` (otra huella con una clave vigente), `SOLICITUD_ABIERTA_DUPLICADA` (mismo par, otro tipo), `RESPONSABILIDAD_YA_VIGENTE`, `TOPE_SOLICITUDES_ALCANZADO`, `EDICION_DESACTUALIZADA`, `ESTADO_INCOMPATIBLE` o `CONFLICTO_CONCURRENCIA`. `429 TOPE_CLAVES_IDEMPOTENTES_ALCANZADO`: cupo de claves, incluidas las claves alternativas. `503 AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO`: C4 apagado.

## Comportamiento del portal (T3)

- Observación administrativa: el portal es más estricto que el backend en un caso aceptado (N1). Un texto que, tras el recorte de Java, queda formado solo por U+00A0, U+2007, U+202F o U+FEFF recibe `200` del backend, pero el portal no lo envía. Los 11 casos divergentes de la verificación pertenecen a esa clase; no hay casos que el portal acepte y el backend rechace.
- Observación, sin política nueva: caracteres invisibles como U+200B, U+0085 o U+180E, solos, son aceptados por el portal y por el backend.
- Sesión sin verificar: un `401` sin código en `/api/auth/me` cierra la sesión, como en el resto del portal. La única excepción es una sesión ya conocida en la que una pantalla de responsabilidades tenga una operación preparada (borrador, decisión, versión o clave de envío): toda el área protegida se desmonta (pantallas, diálogos y datos), queda solo el aviso con reintento, también en áreas de otro rol, y ninguna escritura se despacha hasta verificar la identidad. La única excepción es `POST /api/auth/logout`, que conserva su CSRF: el portal solo da la sesión por cerrada ante la respuesta exitosa del servidor o un `401 NO_AUTENTICADO`; un rechazo local, un fallo de transporte o un `401` sin código no confirman el cierre. Se conserva en la memoria de la pestaña, sin almacenamiento del navegador, lo mínimo ligado a cuenta, operación y solicitud; una confirmación administrativa nunca se restaura. Se descarta ante un `401` con código, MFA pendiente, otra cuenta, cierre o nuevo inicio de sesión, o al navegar a otra pantalla después de recuperar. Abortar la espera en el cliente no revierte una petición ya enviada: el alta familiar conserva su clave para el reenvío.

## Transiciones y almacenamiento

- Alta → PENDIENTE, versión 0. Una abierta (PENDIENTE u OBSERVADA) por escuela, familia, tutor y deportista. PUT PENDIENTE/OBSERVADA → PENDIENTE: sustituye solo el tipo, limpia los datos de observación y suma una versión. Requiere referencias todavía elegibles. DELETE PENDIENTE/OBSERVADA → CANCELADA: limpia observación y suma una versión. Los estados terminales no admiten cambios familiares. T1 no resuelve solicitudes.
- El sobre común admite RESPONSABILIDAD. El detalle tipado guarda solo referencias/tipo, con FKs de ámbito y proyección de estado; una restricción única parcial impide dos abiertas por par. La vigencia queda intacta; presencia de una vigente impide una solicitud nueva para ese par. En ningún caso se modifica `familia_deportista`.
- Presupuesto C4 por familia: 5 abiertas, 100 claves, 30 días (720 horas), configurables. Límites duros C4: 100 abiertas, 1.000 filas de claves por familia en la vía autorizada y 365 días por clave. Se aplica el cupo dentro del bloqueo de familia; no hay cupos, registros ni borrado compartidos con C3. La clave se aísla por escuela/familia/solicitante y operación C4; las demás cuentas de la familia comparten el cupo, no los replays. Un instante de PostgreSQL después de tomar el bloqueo fija vencimiento. Primero replay vigente (cuerpo mínimo), luego elegibilidad, conflicto de tipo o de vigencia, cupo de claves y duplicado idéntico (consume una clave sin consumir una abierta); el cupo de abiertas solo se aplica al alta nueva. Solo se eliminan entradas técnicas vencidas al admitir escrituras nuevas; no se purgan solicitudes ni auditoría.
- Mutaciones con CAS de versión y estado, funciones de alcance y grants mínimos externos a Flyway. Se serializa por fila de familia como C3, con límite de espera; no se exponen operaciones de ADMIN al rol común. Las operaciones con efecto se auditan con actor, acción y solicitud, sin datos de fichas en el detalle; se conserva la metadata técnica habitual de auditoría (IP y agente de usuario). C3 mantiene tipo, contratos y procedimientos; V24 agrega un discriminador constante a sus filas de detalle y replay para impedir cruces con sobres C4. Ni V24 ni sus grants requieren reescribir históricos.

## Banderas y condiciones de salida

`banfield.autoservicio.responsabilidades.habilitado` (`AUTOSERVICIO_RESPONSABILIDADES_HABILITADO`) por defecto false. T1 chequea solo esta bandera: no abre vigencias y no necesita habilitar el alta administrativa. El alta ADMIN existente conserva su bandera `banfield.responsables.alta-habilitada`. En T2, confirmar deberá requerir ambas banderas; observar/rechazar no abrirán vigencias. C3 y los GET existentes de responsables no se ven afectados por ninguna relación entre banderas C4 y alta ADMIN.

Antes de producción: confirmar límites y políticas con el club, revisar el orden de bloqueo/resolución de T2, el tiempo de validación de las FKs de V24 y los grants. Sin activación, purga ni cambios en la demostración.
