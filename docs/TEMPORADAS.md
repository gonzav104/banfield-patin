# Temporadas y DeportistaTemporada

Reglas del modelo para la Fase 1. Basado en el DDL real de `backend/src/main/resources/db/migration/V1__crear_esquema_inicial.sql` (líneas 186-231). **No requiere migración nueva**: ambas tablas ya existen.

## 1. Esquema vigente

### `temporada`

| Columna | Tipo | Restricción |
| --- | --- | --- |
| `id` | uuid | PK, `gen_random_uuid()` |
| `escuela_id` | uuid | NOT NULL, FK a `escuela` |
| `anio` | smallint | NOT NULL, `CHECK (anio BETWEEN 2020 AND 2100)` |
| `activa` | boolean | NOT NULL, default `false` |
| `creado_en` / `actualizado_en` | timestamptz | default `now()`, trigger de actualización |

Restricciones:

- `uq_temporada_escuela_anio UNIQUE (escuela_id, anio)` — un año por escuela.
- `uq_temporada_id_escuela UNIQUE (id, escuela_id)` — habilita FKs compuestas.
- `uq_temporada_activa_por_escuela UNIQUE (escuela_id) WHERE activa = true` — **índice parcial**: como máximo una activa por escuela.

### `deportista_temporada`

| Columna | Tipo | Restricción |
| --- | --- | --- |
| `id` | uuid | PK |
| `escuela_id` | uuid | NOT NULL, FK a `escuela` |
| `deportista_id` | uuid | NOT NULL, FK compuesta `(deportista_id, escuela_id)` |
| `temporada_id` | uuid | NOT NULL, FK compuesta `(temporada_id, escuela_id)` |
| `categoria`, `rama`, `divisional` | varchar | opcionales |
| `numero_corredor` | varchar(30) | opcional |
| `estado_deportivo` | varchar(20) | NOT NULL, default `ACTIVO`, `CHECK IN ('ACTIVO','INACTIVO','SUSPENDIDO')` |
| `version` | bigint | NOT NULL, default `0`, `CHECK (version >= 0)` (V10): revisión de escritura de **esta fila** (`@Version`) |

Restricciones:

- `uq_deportista_temporada UNIQUE (deportista_id, temporada_id)` — una fila por deportista y temporada.
- `uq_numero_corredor_por_temporada UNIQUE (escuela_id, temporada_id, numero_corredor) WHERE numero_corredor IS NOT NULL` — número único dentro de la temporada.

## 2. Reglas de negocio

1. Una temporada nueva nace **inactiva**.
2. El año debe estar entre 2020 y 2100 (ya validado por `CHECK`; el backend devuelve `400 VALIDACION` con mensaje propio).
3. No puede haber dos temporadas del mismo año en la misma escuela (`409`).
4. Activar una temporada **desactiva la anterior** en la misma transacción.
5. Activar la temporada ya activa es **idempotente**: `200`, sin escrituras ni auditoría duplicada.
6. No se elimina una temporada ni sus datos históricos.
7. Una temporada de otra escuela es indistinguible de una inexistente (`404`).
8. La escuela sale del contexto autenticado, nunca del cliente.
9. `DeportistaTemporada` puede crearse en una temporada inactiva: el ADMIN carga datos antes de activar.
10. Cambiar datos de la temporada 2027 no toca filas de 2026; cada año es una fila nueva.

## 3. Activación y concurrencia

El riesgo real: dos ADMIN activan temporadas distintas al mismo tiempo y ambas quedan activas, o una activación pisa a la otra.

Estrategia recomendada:

```text
BEGIN
  SELECT id FROM escuela WHERE id = :escuelaId FOR NO KEY UPDATE;
  UPDATE temporada SET activa = false
    WHERE escuela_id = :escuelaId AND activa = true AND id <> :temporadaId;
  UPDATE temporada SET activa = true WHERE id = :temporadaId AND escuela_id = :escuelaId;
COMMIT
```

- El `FOR NO KEY UPDATE` sobre la fila de escuela serializa las activaciones de esa escuela y de ninguna otra. Se eligió sobre `FOR UPDATE` porque PostgreSQL toma `FOR KEY SHARE` sobre esa fila al comprobar cualquier clave foránea hacia `escuela` (familias, auditoría, temporadas, ...): `FOR UPDATE` choca con eso y frenaría altas de la misma escuela; `FOR NO KEY UPDATE` no. Está probado contra PostgreSQL real, con un control que demuestra que `FOR UPDATE` sí las frenaría.
- El estado se vuelve a leer **después** de tomar el bloqueo: otra activación pudo confirmarse mientras se esperaba. Si ya está activa, es el caso idempotente (`200`, sin escrituras ni auditoría).
- **Intención del ADMIN (FE-05/U13).** Además de serializar, la activación protege la *decisión*: el cuerpo lleva `activaEsperadaId`, la temporada activa que el ADMIN observó al decidir (o `null` si no había ninguna). Con el bloqueo tomado y el estado releído, se compara con la activa **confirmada**; si difiere, `409 EDICION_DESACTUALIZADA` sin escribir ni auditar. Así, si el ADMIN 1 observa A activa, el ADMIN 2 activa B y el 1 confirma C, C no pisa a B en silencio. Sin migración: la identidad de la activa ya describe todo el estado (a lo sumo una por escuela, y no hay desactivación aparte, así que «ninguna» solo existe antes de la primera activación); un A→B→A intermedio es inocuo porque la decisión «reemplazar A» sigue siendo cierta. No es una revisión de datos deportivos ni una versión de fila.
- La espera del bloqueo está acotada (`banfield.temporadas.lock-timeout`, 3 s por defecto, entre 100 ms y 30 s); si vence, `409 CONFLICTO_CONCURRENCIA` sin escribir ni auditar.
- Se desactiva la anterior y se hace `flush` **antes** de activar la nueva: el índice parcial único no es diferible.
- El índice parcial es la **red de seguridad**: si algo se escapa, la segunda escritura falla con violación de unicidad.
- Esa violación se traduce a `409 CONFLICTO_CONCURRENCIA`, código ya usado por el módulo de vínculos.
- No usar `SERIALIZABLE` global: innecesario para este caso y encarece el resto.

Alternativa más simple: confiar solo en el índice parcial y reintentar. Se descarta porque el reintento no es determinista y deja al usuario sin saber cuál quedó activa.

## 4. Historial

- El historial **es** la colección de filas: una `deportista_temporada` por año.
- No se actualizan filas de temporadas cerradas para "corregir" datos: se corrige la fila de la temporada correspondiente y queda el `actualizado_en`.
- No hay borrado en cascada desde `temporada` ni desde `deportista`.
- `deportista.activo` (global) y `deportista_temporada.estado_deportivo` (por temporada) **no son lo mismo**:
  - `deportista.activo = false` → la persona dejó la escuela; no aparece por defecto en listados.
  - `estado_deportivo = INACTIVO` → no compite esa temporada, pero sigue en la escuela.
  - `estado_deportivo = SUSPENDIDO` → no puede ser convocado mientras dure la suspensión.

## 5. Preguntas abiertas de Temporadas

| Pregunta | Opciones | Recomendación |
| --- | --- | --- |
| ¿Puede no haber temporada activa? | A: sí / B: siempre una | **A** (ver O10 en `docs/DECISIONES.md`) |
| ¿Se puede desactivar sin activar otra? | A: no, solo activando otra / B: endpoint de desactivación | **A** en el MVP: menos estados posibles |
| ¿Se puede editar el año de una temporada? | A: no / B: sí mientras no tenga datos | **A**: el año es la identidad funcional |
| ¿Qué pasa al cambiar de año? | Se crea la nueva y se activa; la anterior queda con sus filas | Sin acción automática sobre deportistas |
| ¿`numero_corredor` es obligatorio? | A: no / B: sí al activar la temporada | **A**; se valida al exportar LBF |
| ¿Se cargan temporadas históricas? | A: solo desde 2026 / B: backfill manual | **B** si la escuela tiene datos previos útiles para LBF |

Las seis recomendaciones de esta tabla fueron las adoptadas en la Fase 1 (puede no haber activa; no hay desactivación aparte; el año no se edita; sin acción automática al cambiar de año; `numero_corredor` opcional y validado al guardar su forma, no su obligatoriedad; cualquier año entre 2020 y 2100 se puede cargar, lo que permite el backfill manual).

## 6. Alcance de la Fase 1

**Estado: todo lo que sigue está implementado y verificado** (`temp-1` a `temp-5`; secciones 7 a 9).

Incluye:

- Entidad, repositorio, servicio y controller ADMIN de `Temporada`.
- Alta, listado paginado, detalle y activación.
- `DeportistaTemporada`: alta, edición y consulta por deportista/temporada.
- Lectura para FAMILIA limitada a sus deportistas vinculados.
- DNI enmascarado en el listado ADMIN existente.
- Auditoría de creación, activación y cambios de datos de temporada.

No incluye:

- Licencias, aptos, documentos, competencias, LBF.
- Importación masiva.
- Frontend.
- Migración nueva (no hace falta).

## 7. Contrato HTTP del módulo (`temp-1-temporada`)

Solo ADMIN (`/api/admin/**`); la escuela y el actor salen del JWT, nunca del cliente. Sin `PUT`, `DELETE` ni desactivar. La respuesta de una temporada es `{id, anio, activa}` (sin `escuelaId` ni marcas de tiempo, que asigna la base).

| Ruta | Éxito | Errores propios |
| --- | --- | --- |
| `GET /api/admin/temporadas?page&size` | `200` página de temporadas, del año más nuevo al más viejo | — |
| `POST /api/admin/temporadas` con `{"anio": 2027}` | `201` con `Location`; nace inactiva | `400 VALIDACION` (año nulo o fuera de 2020–2100), `400 SOLICITUD_INVALIDA` (cuerpo ilegible o con otros campos), `409 TEMPORADA_ANIO_DUPLICADO` |
| `GET /api/admin/temporadas/{id}` | `200` | `404 TEMPORADA_NO_ENCONTRADA` (también si es de otra escuela) |
| `POST /api/admin/temporadas/{id}/activar` con `{"activaEsperadaId": "<uuid>" \| null}` | `200` con la temporada activa; idempotente | `400 SOLICITUD_INVALIDA` (cuerpo ausente, clave `activaEsperadaId` ausente, UUID malformado o campos ajenos), `404 TEMPORADA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA` (la activa vigente no es la esperada), `409 CONFLICTO_CONCURRENCIA` |

**Activación con intención (contrato para U14).** `activaEsperadaId` es **obligatorio** (la clave debe estar; solo su valor puede ser `null`) y es el `id` de la fila con `activa: true` del listado que el ADMIN tuvo a la vista, o `null` si ninguna lo estaba. Antes de U13 el cuerpo no existía: **un cliente que no lo envía recibe `400`**; no hay modo de activar sin declarar el estado observado. Semántica: (1) si la temporada pedida **ya es la activa** responde `200` idempotente **aunque la intención esté vieja** (el resultado pedido ya es el vigente: no hay nada que pisar, sin escrituras ni auditoría); (2) si no lo es y la activa vigente **coincide** con la esperada, activa y audita como siempre; (3) si **difiere**, `409 EDICION_DESACTUALIZADA` sin escrituras ni auditoría y con un mensaje sin ids ni años. Un id de otra escuela o inexistente en `activaEsperadaId` es indistinguible de uno viejo (mismo `409`). Tras un `409 EDICION_DESACTUALIZADA` el cliente debe **recargar el listado y pedir una confirmación explícita nueva**; el servidor no reintenta y el cliente tampoco debe hacerlo solo. `409 CONFLICTO_CONCURRENCIA` (el bloqueo venció o la base arbitró una carrera) significa que **no se pudo decidir** y no implica que la intención esté vieja. Ante red, timeout o `5xx` el resultado es incierto: recargar antes de reintentar. El orden de evaluación es: autenticación/autorización/CSRF, cuerpo, `404` de la temporada, bloqueo, relectura y comparación.

**Entrada del año:** solo se acepta un **entero JSON** entre 2020 y 2100. Un decimal (`2027.9`, `2027.0`), la notación exponencial (`1e3`), una cadena (`"2027"`), un booleano, un arreglo, un objeto o un entero fuera de `int` dan `400 SOLICITUD_INVALIDA` sin crear nada; `null`, la propiedad ausente y un entero fuera de rango dan `400 VALIDACION`. La lectura estricta es de ese campo (`AnioEstricto`); no cambia la configuración global de Jackson ni otros endpoints.

Transversales: `401` sin sesión, `403` para FAMILIA y `403 CSRF_INVALIDO` sin token en las escrituras. La lectura de FAMILIA llega en `temp-3`.

**Auditoría** (misma transacción, solo con cambio real): `TEMPORADA_CREADA` con `{anio}` y `TEMPORADA_ACTIVADA` con `{anio, anteriorTemporadaId}` (nulo si no había activa). Activar la ya activa no audita.

## 8. Datos deportivos por temporada (`temp-2-deportista-temporada`)

Solo ADMIN (`/api/admin/**`); la escuela y el actor salen del JWT, nunca del cliente. La identidad de una fila es el par `(deportistaId, temporadaId)` de la ruta. Sin `DELETE` ni `PATCH`: un deportista que no compite una temporada pasa a `INACTIVO`, la fila no se borra. Sin migración (V1 ya cubre el contrato).

| Ruta | Éxito | Errores propios |
| --- | --- | --- |
| `GET /api/admin/deportistas/{deportistaId}/temporadas` | `200` historial, del año más nuevo al más viejo (a lo sumo 81 filas por el `CHECK` del año) | `404 DEPORTISTA_NO_ENCONTRADO` |
| `POST /api/admin/deportistas/{deportistaId}/temporadas` con `{temporadaId, categoria?, rama?, divisional?, numeroCorredor?, estadoDeportivo?}` | `201` con `Location` del par; el estado por defecto es `ACTIVO` | `400 VALIDACION` / `SOLICITUD_INVALIDA`; `404 DEPORTISTA_NO_ENCONTRADO`, `TEMPORADA_NO_ENCONTRADA`; `409 DEPORTISTA_INACTIVO`, `DEPORTISTA_TEMPORADA_DUPLICADA`, `NUMERO_CORREDOR_DUPLICADO` |
| `GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}` | `200` | `404 DEPORTISTA_NO_ENCONTRADO`, `TEMPORADA_NO_ENCONTRADA`, `DEPORTISTA_TEMPORADA_NO_ENCONTRADA` |
| `PUT /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}` con `{categoria?, rama?, divisional?, numeroCorredor?, estadoDeportivo, versionEsperada}` | `200` reemplazo completo | los `404` de arriba; `400 VALIDACION` / `SOLICITUD_INVALIDA` (revisión ausente, nula o malformada); `409 EDICION_DESACTUALIZADA`, `NUMERO_CORREDOR_DUPLICADO`, `CONFLICTO_CONCURRENCIA` |
| `GET /api/admin/temporadas/{temporadaId}/deportistas?estadoDeportivo&page&size` | `200` plantel paginado por apellido y nombre; `estadoDeportivo` admite `TODOS` (por defecto), `ACTIVO`, `INACTIVO` o `SUSPENDIDO` | `404 TEMPORADA_NO_ENCONTRADA`; `400 SOLICITUD_INVALIDA` con un estado desconocido |

Una fila responde `{id, deportistaId, temporadaId, anio, categoria, rama, divisional, numeroCorredor, estadoDeportivo, version}` (`version` es una **cadena decimal**, también en el historial; el alta la devuelve en `"0"`); el plantel agrega `nombre` y `apellido` y **no incluye el DNI** (el enmascarado llega en `temp-4`). Transversales: `401` sin sesión, `403` para FAMILIA y `403 CSRF_INVALIDO` en las escrituras; la lectura de FAMILIA llega en `temp-3`.

**Validación al guardar** (no se espera a la exportación de la LBF; no hay catálogo oficial, así que no hay enums de categoría, rama ni divisional):
- `categoria` (≤ 80), `rama` (≤ 40) y `divisional` (≤ 80) son opcionales, como en el esquema. Se recortan, las rachas de espacios internos se colapsan a uno y un valor en blanco pasa a `null`.
- `numeroCorredor` (≤ 30) es opcional y es **texto opaco**: se recorta, conserva los ceros iniciales (`007` y `7` son distintos) y los espacios internos, y en blanco pasa a `null`.
- Ningún valor puede contener caracteres de control (`400 VALIDACION`). El estado deportivo es un enum cerrado (el `CHECK` de V1); en el `PUT` es obligatorio.
- El cuerpo no acepta propiedades que decide el servidor o la ruta (`escuelaId`, `deportistaId`, `temporadaId` en el `PUT`, `id`): `400 SOLICITUD_INVALIDA`.

**Reglas:**
- Se puede cargar y editar en una temporada **inactiva** (se prepara el año siguiente) y editar el historial de un deportista inactivo; el **alta** exige un deportista activo (`409 DEPORTISTA_INACTIVO`).
- Una fila por deportista y temporada y un número de corredor único por temporada (índices de V1). La consulta previa da el `409` amable y la base arbitra la carrera con el mismo código; varios `null` y el mismo número en otra temporada o escuela sí se permiten.
- Editar una fila nunca modifica la ficha permanente del deportista ni las filas de otras temporadas (RF-07).
- El plantel y el historial se resuelven en una consulta (más su conteo): no hay una consulta por fila.

**Revisión de la fila (U9):** el `PUT` exige `versionEsperada`, la `version` de la fila que el administrador leyó, como **cadena decimal** (`[0-9]{1,19}` dentro de `BIGINT`; un número JSON, un negativo, un valor fuera de rango, `null` o la ausencia dan `400` sin eco del valor). Si no coincide con la vigente se responde `409 EDICION_DESACTUALIZADA` **aunque los valores enviados coincidan con los guardados** y aunque no hubiera cambio efectivo: no se acepta en silencio una edición armada sobre una lectura vieja. Sin cambio efectivo con la revisión vigente no se escribe, no se audita y la revisión no se mueve; cada escritura real la avanza en 1. La revisión es de **cada fila** (una temporada no mueve la de otra) y distinta de la `version` de la ficha permanente del deportista. El orden de las validaciones es `404` → revisión → unicidad del número. El alta (`POST`) no la exige ni la acepta. El plantel no la trae: para editar se lee la fila (`GET` individual), que la incluye.

**Concurrencia del `PUT`:** bloquea la fila con `FOR NO KEY UPDATE` (con `banfield.temporadas.lock-timeout`) y la vuelve a leer dentro de la transacción, así que dos ediciones simultáneas se serializan y la lista de campos modificados de la auditoría se calcula contra el estado confirmado más reciente. La revisión se compara **bajo el bloqueo** (el perdedor de una carrera relee lo que confirmó el ganador y recibe `409 EDICION_DESACTUALIZADA`), con el predicado `WHERE version = ?` del `UPDATE` de `@Version` como segunda red; un bloqueo que vence sigue dando `409 CONFLICTO_CONCURRENCIA`. Ya no hay «gana la última escritura»: un `PUT` armado con datos viejos no pisa un cambio posterior. El bloqueo de la fila no frena otras filas ni la activación de una temporada.

**Auditoría** (misma transacción, solo con cambio real, solo ids, año y **nombres** de campo; nunca un valor deportivo): `DEPORTISTA_TEMPORADA_CREADA` con `{temporadaId, anio}` y `DEPORTISTA_TEMPORADA_ACTUALIZADA` con `{temporadaId, camposModificados}`, más `{estadoAnterior, estadoNuevo}` cuando cambia el estado deportivo.

## 9. Lectura de FAMILIA (`temp-3-lectura-familia`)

La FAMILIA consulta, **solo en lectura**, los datos deportivos anuales de sus deportistas con vínculo `ACTIVO` (portal `/api/familia/**`, rol FAMILIA). Sin migración y sin rutas de escritura ni auditoría de lecturas.

| Ruta | Éxito | Error |
| --- | --- | --- |
| `GET /api/familia/deportistas/{deportistaId}/temporadas` | `200` lista de las temporadas **visibles**, del año más nuevo al más viejo, sin paginar (a lo sumo 81); `[]` si el deportista es propio y no tiene ninguna visible | `404 DEPORTISTA_NO_ENCONTRADO` |
| `GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}` | `200` una temporada visible | `404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA` |

Cada temporada se muestra con **exactamente** `{temporadaId, anio, temporadaActiva, categoria, rama, divisional, numeroCorredor, estadoDeportivo}`. No se exponen el `id` de la fila, `escuelaId`, `deportistaId` (ya está en la ruta), marcas de tiempo, auditoría ni el DNI. `deportista.activo` tampoco se repite: el estado global del deportista sigue solo en `GET /api/familia/deportistas[/{id}]` y el **estado deportivo anual** (`ACTIVO`, `INACTIVO`, `SUSPENDIDO`) es un plano distinto; un deportista globalmente inactivo con vínculo `ACTIVO` conserva su historial.

**Regla de visibilidad.** La FAMILIA solo ve las temporadas cuyo año es **menor o igual** al de la temporada **activa** de su escuela. **Si no hay temporada activa, no hay ninguna visible** (falla cerrado). Consecuencias, que son parte del contrato:
- **Activar una temporada hace visibles los datos deportivos de ese año** (y los de los años anteriores) para todas las familias. Cargar o preparar el año siguiente en una temporada **inactiva** no lo expone hasta activarla.
- **Reactivar una temporada anterior puede ocultar años posteriores:** si se activa 2025 cuando la activa era 2026, las filas de 2026 y 2027 siguen en la base pero la FAMILIA deja de verlas hasta que se active un año igual o posterior.
- Antes de la primera activación de una escuela, las familias no ven nada (`200 []` en el historial y `404` en el detalle).

**404 uniforme dentro de cada endpoint.** El historial responde un único `404` para todo deportista que no sea propio con vínculo `ACTIVO` y familia activa (de otra familia, de otra escuela, con vínculo revocado, pendiente o rechazado, o inexistente). El detalle responde un único `404` para **todas** las causas, incluidas la temporada futura, inexistente, de otra escuela o sin fila para ese deportista. Mensaje fijo y cuerpo idéntico byte a byte; a diferencia del ADMIN, nunca se diagnostica qué falta.

**Consultas.** La autorización y la visibilidad son el `WHERE` de **una** sentencia (vínculo, familia, deportista, fila deportiva, su temporada y la temporada activa unidos por id **y** escuela), sin cargar nada para comparar después. Techos de sentencias de Hibernate: detalle 1, historial 1 (2 si vino vacío, para decidir entre `404` y `200 []`), con cualquier cantidad de temporadas. La revalidación central de la sesión (usuario, escuela y familia activos, vínculo revocado, etc.) rige desde la siguiente solicitud con el mismo token.

- **Temporada vigente en la ficha (`FE-04`).** La ficha mínima de FAMILIA (`GET /api/familia/deportistas/{deportistaId}/ficha`, ver [FAMILIAS-DEPORTISTAS.md](FAMILIAS-DEPORTISTAS.md)
  sección 6) incluye la fila deportiva de la temporada **activa** de la escuela, componiendo los mismos fragmentos de alcance y visibilidad que el historial más `t.activa = true`;
  es `null` (con `200`) si no hay temporada activa o el deportista no tiene fila en ella. No incluye licencia, empadronamiento ni aptos.

## 9. Vigencia del apto físico por temporada (U21)

El apto físico es anual y su vigencia es la del **año calendario de la temporada** (01/01–31/12), sin importar la fecha de emisión. La regla está **confirmada para 2026** (Reglamento Nacional 2026) **y 2027** (idéntica a 2026, decisión del responsable en U22); para cualquier otra temporada se aplica la misma fecha como **regla provisional**, marcada `confirmada: false` en la API, hasta verificarla contra el reglamento de esa temporada. La temporada se identifica por su `anio`; el vencimiento se calcula al leer (zona `America/Argentina/Buenos_Aires`) y no se persiste, de modo que ajustar una regla no deja fechas viejas guardadas.

## 10. Empadronamiento federativo por temporada (U22-1)

Un trámite por deportista y temporada, solo ADMIN; diseño completo en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §3.1.

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento` | `200` con el trámite y su historial | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 EMPADRONAMIENTO_NO_ENCONTRADO` |
| `POST …/empadronamiento` (sin cuerpo) | `201` con `Location`, estado `PENDIENTE`, versión `"0"` | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA` (sin fila en el padrón interno), `409 DEPORTISTA_INACTIVO`, `409 LICENCIA_COMPETITIVA_REQUERIDA` (sin licencia Federativa o Nacional vigente, U22-3), `409 EMPADRONAMIENTO_YA_ABIERTO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/empadronamiento/transicion` `{accion, versionEsperada, observacion?}` | `200` con el trámite y su historial | `400 VALIDACION`, los `404` de la lectura, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, `409 REQUISITOS_INCOMPLETOS`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |

- **Acciones:** `MARCAR_LISTO` (PENDIENTE → LISTO_PARA_PRESENTAR), `VOLVER_A_PENDIENTE`, `REGISTRAR_PRESENTACION` (→ PRESENTADO),
  `REGISTRAR_CONFIRMACION` (→ EMPADRONADO, terminal), `REGISTRAR_OBSERVACION` (→ OBSERVADO, observación obligatoria) y `RETOMAR`
  (OBSERVADO → PENDIENTE). `versionEsperada` es la versión decimal como cadena; una desactualizada es `409 EDICION_DESACTUALIZADA`.
- **Requisitos:** marcar listo y presentar recalculan el checklist federativo (U22-2) en la misma transacción, con el trámite
  bloqueado; si algún requisito obligatorio no está cumplido responden `409 REQUISITOS_INCOMPLETOS` con un `detalle` por requisito
  (`campo` = código del requisito). Las demás acciones no lo consultan.
- **Historial:** V31 lo escribe con un trigger en la misma transacción (actor, estados, fecha y observación); nadie puede modificarlo
  ni borrarlo, ni borrar el trámite. La base repite la tabla de transiciones, exige `version + 1` y un actor ADMIN activo de la escuela.
- **Auditoría:** `EMPADRONAMIENTO_ABIERTO` y `EMPADRONAMIENTO_TRANSICIONADO`, con ids, acción y estados; nunca la observación.
- **Bandera:** `banfield.empadronamiento.habilitado` (`EMPADRONAMIENTO_HABILITADO`), `false` por defecto: las escrituras responden
  503 antes de tocar la base; la lectura no depende de ella. **Al desplegar V31** (no solo antes de habilitar la bandera) ejecutar
  `backend/ops/postgresql/autorizar-runtime-u22-1.sql` como propietario del esquema: sin él la lectura falla por permisos. El runtime
  lee el historial pero no lo escribe.
- **Límite de autorización:** la base exige un ADMIN activo de la escuela como actor, pero el login compartido del runtime no identifica
  al usuario HTTP; el servicio toma actor y escuela de la sesión (mismo límite que `VINCULOS-TUTORES.md`).

### 10.2 Presentación federativa del apto físico (U22-4)

Una presentación por deportista y temporada en `apto_fisico` (V1, V38), solo ADMIN; diseño en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §3.3.
La **aprobación médica** sigue siendo el estado del documento `APTO_FISICO` (§9, `DOCUMENTOS.md`); esta entidad registra solo la
**presentación federativa** (formulario `AG_AptosFisicos2026`).

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/apto-presentacion` | `200` con la presentación y su historial | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 PRESENTACION_APTO_NO_ENCONTRADA` |
| `POST …/apto-presentacion` (sin cuerpo) | `201` con `Location`, estado `PENDIENTE`, versión `"0"` | los `404` de la lectura salvo `PRESENTACION_APTO_NO_ENCONTRADA`, `409 DEPORTISTA_INACTIVO`, `409 EMPADRONAMIENTO_NO_CONFIRMADO` (el trámite no está `EMPADRONADO`), `409 APTO_NO_VIGENTE_APROBADO` (con el estado derivado del apto en `detalles`), `409 PRESENTACION_APTO_YA_ABIERTA`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/apto-presentacion/transicion` `{accion, versionEsperada, observacion?}` | `200` con la presentación y su historial | `400 VALIDACION`, los `404` de la lectura, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, `409 DEPORTISTA_INACTIVO`, `409 EMPADRONAMIENTO_NO_CONFIRMADO`, `409 APTO_NO_VIGENTE_APROBADO`, `409 APTO_DISTINTO_DEL_PREPARADO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |

- **Estados y acciones:** `PENDIENTE` → `MARCAR_LISTO` → `LISTO_PARA_PRESENTAR` → `REGISTRAR_PRESENTACION` → `PRESENTADO`
  (terminal); `VOLVER_A_PENDIENTE` desde listo. Los estados médicos de V1 (`CARGADO`, `APROBADO`, `OBSERVADO`) ya no se admiten en
  esta tabla: viven en el documento.
- **Condiciones** al abrir, marcar listo y presentar, revalidadas en cada acción con datos actuales: deportista activo, trámite
  `EMPADRONADO` en la temporada y apto vigente de la temporada con estado derivado `CUMPLIDO` (aprobado y no vencido). La licencia
  competitiva vigente no se repite: `EMPADRONADO` la implica (V32 la exige al abrir el trámite y solo deja de estar vigente al
  reemplazarse) y ese estado es terminal. La base repite la ventana de vigencia de `ReglaVigenciaApto` (hasta el 31/12 del año de
  la temporada, hora de Buenos Aires); `VigenciaAptoAlineadaConV38Test` falla si una cambia sin la otra.
- **Lo preparado es lo presentado:** marcar listo fija el documento y una foto de sus datos (`fechaEmision`, `medicoNombre`,
  `medicoMatricula`) y su versión, copiados por la base. Presentar exige que el apto vigente siga siendo ese mismo documento en la
  misma versión; si se reemplazó o se corrigió (aunque se haya vuelto a aprobar), `409 APTO_DISTINTO_DEL_PREPARADO` y hay que volver a pendiente y prepararlo de nuevo. Volver a pendiente borra la
  preparación (no el historial).
- **Historial e inmutabilidad:** V38 escribe cada alta y transición (estados, documento, actor, fecha y observación) en la misma
  transacción; nadie lo modifica ni lo borra, ni borra la presentación. Una presentación registrada **se conserva** con su documento y
  su foto aunque el apto venza o se reemplace después.
- **Concurrencia:** CAS por versión sobre la fila bloqueada `FOR NO KEY UPDATE`, luego el deportista y el documento del apto
  `FOR SHARE`; la base repite transiciones, condiciones, actor ADMIN activo y versión.
- **Auditoría:** `APTO_PRESENTACION_ABIERTA` y `APTO_PRESENTACION_TRANSICIONADA`, con ids, acción, estados y documento; nunca la
  observación ni los datos del médico.
- **Bandera y despliegue:** la misma de §10 (`EMPADRONAMIENTO_HABILITADO`, apagada). **Al desplegar V38** ejecutar
  `backend/ops/postgresql/autorizar-runtime-u22-4.sql` como propietario del esquema.

### 10.1 Checklist federativo (U22-2)

`GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/checklist-federativo`, solo ADMIN, responde `200` (o
`404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`). Es lectura calculada: no depende de la bandera ni escribe nada.

- **Respuesta:** `deportistaId`, `temporadaId`, `anio`, `completo`, `estadoTramite` (ausente sin trámite), `desactualizado`
  (`LISTO_PARA_PRESENTAR` con el checklist incompleto), `incidencia` (`PRESENTADO` o `EMPADRONADO` con el checklist incompleto: se
  conservan el estado y el historial, ADMIN la resuelve), `avisos` y `requisitos[]` con `codigo`, `estado` y `detalle` (códigos, sin
  datos personales).
- **Estados:** `CUMPLIDO`, `FALTA`, `VENCIDO`, `OBSERVADO`, `EN_REVISION` (cargado o declarado, sin revisar) y `NO_APLICA`. Solo
  `CUMPLIDO` y `NO_APLICA` completan el checklist.
- **Requisitos** (reglas en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §4):

| Código | Cumple con | Notas |
|---|---|---|
| `DEPORTISTA_ACTIVO` | Deportista activo | Un inactivo no se presenta aunque cumpla lo demás |
| `DATOS_PERSONALES` | Todos los datos de RF-06 cargados | `detalle`: los campos que faltan |
| `DNI_DEPORTISTA_FRENTE`, `DNI_DEPORTISTA_DORSO` | Documento vigente `APROBADO` | Se reutiliza entre temporadas |
| `LICENCIA_COMPETITIVA` | Licencia Federativa o Nacional vigente de la temporada | `detalle`: el tipo |
| `PAGO_LICENCIA` | Pago de esa licencia con su comprobante vigente (`CARGADO` o `APROBADO`) | Con un comprobante que dejó de ser válido: `OBSERVADO` y `COMPROBANTE_INVALIDO`; el pago se conserva |
| `SOLICITUD_LICENCIA` | Documento vigente `APROBADO` | Revisión ADMIN (`DOCUMENTOS.md`); como el DNI, no es por temporada y se reutiliza mientras siga vigente |
| `APTO_FISICO` | Estado `CUMPLIDO` de la temporada (§9) | Aviso `REGLA_VIGENCIA_APTO_PROVISIONAL` si la regla de vigencia del apto de esa temporada es provisional (§9); `MATRICULA_MEDICO_NO_NUMERICA` si corresponde |
| `CERTIFICADO_WADA` | `APROBADO` y no vencido (hoy ≤ `fechaVencimiento`) | Solo con 17 años o más al 31/12 de la temporada; si no, `NO_APLICA` |
| `RESPONSABLES` | Un responsable con vigencia abierta, de tipo MADRE, PADRE o TUTOR_LEGAL, `VERIFICADO` | Solo menores (17 años o menos a la fecha); `DECLARADO` queda `EN_REVISION`; solo `OTRO_RESPONSABLE` es `FALTA` con `OTRO_RESPONSABLE_NO_ALCANZA` (no satisface por sí solo el requisito) |
| `CORREO_FEDERATIVO` | Correo institucional configurado (`FEDERACION_CORREO_INSTITUCIONAL`) | Sin configurar: `FALTA` con `CORREO_INSTITUCIONAL_NO_CONFIGURADO`; configurado: aviso `CORREO_INSTITUCIONAL_COMPARTIDO` (el formulario pide uno por persona). El valor nunca aparece en la respuesta |

- **Sin dependencias circulares:** la licencia abre el trámite, el pago y la solicitud se exigen para marcar listo y presentar, y la
  presentación del apto (U22-4) ocurre después del empadronamiento.
- **Carrera residual:** el checklist se lee en la transacción de la transición, sin bloquear documentos ni pagos; un cambio confirmado
  justo después se ve en la próxima lectura como `desactualizado` o `incidencia`.
- **Estado deportivo:** abrir exige deportista activo con fila en el padrón interno y licencia competitiva vigente (U22-3); ni abrir ni transicionar miran
  `estado_deportivo`. Decidido en U22-2 (2026-12-10): no se agregan restricciones por `estado_deportivo` sin una regla aprobada; el
  checklist exige deportista activo (`DEPORTISTA_ACTIVO`) y licencia competitiva vigente.

### 10.2 Preparación asistida de la presentación (U22-8)

Solo ADMIN, sin caché y auditada. `{tramite}` es `EMPADRONAMIENTO` o `APTO`. No envía nada a la federación ni guarda el
paquete. Los formularios de cada año son datos del repositorio (`backend/src/main/resources/federacion/`). Antes de usar en producción una temporada nueva (2027 en adelante), su perfil y sus formularios se validan sobre copias de prueba: ver «Compatibilidad con 2027» en `extension/README.md`.

| Ruta | Respuesta | Errores propios |
|---|---|---|
| `GET /api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/presentacion-federativa/{tramite}` | `200` con `secciones[].campos[]` (`codigo`, `rotulo`, `valor`, `obligatorio`, `archivo`), `requisitosIncumplidos`, `camposFaltantes`, `casos`, `responsables`, `avisos`, `huella` y `listo` | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `409 FORMULARIO_SIN_PERFIL` |
| `GET …/presentacion-federativa/{tramite}/documentos.zip?huella=` | ZIP privado con los documentos aprobados del trámite, con nombres sin datos personales; misma protección que la descarga de un documento (MFA, CSRF por cabecera, sin `HEAD`) | los de la lectura, `409 PREPARACION_DESACTUALIZADA`, `409 PAQUETE_SIN_DOCUMENTOS`, `409 PAQUETE_DEMASIADO_GRANDE` y los de la descarga de documentos |

- **Casos a resolver** (menores, solo en el empadronamiento): `PROGENITOR_UNICO` (no se repite en el otro campo mientras la
  federación no lo acepte), `SOLO_TUTOR_LEGAL` (no se completan madre ni padre), `SIN_PROGENITORES` y `PROGENITOR_AMBIGUO`.
- **Huella:** cambia si cambia un valor, un documento o su versión.

| Ruta | Respuesta | Errores propios |
|---|---|---|
| `GET …/envios/{envioId}/entrega` | `200` con `formulario` (`id`, `titulo`, `enlace`), `huella` y `paginas[].preguntas[]` (`titulo`, `tipo`, `valor`, `obligatoria`, `documentoId`) para la extensión | los de la lectura, `409 ENVIO_NO_HABILITADO`, `409 PREPARACION_DESACTUALIZADA`, `409 PREPARACION_INCOMPLETA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `GET …/envios/{envioId}/documentos/{documentoId}` | Un documento del envío, con la protección de una descarga (MFA, CSRF por cabecera, sin `HEAD`) | los de la entrega, `404 DOCUMENTO_NO_ENCONTRADO` y los de la descarga de documentos |
| `POST …/presentacion-federativa/{tramite}/envios` `{huella, observacion?}` | `200` con el paquete y el envío `EN_ENVIO` | los de la lectura, `409 TRAMITE_NO_LISTO`, `409 PREPARACION_DESACTUALIZADA`, `409 PREPARACION_INCOMPLETA`, `409 RESOLUCION_REQUERIDA`, `409 APTO_DISTINTO_DEL_PREPARADO`, `409 ENVIO_FEDERATIVO_PENDIENTE`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/envios/{envioId}/resolucion` `{resultado, versionEsperada, observacion?}` | `200` con el paquete actualizado | `404 ENVIO_FEDERATIVO_NO_ENCONTRADO`, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, los de registrar la presentación y `503 EMPADRONAMIENTO_DESHABILITADO` |

La entrega a la extensión solo existe con el envío `EN_ENVIO`, la misma `huella` revisada y el trámite listo: se vuelve a validar en cada dato y cada archivo, y queda auditada (`PRESENTACION_FEDERATIVA_ENTREGADA`). Un resultado `INCIERTO`, `CONFIRMADO` o `ANULADO` no entrega nada. El formulario de destino sale del perfil del año; `FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID` y `FEDERACION_FORMULARIO_APTO_ID` lo reemplazan solo para probar con una copia. Con un reemplazo, el enlace manual también lleva a la copia, la entrega lo marca (`formulario.copiaDePrueba`) y la auditoría lo registra. La entrega de documentos admite uno por vez (`429 DESCARGA_OCUPADA`).

- **Estados del envío:** `EN_ENVIO` → `CONFIRMADO`, `INCIERTO` o `ANULADO`; `INCIERTO` → `CONFIRMADO` o `ANULADO`. Anular, y
  resolver un incierto, exigen observación. Solo `CONFIRMADO` registra `PRESENTADO`, en la misma transacción.
- **Envío abierto** (`EN_ENVIO` o `INCIERTO`): uno por deportista, temporada y trámite; bloquea otro envío y las transiciones
  manuales del trámite (`409 ENVIO_FEDERATIVO_PENDIENTE`). No hay reintentos automáticos ni garantía de un solo envío del lado
  de la federación.
- **Si al confirmar ya no se cumplen las condiciones,** el envío sigue abierto: se corrige lo que falte y se confirma. Si no se
  puede (p. ej., se reemplazó el apto preparado), ADMIN lo anula con la explicación y prepara el trámite de nuevo.
- **Despliegue:** misma bandera (`EMPADRONAMIENTO_HABILITADO`). **Al desplegar V40** ejecutar
  `backend/ops/postgresql/autorizar-runtime-u22-8.sql` como propietario del esquema; sin eso fallan también las transiciones de
  empadronamiento y de apto.

## 11. Licencias competitivas por temporada (U22-3)

Solo ADMIN registra la licencia que define el entrenador; diseño en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §3.2. Rutas
bajo `/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias`.

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET …/licencias` | `200` con todas las licencias de la temporada (vigente, pendiente de reemplazo y reemplazadas) y su historial | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA` |
| `POST …/licencias` `{tipo}` | `201` con `Location` de la colección; nace `VIGENTE` y `PENDIENTE`, versión `"0"` | `400 VALIDACION`, `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA`, `409 DEPORTISTA_INACTIVO`, `409 LICENCIA_YA_REGISTRADA`, `409 ARANCEL_NO_CONFIGURADO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/licencias/cambio` `{tipo}` | `201`; la nueva nace `PENDIENTE_REEMPLAZO` y la vigente no cambia | `400 VALIDACION`, `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA` (sin vigente), `409 DEPORTISTA_INACTIVO`, `409 CAMBIO_LICENCIA_NO_PERMITIDO`, `409 CAMBIO_LICENCIA_EN_CURSO`, `409 ARANCEL_NO_CONFIGURADO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/licencias/{licenciaId}/transicion` `{accion, versionEsperada, observacion?}` | `200` con la licencia y su historial | `400 VALIDACION`, `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/licencias/{licenciaId}/efectivizar` `{versionEsperada}` | `200` con las licencias de la temporada | `400 VALIDACION`, `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, `409 LICENCIA_NO_APROBADA`, `409 PAGO_LICENCIA_INCOMPLETO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/licencias/{licenciaId}/cancelar` `{versionEsperada, motivo, confirmacion: true}` (U22-3b) | `200` con las licencias de la temporada | `400 VALIDACION` (sin motivo o sin confirmación), `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA`, `409 CAMBIO_LICENCIA_NO_CANCELABLE`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/licencias/{licenciaId}/pago` `{fechaPago, comprobanteId}` (U22-7a) | `201` con `Location` de la colección y la licencia con su pago | `400 VALIDACION` (fecha futura o faltante), `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA`, `409 PAGO_LICENCIA_NO_PERMITIDO`, `409 PAGO_LICENCIA_YA_REGISTRADO`, `409 COMPROBANTE_PAGO_INVALIDO`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |

- **Tipos:** `FEDERATIVA` y `NACIONAL`. `REGIONAL` y `PROMOCIONAL` siguen en la base solo por compatibilidad: no se ofrecen y V32
  rechaza altas de esos tipos.
- **Una vigente:** el alta solo procede si el deportista no tiene ninguna licencia en la temporada. V32 lo garantiza con un índice
  único parcial (`situacion = 'VIGENTE'`); dos altas simultáneas dejan una sola.
- **Estados:** `SOLICITAR` (PENDIENTE → SOLICITADA), `APROBAR` (→ APROBADA), `OBSERVAR` (→ OBSERVADA, observación obligatoria) y
  `REENVIAR_SOLICITUD` (OBSERVADA → SOLICITADA). `VENCIDA` existe en la base y ninguna acción la alcanza. Una licencia reemplazada no
  admite acciones.
- **Cambio Federativa → Nacional:** es el único cambio permitido. La Nacional nace `PENDIENTE_REEMPLAZO` y la Federativa sigue
  vigente. `efectivizar` exige la Nacional `APROBADA` y con su pago registrado (U22-7a); si no, `409 PAGO_LICENCIA_INCOMPLETO`, y
  V34 lo exige también en la base. En una transacción, la Federativa pasa a `REEMPLAZADA` (se conserva con su
  historial y sus pagos) y la Nacional a `VIGENTE`; un trigger diferido de V32 impide confirmar un reemplazo sin vigente.
- **Cancelación del cambio (U22-3b, V33):** ADMIN cancela una solicitud de cambio solo si sigue `PENDIENTE_REEMPLAZO` en estado
  `PENDIENTE` (todavía no presentada a la federación) y sin pago confirmado; si no, `409 CAMBIO_LICENCIA_NO_CANCELABLE`. Exige
  motivo y `confirmacion: true`. Queda `CANCELADA` (terminal) y se conserva con su motivo en el historial; la Federativa sigue
  vigente y el cambio se puede volver a pedir. No hay devoluciones de dinero ni cancelación de licencias aprobadas. Auditoría
  `LICENCIA_CAMBIO_CANCELADO`, sin el motivo.
- **Importe y pago (U22-7a, V34):** al registrar una licencia (o pedir el cambio) la base congela el importe del arancel de su
  temporada y tipo; sin arancel, `409 ARANCEL_NO_CONFIGURADO`. Cada licencia tiene **un único pago**, siempre por ese importe
  completo (no hay pagos parciales ni cuotas): ADMIN lo registra con la fecha (no futura) y el comprobante, un documento
  `COMPROBANTE_PAGO_LICENCIA` vigente del mismo deportista que no respalda otro pago; ADMIN lo carga antes con
  `POST /api/admin/deportistas/{id}/comprobantes-pago` (U22-7a, V35; ver `DOCUMENTOS.md`). El registro bloquea la licencia y
  luego el comprobante hasta confirmar (V36). Solo se paga una licencia vigente o un cambio
  en curso. Con el pago registrado la solicitud de cambio ya no se cancela. El pago no se modifica ni se borra. Auditoría
  `PAGO_LICENCIA_REGISTRADO` (importe, fecha y comprobante).
- **Trámite federativo:** abrirlo exige una licencia competitiva vigente, no su pago ni su aprobación (eso lo pide el checklist para
  presentar, U22-2), así no hay dependencia circular entre licencia, pago y empadronamiento.
- **Historial y auditoría:** V32 escribe `licencia_historial` (estado y situación anteriores y nuevos, actor, fecha y observación) con
  un trigger; nadie lo modifica ni borra licencias. Auditoría `LICENCIA_REGISTRADA`, `LICENCIA_CAMBIO_SOLICITADO`,
  `LICENCIA_TRANSICIONADA` y `LICENCIA_CAMBIO_EFECTIVIZADO`, con ids, tipo, acción y estados; nunca la observación.
- **Bandera y despliegue:** usa `EMPADRONAMIENTO_HABILITADO` (apagada). **Al desplegar V32** ejecutar
  `backend/ops/postgresql/autorizar-runtime-u22-3.sql` como propietario del esquema: sin él fallan la lectura de licencias y la
  apertura del trámite.

## 12. Aranceles de licencia por temporada (U22-7a)

Solo ADMIN, con la bandera `EMPADRONAMIENTO_HABILITADO`; diseño en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §8.

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET /api/admin/temporadas/{temporadaId}/aranceles` | `200` con los aranceles configurados, por tipo | `404 TEMPORADA_NO_ENCONTRADA` |
| `PUT /api/admin/temporadas/{temporadaId}/aranceles/{tipo}` `{importe, versionEsperada}` | `200` con los aranceles de la temporada | `400 VALIDACION` (importe no positivo, con más de dos decimales o tipo inválido), `404 TEMPORADA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |

- **Tipos:** `FEDERATIVA` y `NACIONAL`; uno por temporada y tipo.
- **Importe:** texto decimal en pesos, mayor que cero y con hasta dos decimales (`"15000"`, `"15000.50"`); se responde siempre con dos.
- **Alta y cambio:** `versionEsperada` es `null` para configurarlo por primera vez y la versión vista para cambiarlo; si no coincide,
  `409 EDICION_DESACTUALIZADA`. Cambiar un importe no modifica las licencias ya registradas, que conservan el suyo.
- **Auditoría:** `ARANCEL_LICENCIA_CONFIGURADO` con temporada, tipo e importes anterior y nuevo. Los aranceles no se borran.


## 13. Transferencias a la federación (U22-7b)

Marca administrativa de que el importe cobrado de una licencia se transfirió a la federación (V39). Solo ADMIN, con la bandera
`EMPADRONAMIENTO_HABILITADO`; diseño en [`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §8. Rutas por licencia bajo
`/api/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias/{licenciaId}/transferencia-federacion`.

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET /api/admin/temporadas/{temporadaId}/transferencias-federacion` | `200` con los totales y el detalle por licencia | `404 TEMPORADA_NO_ENCONTRADA` |
| `GET …/transferencia-federacion` | `200` con la licencia, su pago, la marca vigente y el historial | `404 DEPORTISTA_NO_ENCONTRADO`, `404 TEMPORADA_NO_ENCONTRADA`, `404 LICENCIA_NO_ENCONTRADA` |
| `POST …/transferencia-federacion` `{fechaTransferencia, nota?}` | `201` con `Location` y lo mismo que la consulta | `400 VALIDACION` (fecha futura o anterior al pago, nota de más de 500 caracteres), los `404` de la consulta, `409 TRANSFERENCIA_SIN_PAGO`, `409 TRANSFERENCIA_YA_REGISTRADA`, `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |
| `POST …/transferencia-federacion/{transferenciaId}/anulacion` `{versionEsperada, motivo}` | `200` con lo mismo que la consulta | `400 VALIDACION` (sin motivo), los `404` de la consulta, `404 TRANSFERENCIA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`, `409 TRANSICION_NO_PERMITIDA` (ya anulada), `409 CONFLICTO_CONCURRENCIA`, `503 EMPADRONAMIENTO_DESHABILITADO` |

- **Una marca vigente por licencia pagada**, también si la licencia ya fue reemplazada (conserva su pago). El importe lo copia la
  base del pago, que es el congelado de la licencia; la fecha no es futura ni anterior al pago; la nota es opcional (por ejemplo, la
  referencia a la carpeta de Drive donde el club guarda el comprobante). **No** se cargan comprobantes, no hay transferencias
  agrupadas ni conciliación.
- **Anulación:** con motivo obligatorio y la versión de la marca (CAS). La anulada se conserva como historial y la licencia admite
  una marca nueva. Nada se borra; la marca vigente solo cambia al anularse.
- **Totales por temporada**, cada licencia una sola vez: `recaudado` (pagos registrados), `pendienteCobro` (licencias `VIGENTE`
  sin pago: una `PENDIENTE_REEMPLAZO` sin pago figura en el detalle como `COBRO_PENDIENTE`, pero no suma acá,
  porque si el cambio se hace efectivo la Federativa que reemplaza deja de cobrarse y contar las dos duplicaría lo adeudado),
  `pendienteCambio` (el importe de esas solicitudes de cambio sin pago, **aparte**: no se suma a `pendienteCobro` ni se oculta),
  `transferido` (marcas vigentes) y `pendienteTransferir` (recaudado menos transferido). Cada
  licencia del detalle lleva su estado: `COBRO_PENDIENTE`, `TRANSFERENCIA_PENDIENTE` o `TRANSFERIDA`. Las canceladas no figuran.
- **No es requisito del checklist federativo** (§10.1) ni condiciona el empadronamiento. U22-7a (aranceles y pagos) no cambia.
- **Concurrencia:** dos registros simultáneos los resuelve el índice único parcial de V39 (el segundo recibe
  `TRANSFERENCIA_YA_REGISTRADA`); la anulación bloquea la marca `FOR NO KEY UPDATE`.
- **Auditoría:** `TRANSFERENCIA_FEDERACION_REGISTRADA` (ids, importe y fecha) y `TRANSFERENCIA_FEDERACION_ANULADA` (ids y estados);
  nunca la nota ni el motivo.
- **Despliegue:** al aplicar V39, ejecutar `backend/ops/postgresql/autorizar-runtime-u22-7b.sql` como propietario del esquema.

## 14. Panel de empadronamiento de la temporada (U22-5)

Lectura solo ADMIN, sin bandera (como el resto de las lecturas); la pantalla es `/admin/empadronamiento`.

| Ruta | Éxito | Errores propios |
|---|---|---|
| `GET /api/admin/temporadas/{temporadaId}/empadronamientos?estadoTramite=&busqueda=&page=&size=` | `200` con `temporadaId`, `conteos` y `deportistas` (página) | `400 SOLICITUD_INVALIDA` (`estadoTramite` desconocido), `404 TEMPORADA_NO_ENCONTRADA` |

- **Población:** el padrón interno de la temporada (deportistas con datos deportivos en ella) con el deportista activo. Orden por apellido y nombre; página de 20 por defecto y 100 como máximo.
- **Cada deportista:** nombre, apellido, DNI enmascarado, categoría, `estadoTramite` (`SIN_TRAMITE` si todavía no se abrió, o `PENDIENTE`, `LISTO_PARA_PRESENTAR`, `PRESENTADO`, `OBSERVADO`, `EMPADRONADO`), la licencia vigente (`licenciaTipo`, `licenciaSituacion`) y `cambioDeLicenciaEnCurso` si hay una Nacional pendiente de reemplazo.
- **Filtro y búsqueda:** `estadoTramite` (`TODOS` por defecto, `SIN_TRAMITE` o un estado) y `busqueda` (nombre, apellido o prefijo del DNI, igual que el listado de deportistas).
- **Conteos:** los seis estados siempre presentes; siguen la búsqueda pero no el filtro de estado, para que los botones muestren cuánto hay en cada uno.
- **Consultas:** dos (conteos y página) con joins; no hay una consulta por deportista.

**Ficha individual (T5-2):** `/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento` junta el trámite (§10), el checklist federativo (§10.1) y el historial. Desde ahí el ADMIN abre el trámite y registra sus transiciones, siempre con la versión que está viendo; los errores propios son los de §10. «Marcar listo» y «Registrar presentación» quedan deshabilitados mientras el checklist esté incompleto (el servidor lo vuelve a exigir). La confirmación federativa pide una confirmación previa porque `EMPADRONADO` es terminal.

**Licencias del deportista (T5-3):** `/admin/deportistas/{deportistaId}/temporadas/{temporadaId}/licencias` gestiona lo definido en §11: registrar la licencia que definió el entrenador, pedir el cambio de Federativa a Nacional, registrar solicitud, aprobación u observación (con observación obligatoria para observar), hacer efectivo el cambio y cancelar una solicitud pendiente. Todas las escrituras llevan la versión que se está viendo y tras cada una la pantalla vuelve a leer del servidor. «Hacer efectivo» queda deshabilitado hasta que la Nacional esté aprobada y con su pago registrado; «cancelar» solo se ofrece para una solicitud pendiente sin pago, y pide motivo. El pago se registra en T5-4.

**Aranceles y pago de licencias (T5-4):**
- **Aranceles:** `/admin/temporadas/{temporadaId}/aranceles`, enlazada desde el panel, configura el importe de cada tipo de licencia (§12). El importe admite hasta dos decimales y debe ser mayor que cero; el primer alta no envía versión y un cambio envía la que se está viendo. El arancel se congela en cada licencia al registrarla.
- **Pago:** en la pantalla de licencias se registra el pago completo de una licencia vigente o de una solicitud de cambio en curso, con la fecha (no futura) y el comprobante. El archivo se sube a `/api/admin/deportistas/{id}/comprobantes-pago` (circuito privado, idempotente por clave) y luego se registra el pago con el id devuelto; un reintento tras un fallo reutiliza la misma clave y los mismos bytes, y no vuelve a subir un comprobante ya guardado. El comprobante no se muestra en ninguna pantalla.
- **Límite del archivo:** el cliente usa 5 MB como referencia (el valor por defecto de `documentos.carga.max-bytes`); la autoridad es el servidor, que responde 413 por encima del suyo.

**Resumen económico y transferencias (T5-5):**
- **Pantalla:** `/admin/temporadas/{temporadaId}/transferencias`, enlazada desde el panel, muestra los cuatro totales de §13 tal como los calcula el servidor (no se recalcula nada en el cliente) y una fila por licencia con su estado: `COBRO_PENDIENTE`, `TRANSFERENCIA_PENDIENTE` o `TRANSFERIDA`. El filtro por estado se resuelve sobre la misma respuesta, sin otra consulta.
- **Registrar:** solo para una licencia pagada y sin marca vigente; pide la fecha (no futura ni anterior al pago) y una nota opcional. No se sube ningún archivo.
- **Anular:** solo para una marca vigente; envía la versión que se está viendo y un motivo obligatorio. La anulada se conserva en el historial y la licencia admite una marca nueva.
- **Corrección de `pendienteCobro`:** durante un cambio de Federativa a Nacional, una Nacional pendiente sin pago ya no suma al adeudado (antes se contaban las dos licencias y el total duplicaba lo que realmente se cobra si el cambio se hace efectivo). Sigue figurando en el detalle como `COBRO_PENDIENTE` y entra en el total cuando rige.
- **Importe del cambio por separado (U22-6, decisión 2026-12-12):** el resumen agrega `pendienteCambio`, la suma de las solicitudes de cambio a Nacional todavía en `PENDIENTE_REEMPLAZO` y sin pago. Se identifica aparte, sin duplicar la deuda de la licencia vigente y sin ocultar el importe del cambio; al pagarse deja de ser pendiente y pasa a `recaudado`. La pantalla de transferencias lo muestra en su propia tarjeta con una nota. Es un campo agregado: no cambia ni quita ninguno de los existentes.

**Presentación del apto físico (T5-6):** la ficha de empadronamiento incluye la sección «Presentación del apto físico» sobre las rutas de §12 (`…/apto-presentacion`). Se muestra solo cuando el trámite existe. Permite abrir la presentación (exige empadronamiento confirmado y un apto vigente y aprobado), marcarla como lista (fija el apto preparado), volver a pendiente y registrar la presentación, con confirmación porque `PRESENTADO` es terminal. Cada escritura envía la versión que se está viendo y después se vuelve a leer del servidor. La sección muestra los datos del profesional que ya guardó el servidor (solo ADMIN) y nunca ofrece el documento. La aprobación médica del apto sigue siendo del documento, no de este paso.

**Validación de cierre de U22-5 (T5-7):** `frontend/e2e/empadronamiento-admin.real.spec.ts` recorre contra el backend real (base PostgreSQL descartable, bandera de empadronamiento encendida solo ahí con `E2E_EMPADRONAMIENTO`, correo institucional ficticio) los aranceles, el panel, la licencia con pago y comprobante privado, el cambio a Nacional hasta hacerlo efectivo, la ficha con la compuerta del checklist y el apto, y el resumen económico con registro y anulación de transferencias. En cada pantalla verifica un único `h1`, nombre accesible en cada control, ausencia de desborde horizontal a 375 px, que Escape cierre los diálogos devolviendo el foco al botón que los abrió y que el teclado no salga de un diálogo abierto. No hay motor automático de accesibilidad (axe) ni lector de pantalla: es una verificación de lo esencial, no una auditoría completa. El comprobante nunca se lee desde una pantalla.

**Portal familiar de empadronamiento (U22-6, T6-1 a T6-4):** la sección «Empadronamiento federativo» de la ficha familiar muestra, solo
lectura, el estado del trámite, el checklist federativo (cumplido, pendiente, observado, vencido, en revisión o no aplica) y las licencias
de la temporada con su importe congelado y el estado del pago, leídos de `GET /api/familia/deportistas/{id}/temporadas/{id}/empadronamiento`
(contrato y datos que no viajan en `U22-EMPADRONAMIENTO.md` §7). Reutiliza el selector de temporada y los circuitos existentes (documentos,
apto, contacto y corrección de datos); con la bandera apagada la sección no aparece. Desde U9-BIS la sección también permite cargar la solicitud de licencia y el certificado WADA que pide el checklist de esa temporada (`DOCUMENTOS.md`, «Revisión de la solicitud de licencia y del certificado WADA»). No se informa ningún total: el importe de una solicitud
de cambio a Nacional se ve aparte, sin sumarlo a la licencia vigente.

