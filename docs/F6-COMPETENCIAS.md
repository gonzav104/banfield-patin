# Fase 6 — Competencias (descubrimiento y diseño)

Estado: **PROPUESTA, sin aprobar.** No hay código ni migraciones de esta fase. Las reglas de §4 requieren respuesta del responsable antes de implementar. Alcance: exclusivamente Patín Carrera Banfield San Pedro.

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

## 2. Lo disponible

### 2.1 Esquema (V1)

`competencia` (escuela, temporada, nombre, tipo, lugar, fecha, `fecha_limite_confirmacion`, descripción, estado, creador) e `inscripcion_competencia` (estado, `convocado_en`, `fecha_respuesta`, `respondido_por`, `observaciones`, única por competencia y deportista), con FK por escuela y disparadores de `actualizado_en`. `plantilla_lbf` y `exportacion_lbf` ya existen para la Fase 7.

No hay entidades, servicios, endpoints ni pantallas de competencias.

Falta, en una migración nueva (`V41`):

- `version` para concurrencia optimista en ambas tablas;
- historial de respuestas y de estados (quién, cuándo, valor anterior y nuevo, observación);
- marca de desconvocatoria con motivo, según R3;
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

## 3. Circuito propuesto

1. **Crear.** ADMIN crea la competencia en una temporada. Queda en `BORRADOR`, invisible para las familias.
2. **Convocar.** ADMIN elige deportistas o «todos los activos». La acción masiva informa a quién salteó y por qué (sin fila de temporada, inactivo, suspendido). Repetirla no duplica.
3. **Publicar.** `BORRADOR` → `ABIERTA`, con al menos un convocado (supuesto). Las familias la ven.
4. **Responder.** La familia ve sus deportistas convocados y responde por cada uno. El límite se valida en el servidor por hora, sin depender de que alguien cierre la competencia.
5. **Consolidar.** ADMIN ve totales y detalle, y puede cargar o corregir respuestas con observación.
6. **Cerrar.** `ABIERTA` → `CERRADA` (lista definitiva) → `FINALIZADA`. `CANCELADA` conserva todo; nada se borra.

### Integración futura con la lista de buena fe (no se implementa ahora)

La Fase 7 leerá las inscripciones `PARTICIPA` de una competencia `CERRADA` y unirá `deportista` (nombre, DNI, nacimiento), `deportista_temporada` de la temporada de la competencia (número, categoría) y la licencia. La Fase 6 solo debe garantizar competencia ligada a temporada, tipo `APM`/`NACIONAL` y un estado que fije la lista. No se copian datos personales en la inscripción. La variante Federados/Intermedia y la columna «función» se definen en la Fase 7, con las plantillas a la vista.

## 4. Decisiones pendientes del responsable

| ID | Pregunta | Recomendación |
| --- | --- | --- |
| R1 (O7) | ¿Quién puede ser convocado? | Deportista activo con fila `ACTIVO` en la temporada de la competencia |
| R2 | ¿La falta de licencia o apto vigente impide convocar o confirmar? | No impide; se avisa solo a ADMIN. Bloquear sería una regla nueva |
| R3 (O6) | ¿Se puede quitar un convocado? | En `BORRADOR`, libre. Publicada, «desconvocar» con motivo, sin borrar la respuesta |
| R4 | ¿Quién ve la competencia? RF-15 dice «las familias vinculadas» | Solo las familias con convocados (coherente con D3) |
| R5 | Pasado el límite, ¿qué se puede? | La familia no cambia nada; ADMIN sí, con observación obligatoria; el límite se puede extender |
| R6 | ¿Qué se edita una vez publicada? | Nombre, lugar, fecha y límite, con auditoría; tipo y temporada no. Las respuestas se conservan |
| R7 | ¿La familia elige pruebas, distancias o categoría? | No: solo participa o no |
| R8 | ¿Hay costo de inscripción o pago por competencia? | Fuera de alcance |
| R9 | ¿Hacen falta avisos (correo, WhatsApp) al convocar o al vencer? | No en el MVP; el portal muestra lo pendiente |
| R10 | ¿La LBF incluye personas que no son deportistas (delegado, entrenador)? | Responder con las plantillas; si incluye, se resuelve en la Fase 7 sin tocar la inscripción |

## 5. Unidades ODD propuestas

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
