# Fase 6 — Competencias (descubrimiento y diseño)

Estado: **implementada (F6-1 a F6-7); reglas aprobadas el 2026-12-14.** `COMPETENCIAS_HABILITADAS=false` por defecto; sin despliegue ni activación (§11). Alcance: exclusivamente Patín Carrera Banfield San Pedro. Fuera de esta fase: pagos por competencia, notificaciones externas, selección de distancias y generación de listas de buena fe.

## 1. Lo ya decidido

| Fuente | Regla |
| --- | --- |
| RF-15 | ADMIN crea la competencia: nombre, tipo (`APM`/`NACIONAL`), lugar, fecha y límite de confirmación, no posterior a la fecha |
| RF-16 | FAMILIA responde `PARTICIPA`/`NO_PARTICIPA` por deportista vinculado y puede cambiar hasta el límite; después solo ADMIN. Una respuesta vigente |
| RF-17 | ADMIN ve confirmados, no participan y sin responder; los totales coinciden con los convocados |
| D1, D3 | La convocatoria es explícita y materializa filas `SIN_RESPONDER`; «convocar todos los activos» también. Sin fila no hay respuesta |
| D7 | Competencia: `BORRADOR`, `ABIERTA`, `CERRADA`, `FINALIZADA`, `CANCELADA` |
| `docs/TEMPORADAS.md` | Un `SUSPENDIDO` no puede ser convocado |
| RNF-11, RNF-14, RNF-15 | Una inscripción por deportista/competencia; OpenAPI en la misma entrega; portal usable a 360 px |

## 2. Relevamiento previo a la fase

Situación antes de implementar; se conserva como contexto.

### 2.1 Esquema (V1)

`competencia` (escuela, temporada, nombre, tipo, lugar, fecha, `fecha_limite_confirmacion`, descripción, estado, creador) e `inscripcion_competencia` (estado, `convocado_en`, `fecha_respuesta`, `respondido_por`, `observaciones`, única por competencia y deportista), con FK por escuela y disparadores de `actualizado_en`. `plantilla_lbf` y `exportacion_lbf` ya existen para la Fase 7.

Al relevar (antes de F6-1) no había entidades, servicios, endpoints ni pantallas de competencias.

Falta, en una migración nueva (`V41`):

- `version` para concurrencia optimista en ambas tablas;
- historial de respuestas y de estados (quién, cuándo, valor anterior y nuevo, observación);
- marca de desconvocatoria con motivo (R3);
- `backend/ops/postgresql/autorizar-runtime-f6.sql`: los scripts de `backend/ops/postgresql` no otorgan permisos al rol de ejecución sobre estas tablas.

Atención: la restricción `ck_competencia_limite` compara `fecha_limite_confirmacion::date`, que depende de la zona horaria de la sesión. Un límite la noche del día de la carrera puede violarla en UTC. La validación debe hacerse en la zona de la escuela y la restricción probarse (o reemplazarse en `V41`).

### 2.2 Infraestructura reutilizable

| Necesidad | Se reutiliza |
| --- | --- |
| Alcance familiar | `FamiliaDeportistaRepository` (`deportistaEnAlcance`, autorización en el `WHERE`, `404` uniforme) y revalidación de sesión |
| Plantel convocable | `DeportistaTemporada` y el listado de plantel (`FilaPlantel`, sin DNI) |
| Panel con totales y paginación | Patrón de `empadronamiento/panel` |
| Concurrencia | `version` + `EDICION_DESACTUALIZADA` (V7–V11) y `LockTimeoutTransaccion` |
| Historial | Patrón de V31/V32 |
| Errores, auditoría, contrato | `ExcepcionNegocio`, `AuditoriaService`, `OpenApiConfig.RUTAS` |
| Activación | Bandera al estilo U22: `COMPETENCIAS_HABILITADAS=false` |
| Frontend | Módulos `features/admin-*` y `features/familia`, CSRF y E2E reales existentes |

Documentos y Storage no intervienen.

## 3. Circuito

1. **Crear.** ADMIN crea la competencia en una temporada. Queda en `BORRADOR`, invisible para las familias.
2. **Convocar.** ADMIN elige deportistas o «todos los activos». La acción masiva informa a quién salteó y por qué (sin fila de temporada, inactivo, suspendido). Repetirla no duplica.
3. **Publicar.** `BORRADOR` → `ABIERTA`, con **al menos un convocado**. La ven las familias con convocados.
4. **Responder.** La familia responde por cada deportista convocado hasta el límite, en hora de Argentina y validado en el servidor.
5. **Consolidar.** ADMIN ve totales, detalle, advertencias de licencia y apto, y puede registrar respuestas mientras la competencia esté `ABIERTA`.
6. **Cerrar.** `ABIERTA` → `CERRADA` (lista definitiva, sin cambios) → `FINALIZADA`. `CANCELADA` conserva todo; nada se borra.

### Integración futura con la lista de buena fe (no se implementa ahora)

La Fase 7 leerá las inscripciones `PARTICIPA` de una competencia `CERRADA` y unirá `deportista` (nombre, DNI, nacimiento), `deportista_temporada` de la temporada de la competencia (número, categoría) y la licencia. La Fase 6 solo debe garantizar competencia ligada a temporada, tipo `APM`/`NACIONAL` y un estado que fije la lista. No se copian datos personales en la inscripción. Fase 7 utiliza siempre Intermedia para Nacional, con todas las divisionales juntas y las funciones del modelo oficial.

## 4. Reglas aprobadas (2026-12-14)

| ID | Regla |
| --- | --- |
| R1 | Se convoca a un deportista activo con fila `ACTIVO` en la temporada de la competencia |
| R2 | La falta de licencia o apto vigente **no impide** convocar ni confirmar, pero muestra una advertencia a ADMIN. Confirmar participación no equivale a estar habilitado para competir |
| R3 | En `BORRADOR` se quita libremente. Publicada, la desconvocatoria exige motivo, queda en el historial y conserva la respuesta |
| R4 | Ven la competencia solo las familias con convocados (ajusta RF-15) |
| R5 | Pasado el límite, solo ADMIN modifica respuestas, con observación obligatoria, mientras la competencia siga `ABIERTA`. El límite se puede extender |
| R5-bis | Una competencia `CERRADA` conserva su listado definitivo: no admite modificaciones |
| R6 | Publicada, se editan nombre, lugar, fecha y límite; no tipo ni temporada. Las respuestas se conservan y los cambios se muestran claramente |
| R7 | La familia solo responde si participa; no elige pruebas, distancias ni categoría |
| R8 | Sin costo ni pagos por competencia |
| R9 | Sin notificaciones externas; el portal muestra lo pendiente |
| R10 | Personas no deportistas en la LBF: se define en la Fase 7 con las plantillas |
| R11 | El límite usa `America/Argentina/Buenos_Aires` y lo valida el servidor |

### Supuestos de implementación

No son reglas pedidas; se pueden cambiar.

- Publicar exige un límite futuro.
- ADMIN puede registrar una respuesta antes o después del límite, y la observación es obligatoria en ambos casos. Dos respuestas seguidas de ADMIN no pueden repetir el mismo texto; la respuesta de la familia borra la observación vigente (queda en el historial).
- Cancelar exige motivo; se cancela desde `BORRADOR`, `ABIERTA` o `CERRADA`. `FINALIZADA` solo desde `CERRADA`.
- Cerrar es una acción manual de ADMIN, posible también antes del límite (la pantalla pide confirmación).
- Una competencia `CERRADA`, `FINALIZADA` o `CANCELADA` no se edita ni se reabre.
- La descripción se edita como el nombre y el lugar. La temporada no cambia si ya hay convocados.
- Volver a convocar recupera la respuesta anterior, que queda visible en el historial.
- La familia ve «ya no está convocado», sin el motivo interno.

## 5. Unidades ODD

Cada unidad se integra sola, con la bandera apagada, pruebas de autorización y OpenAPI.

| Unidad | Contenido | Verificación principal |
| --- | --- | --- |
| `f6-1-competencia` | `V41`, permisos del runtime, alta, edición, listado y detalle ADMIN en `BORRADOR` | Migración sobre PostgreSQL real, límite y zona horaria, rol restringido |
| `f6-2-convocatoria` | Convocar (individual y masivo), desconvocar, publicar, cerrar, finalizar, cancelar | Idempotencia, concurrencia, exclusiones informadas |
| `f6-3-respuesta-familia` | Lectura y respuesta del portal | Aislamiento entre familias, límite, sesión revocada |
| `f6-4-consolidado` | Totales, filtros, respuesta por ADMIN, historial | Totales contra convocados, sin DNI en listados |
| `f6-5-panel-admin` | Pantallas ADMIN | E2E real |
| `f6-6-portal-familia` | Pantalla familiar mobile-first | E2E a 360 px |
| `f6-7-cierre` | E2E integral, accesibilidad, documentación, activación | Suites completas una vez |

## 6. F6-1: contrato HTTP y V41

Solo ADMIN; CSRF en las escrituras. Bandera `COMPETENCIAS_HABILITADAS` (`false`): apagada, las escrituras responden
`503 COMPETENCIAS_DESHABILITADAS` y las lecturas siguen disponibles.

| Ruta | Detalle |
| --- | --- |
| `GET /api/admin/competencias` | Filtros `temporadaId`, `estado`, `tipo`; `incluirConvocatoria`; `page`, `size`. Orden: fecha descendente, nombre |
| `POST /api/admin/competencias` | `201` con `Location`; nace en `BORRADOR` |
| `GET /api/admin/competencias/{id}` | Detalle |
| `PUT /api/admin/competencias/{id}` | Reemplazo completo en `BORRADOR` o `ABIERTA` con `versionEsperada` |

Cuerpo: `temporadaId`, `nombre` (180), `tipo` (`APM`/`NACIONAL`), `lugar` (180), `fecha` (`AAAA-MM-DD`),
`fechaLimiteConfirmacion` (ISO-8601 con desplazamiento; se guarda con microsegundos) y `descripcion` (opcional, 2000).
Respuesta: esos campos más `id`, `temporadaAnio`, `estado` y `version` (cadena).

Con `incluirConvocatoria=true` cada fila del listado suma `convocatoria`: `{convocados, participa, noParticipa, sinResponder,
desconvocados}`, los mismos totales del consolidado (§9) calculados por la misma sentencia, una sola vez para toda la página.
Sin el parámetro el campo no viaja y no se hace ninguna consulta más (9-BIS U10).

Errores propios: `400 VALIDACION` (límite posterior a la fecha en hora de Argentina, o fechas fuera de 2020–2100),
`404 COMPETENCIA_NO_ENCONTRADA`, `404 TEMPORADA_NO_ENCONTRADA`, `409 EDICION_DESACTUALIZADA`,
`409 COMPETENCIA_NO_EDITABLE`, `409 COMPETENCIA_CON_CONVOCADOS` (cambio de temporada) y `409 CONFLICTO_CONCURRENCIA`.

`V41` prepara toda la fase:

- `version`, `actualizado_por` en `competencia` e `inscripcion_competencia`; `publicada_en`, `motivo_cancelacion`,
  `motivo_cambio`; `desconvocado_en` y `motivo_desconvocatoria` (la fila y la respuesta se conservan).
- `ck_competencia_limite` compara en `America/Argentina/Buenos_Aires`.
- `competencia_historial` (una fila por campo cambiado) e `inscripcion_competencia_historial` (`CONVOCADA`,
  `DESCONVOCADA`, `RECONVOCADA`, `RESPUESTA`), escritos por triggers e inmutables. Nada se borra.
- La base exige: transiciones permitidas sin cambios de datos en la misma escritura, `version + 1`, al menos un convocado al
  publicar, tipo y temporada fijos tras publicar, motivo al desconvocar publicada, respuestas solo en `ABIERTA` (familia
  dentro del plazo; ADMIN con observación) y listado inmutable en `CERRADA`, `FINALIZADA` y `CANCELADA`.
- Queda a cargo del servicio (unidades siguientes): elegibilidad R1, vínculo familiar, límite futuro al publicar y no dejar
  una competencia publicada sin convocados.

`V42` registra si cada nueva desconvocatoria ocurrió después de publicar, bajo el bloqueo de la competencia. Así la
visibilidad no depende del inicio de las transacciones. Conserva la respuesta y el historial; al reconvocar se limpia la
marca. Para desconvocatorias anteriores a `V42`, se conserva la comparación histórica de fechas: no es posible reconstruir
con certeza el orden real de las operaciones concurrentes. No requiere nuevas concesiones al runtime.

Permisos del runtime: `backend/ops/postgresql/autorizar-runtime-f6.sql`, después de `V41`.

## 7. F6-2: contrato HTTP (convocatoria y estados)

Mismas condiciones que §6. Todas las rutas cuelgan de `/api/admin/competencias/{id}`; las versiones viajan como cadena.

| Ruta | Detalle |
| --- | --- |
| `GET …/candidatos` | Deportistas de la escuela, paginados: `elegible`, `motivo` (`DEPORTISTA_INACTIVO`, `SIN_TEMPORADA`, `ESTADO_INACTIVO`, `ESTADO_SUSPENDIDO`) y `convocado`. Sin DNI |
| `GET …/convocatorias` | Convocados vigentes: `id`, `deportistaId`, nombre, `estado`, `convocadoEn`, `fechaRespuesta`, `version` |
| `POST …/convocatorias` | `{deportistaIds}` (1–500). Responde `convocados`, `reconvocados`, `yaConvocados`, `omitidos` (con `motivo`) |
| `POST …/convocatorias/todos` | Sin cuerpo; la misma respuesta. Idempotente |
| `POST …/convocatorias/{convocatoriaId}/desconvocar` | `{versionEsperada, motivo}`; `motivo` obligatorio en `ABIERTA` |
| `POST …/publicar`, `…/cerrar`, `…/finalizar` | `{versionEsperada}` de la competencia |
| `POST …/cancelar` | `{versionEsperada, motivo}` |
| `GET …/historial` | Paginado, lo más reciente primero: `campo`, `valorAnterior`, `valorNuevo`, `motivo`, `version`, `ocurridoEn` |

`PUT` admite además `motivoCambio` (opcional, 500); publicada no cambia `tipo` ni `temporadaId`.

Errores: `404 DEPORTISTA_NO_ENCONTRADO` (no se convoca a nadie), `404 CONVOCATORIA_NO_ENCONTRADA`,
`409 COMPETENCIA_NO_EDITABLE` (`CERRADA`, `FINALIZADA`, `CANCELADA`), `409 TRANSICION_NO_PERMITIDA`,
`409 COMPETENCIA_SIN_CONVOCADOS` (publicar, o quitar el último de una publicada), `409 FECHA_LIMITE_VENCIDA`,
`409 CAMPO_NO_EDITABLE`, `409 CONVOCATORIA_NO_VIGENTE`, además de los de §6.

Supuestos de F6-2:

- «Convocar todos» (y la selección) vuelve a convocar a los desconvocados elegibles y los informa en `reconvocados`.
- Convocar no pide versión: es idempotente.
- `motivoCambio` no puede repetir el del cambio inmediato anterior (`400 VALIDACION`): `V41` lo descartaría.
- R1 se evalúa al convocar; publicar no vuelve a evaluarlo para los ya convocados.

## 8. F6-3: contrato HTTP (portal de familia)

Solo FAMILIA; CSRF en la escritura; `Cache-Control: no-store`. Con la bandera apagada las lecturas responden
`habilitado: false` sin datos y la escritura `503 COMPETENCIAS_DESHABILITADAS`.

| Ruta | Detalle |
| --- | --- |
| `GET /api/familia/competencias` | `{habilitado, contenido, pagina, tamanio, totalElementos, resumen}`; `situacion` (opcional), `page`, `size`. Sin `situacion`: todas, por fecha descendente y nombre |
| `GET /api/familia/competencias/{id}` | `{habilitado, competencia}` |
| `PUT /api/familia/competencias/{id}/deportistas/{deportistaId}/respuesta` | `{respuesta: PARTICIPA\|NO_PARTICIPA, versionEsperada}`; devuelve el deportista actualizado |

Competencia: `id`, `temporadaAnio`, `nombre`, `tipo`, `lugar`, `fecha`, `fechaLimiteConfirmacion`, `descripcion`, `estado`,
`deportistas` (solo propios: `deportistaId`, `nombre`, `apellido`, `respuesta`, `convocado`, `puedeResponder`, `version`) y
`cambios` (posteriores a la publicación, lo más reciente primero: `campo`, `valorAnterior`, `valorNuevo`, `ocurridoEn`).
Sin observaciones, motivos, autores, DNI, licencia ni apto.

### Situación y resumen (9-BIS U10)

Cada competencia visible cae en una sola situación, mirando a todos los deportistas propios convocados. El filtro se aplica
antes de paginar y `totalElementos` corresponde al filtro.

| `situacion` | Qué incluye | Orden |
| --- | --- | --- |
| `PENDIENTES` | Falta al menos una respuesta que la familia todavía puede dar, aunque un hermano ya haya respondido | Vence antes, primero |
| `RESPONDIDAS` | No falta ninguna y todavía se pueden cambiar | Fecha más próxima |
| `CERRADAS` | Ya no admite respuestas y la fecha no pasó: plazo vencido, cerrada, cancelada o sin convocados vigentes | Fecha más próxima |
| `HISTORIAL` | Finalizada o con la fecha pasada (hora de Argentina) | Más reciente primero |

`resumen` cuenta todas las competencias visibles, con o sin filtro: `{pendientes, respondidas, cerradas, historial,
respuestasPendientes}`. `respuestasPendientes` cuenta deportistas: dos hermanos sin responder la misma competencia son dos,
igual que las tareas de `GET /api/familia/pendientes` ([INICIOS.md](INICIOS.md)). Con la bandera apagada no viaja. Los
campos y el parámetro son aditivos: un cliente anterior los ignora.

**Deportista inactivo:** una convocatoria existente se puede responder aunque el deportista esté dado de baja, mientras
sigan activos el vínculo y la familia, la convocatoria esté vigente, la competencia `ABIERTA` y el plazo sin vencer. No
recibe convocatorias nuevas (`DEPORTISTA_INACTIVO`). El alcance y la condición para responder se definen una sola vez, en
`ConvocatoriasFamilia`, y los usan el listado, el detalle, la respuesta y el inicio.

Errores de la respuesta: `404 COMPETENCIA_NO_ENCONTRADA` (único para todo lo que está fuera del alcance),
`409 COMPETENCIA_NO_EDITABLE` (ya no está `ABIERTA`), `409 CONVOCATORIA_NO_VIGENTE`, `409 FECHA_LIMITE_VENCIDA`,
`409 EDICION_DESACTUALIZADA` y `409 CONFLICTO_CONCURRENCIA`.

Supuestos de F6-3:

- Ven la competencia las familias con un deportista convocado o desconvocado **después** de publicar (`convocado: false`);
  quitarlo en `BORRADOR` no deja rastro para la familia.
- Repetir la respuesta vigente no escribe ni cambia la versión.

## 9. F6-4: contrato HTTP (consolidado, respuesta ADMIN, historial)

Solo ADMIN; CSRF en la escritura. Rutas bajo `/api/admin/competencias/{id}`. Con la bandera apagada las lecturas siguen
disponibles.

| Ruta | Detalle |
| --- | --- |
| `GET …/consolidado` | `respuesta` (opcional), `desconvocados` (`false`), `page`, `size`. Orden: apellido, nombre |
| `PUT …/convocatorias/{convocatoriaId}/respuesta` | `{respuesta: PARTICIPA\|NO_PARTICIPA, observacion, versionEsperada}`; devuelve la fila |
| `GET …/convocatorias/{convocatoriaId}/historial` | Paginado, lo más reciente primero: `evento`, `estadoAnterior`, `estadoNuevo`, `actorId`, `actorRol`, `observacion`, `ocurridoEn` |

El consolidado devuelve `competenciaId`, `estado`, `version`, `totales` (`convocados` = `participa` + `noParticipa` +
`sinResponder`; `desconvocados` aparte, sin integrar ningún total) y `filas` paginadas: `id`, `deportistaId`, `nombre`,
`apellido`, `respuesta`, `convocado`, `convocadoEn`, `fechaRespuesta`, `respondidoPor` (rol), `observacion`,
`desconvocadoEn`, `motivoDesconvocatoria`, `version`, `advertencias`. Sin DNI. Totales, filas y advertencias salen de una
misma foto; los totales no dependen del filtro y son los que el panel muestra al confirmar el cierre.

`advertencias` (también en `…/candidatos`) se calculan al leer y nunca bloquean:

| Valor | Regla |
| --- | --- |
| `SIN_LICENCIA_VIGENTE` | No hay licencia `VIGENTE` y `APROBADA` compatible en la temporada de la competencia |
| `SIN_APTO_VIGENTE` | El apto de esa temporada no está aprobado, o la fecha de la competencia cae fuera del año de la temporada |
| `DEPORTISTA_INACTIVO`, `SIN_TEMPORADA`, `ESTADO_INACTIVO`, `ESTADO_SUSPENDIDO` | Situación actual según R1 (a lo sumo una) |

**Matriz interna de licencias** (pendiente de confirmar con los requisitos federativos de 2027).
Solo se considera la temporada de la competencia, aunque otra esté activa. El aviso es exclusivo de ADMIN
y no impide convocar ni confirmar.

| Licencia aprobada y vigente en esa temporada | APM | Nacional |
| --- | --- | --- |
| Federativa, incluso con cambio a Nacional pendiente | Sin aviso | Aviso |
| Nacional | Sin aviso | Sin aviso |
| Ninguna (ausente, vencida, reemplazada, cancelada o sin aprobar) | Aviso | Aviso |

Una solicitud de reemplazo no sustituye a la licencia anterior mientras esta siga vigente.

Errores de la respuesta: `400 VALIDACION` (falta la observación o repite la vigente), `404 COMPETENCIA_NO_ENCONTRADA`,
`404 CONVOCATORIA_NO_ENCONTRADA`, `409 COMPETENCIA_NO_EDITABLE` (no está `ABIERTA`), `409 CONVOCATORIA_NO_VIGENTE`,
`409 EDICION_DESACTUALIZADA`, `409 CONFLICTO_CONCURRENCIA` y `503 COMPETENCIAS_DESHABILITADAS`.

En `CERRADA`, `FINALIZADA` y `CANCELADA` respuestas y convocatorias no cambian; las advertencias siguen siendo las del
momento de la lectura.

`autorizar-runtime-f6.sql` suma la lectura de `licencia`: hay que volver a aplicarlo.

## 10. F6-5 a F6-7: pantallas y verificación integral

| Pantalla | Ruta |
| --- | --- |
| Listado, alta y detalle ADMIN (convocatoria, estados, consolidado, historial) | `/admin/competencias`, `/admin/competencias/nueva`, `/admin/competencias/{id}` |
| Portal de familia (tarjeta de inicio y menú «Competencias» inferior en móvil, lateral en escritorio; solo con familia vinculada y módulo habilitado para el menú) | `/familia/competencias` |

Desde 9-BIS U10, las pantallas conservan su contexto en la dirección y ordenan el trabajo por etapas:

- **Listado:** `temporada`, `estado`, `tipo` y `pagina` viajan en la dirección; abrir una competencia y volver los conserva.
  Cada fila muestra convocados, participantes, no participantes y sin responder (`incluirConvocatoria=true`).
  Una competencia abierta con el límite cumplido se marca «Límite vencido».
- **Detalle:** cabecera con etapa y próximo paso, resumen de respuestas y secciones Convocar (solo en borrador o abierta),
  Inscripciones, Lista de buena fe e Historial. `pestana`, `respuesta`, `desconvocados` y `pagina` viajan en la dirección.
  Cada número del resumen abre el listado filtrado.
- **Confirmaciones:** convocar a todos siempre se confirma; convocar seleccionados se confirma si la competencia ya está
  publicada, porque las familias lo ven enseguida. Antes de finalizar se informa si hay una lista confirmada, sin impedirlo.
- **Portal de familia:** cuatro secciones (Pendientes, Respondidas, Cerradas e Historial) con las cantidades de `resumen`.
  `situacion` y `pagina` viajan en la dirección. Una competencia sigue pendiente hasta que se responde por cada hermano; al
  completarla pasa a Respondidas y la pantalla lo dice.
- **Una sola cuenta:** el menú, la tarjeta del inicio y las secciones leen la misma consulta
  (`situacion=PENDIENTES&page=0&size=3`); si el listado trae números más nuevos, esa consulta se repite. La tarjeta muestra las tres que vencen antes y el total real, sin límite de 50.

`frontend/e2e/competencias.real.spec.ts` recorre el circuito completo contra el backend real: alta, convocatoria con
advertencias, publicación, respuesta familiar a 360 px, totales, corrección con observación, desconvocatoria con motivo,
cierre con confirmación de totales y lectura familiar de la lista cerrada. Comprueba además axe (WCAG 2.1 A/AA), teclado en
los diálogos, foco tras publicar y desconvocar, y en el portal ausencia de scroll horizontal y objetivos táctiles de 44 px.
La revisión con lector de pantalla no está hecha.

En CI corre en el shard 2 (roles de base separados, por lo que ejercita `autorizar-runtime-f6.sql`). La bandera se enciende
solo en la base descartable de E2E (`E2E_COMPETENCIAS`, apagada en el shard 3).

## 11. Activación (no realizada)

Activar es una decisión del responsable. En orden:

1. Aplicar las migraciones hasta `V42` con el paso de migración separado (en producción el proceso web no ejecuta Flyway) y desplegar el código
   con la bandera apagada.
2. Aplicar `backend/ops/postgresql/autorizar-runtime-f6.sql` como `banfield_schema_owner` (es repetible).
3. Recién entonces definir `COMPETENCIAS_HABILITADAS=true` y reiniciar el backend.
4. Comprobar con una competencia en `BORRADOR` (invisible para las familias).

Para retirar el módulo, volver la bandera a `false`: las escrituras responden `503`, las lecturas ADMIN siguen disponibles,
el portal informa que no está disponible y no se borra ningún dato.
