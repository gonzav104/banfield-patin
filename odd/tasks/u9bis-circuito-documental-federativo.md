# U9-BIS · Circuito documental federativo (solicitud de licencia y certificado WADA)
Ramas: `feat/9bis-u9bis-revision-federativa` (ADMIN) y `feat/9bis-u9bis-carga-federativa` (FAMILIA) · PR apilados sobre `main` · estrategia `auto-chain` · pruebas: `npm test` (Vitest) y E2E reales en CI · ruta: inline.

## Specs
- S1 · FAMILIA: «Cargar ambos documentos cuando correspondan.» «Consultar su estado.» «Visualizar observaciones y vencimientos.» «Reemplazar documentos observados o vencidos según las reglas existentes.» «Acceder directamente desde los requisitos pendientes del checklist.»
- S2 · ADMIN: «Incorporar ambos documentos a la bandeja de revisión.» «Permitir visualizarlos, aprobarlos y observarlos.» «Registrar las fechas de emisión y vencimiento del WADA.» «Mantener el historial y la auditoría.» «Actualizar los estados del checklist después de cada operación.»
- S3 · Reglas: «Reutilizar las reglas federativas ya aprobadas.» «Respetar la vigencia real del WADA.» «Solicitar únicamente los documentos que correspondan según edad, licencia y temporada.» «No modificar los requisitos existentes sin autorización.»
- S4 · Seguridad: «Reutilizar el circuito de almacenamiento privado, antivirus y validación documental.» «Mantener permisos, aislamiento, privacidad y feature flags.» «No duplicar lógica existente en el backend.» «Preservar los mecanismos de control de concurrencia.»
- S5 · Verificación: «Auditar primero las capacidades existentes del backend y frontend.» «Comprobar si existen otros requisitos del checklist que tampoco puedan resolverse desde la aplicación.» «Incorporar pruebas integrales del circuito completo, desde la carga familiar hasta la aprobación administrativa y actualización del checklist.» «Mantener el sistema de diseño de U9, responsive y accesibilidad.»
- S6 · Límites: «Si necesitás ampliar contratos backend, permisos o migraciones, presentame previamente la propuesta y su impacto.» «Autorizo implementación, commits y publicación de los PR independientes dentro de los contratos existentes.» «Dejá disponible una demo navegable para mi revisión.» «No integres U9-BIS sin mi aprobación.» «No avances con U10.» «No actives banderas, no despliegues ni inicies Fase 10.»

## Tasks
- [x] T1 · S2 S3 S4 · revisión ADMIN de los dos documentos, fechas y vencimiento del WADA, checklist · inline · `764022c` · PR #173
- [x] T2 · S1 S3 S4 · carga familiar desde el empadronamiento, estado, observaciones, vencimiento y nueva versión · inline · `f1f7807` · PR #174
- [x] T3 · S5 · E2E real del circuito completo y documentación · inline · `f1f7807`, `0b157ab`
- [x] T4 · S5 S6 · demo, verificación independiente, RDD y CI · inline · `d8b472b`

## Log
### L1 — 2026-12-23 — Pedido
Aprobación de U9 y autorización de #170 → #171 → #172. «Una vez completado, comenzá una unidad independiente: U9-BIS — Circuito documental federativo. Considero bloqueante para producción que el checklist federativo no pueda completarse íntegramente desde la aplicación. Objetivo: incorporar las funcionalidades faltantes para la solicitud de licencia y el certificado WADA.» El resto del pedido está textual en S1 a S6.

### L2 — 2026-12-23 — Auditoría
- **Ya existe en el backend:** la carga familiar de ambos tipos (`POST /api/familia/deportistas/{id}/documentos`), la revisión ADMIN con las fechas del WADA, la descarga auditada, la bandeja de pendientes y el checklist con vigencia real. No hace falta ampliar contratos.
- **Faltaba en el frontend:** la familia no podía cargarlos; ADMIN los veía sin poder decidir ni registrar fechas.
- **Reemplazo:** `POST …/reemplazo` solo admite DNI y apto (código, `ck_operacion_predecesor_tipo` y trigger de V17). Para estos dos tipos la regla vigente es la unicidad por serie: se admite una carga nueva y el checklist toma el mejor estado. Se usa ese camino. El anterior queda en el historial, no encadenado como predecesor.
- **Quién decide si corresponde:** el checklist del servidor. WADA solo con 17 años al 31/12 de la temporada; la solicitud, siempre. La pantalla no repite la regla: lee el estado del requisito.
- **Otros requisitos del checklist:** todos se resuelven desde la aplicación salvo `CORREO_FEDERATIVO`, que es configuración del servidor por decisión previa (S19 de U22).

### L3 — 2026-12-23 — Implementación y comprobaciones
- RED observado: las 6 pruebas de revisión fallan si los dos tipos quedan fuera de la revisión ADMIN.
- Suite completa: 149 archivos, 2470 pruebas en verde. `tsc` y `eslint` sin errores.
- 112 combinaciones de pantalla, ancho y tema sin desbordes ni problemas de axe.
- RDD: `review assess` sobre la unidad: riesgo medio, `review_due` falso (`under_budget`). No se inició revisión nativa.
- Decisión: la carga vive dentro de «Empadronamiento federativo», porque es la temporada elegida la que decide qué corresponde.
- Risk: item 3 (código compartido por DNI, tutores y apto: `useDocumentUpload`, `DniSlot`, revisión ADMIN), con verificación independiente. Las opciones nuevas conservan el comportamiento anterior por defecto; las pruebas de DNI, tutores y apto siguen en verde.

### L4 — 2026-12-23 — Verificación independiente
- Sin bloqueantes; S1 a S4 cumplen. S5 parcial: leyó el E2E real, no lo ejecutó (corre en CI).
- **Medio, corregido:** cambiar de temporada o salir de la ficha durante un envío lo perdía de vista y podía ofrecerlo otra vez. La temporada queda fija mientras hay un envío en curso o sin confirmar, y al terminar se actualiza aunque la pantalla ya no esté. RED observado con el código anterior.
- **Bajos, corregidos:** botones repetidos sin fecha en la ficha ADMIN; aviso «Falta que la familia…» con otro documento vigente y aprobado; foco perdido al llegar la disponibilidad de carga; WADA ofrecido sin fecha de nacimiento cuando ya había uno observado.
- Suite completa después de corregir: 149 archivos, 2475 pruebas en verde. Demo recorrida de punta a punta sin errores de consola.

### L5 — 2026-12-23 — CI
- «Extensión de formularios federativos» se canceló a los 15 minutos en `f1f7807` instalando Chromium en el runner (`playwright install --with-deps`), igual que antes en #171. No es una falla del código.
- Primera corrida del E2E nuevo: falló al preparar los datos (`open enrollment: HTTP 409`), porque el trámite exige una licencia registrada. Corregido en la prueba (`0b157ab`).
- `764022c` (#173) y `0b157ab` (#174): 18/18 controles. Los 6 escenarios de `documentos-federativos.real.spec.ts` pasaron contra el backend real.

### L6 — 2026-12-23 — Estado
U9 integrado: #170 `d5ce046`, #171 `ba856a1`, #172 `3628265`. U9-BIS queda sin integrar, a la espera de la aprobación del usuario. Propuesta opcional, no implementada: reemplazo encadenado para estos dos tipos (contrato y migración).
