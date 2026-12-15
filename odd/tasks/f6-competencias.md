# F6 — Competencias

Objetivo: implementar completamente la Fase 6. Rama por unidad `feat/f6-N-*` desde `main`; una PR por unidad, integrada antes de la siguiente (stacked-to-main). Runner: `cd backend && ./mvnw clean verify` y `./mvnw verify -Pdb-tests`; `cd frontend` (scripts de `package.json`).

## Specs

El diseño y las reglas viven en `docs/F6-COMPETENCIAS.md` (§3 circuito, §4 reglas R1–R11 y supuestos). Las citas literales del responsable:

- **S1** — "La falta de licencia o apto vigente no impide convocar ni confirmar asistencia, pero debe generar una advertencia visible para ADMIN. Confirmar participación no equivale a estar habilitado para competir."
- **S2** — "Una competencia publicada requiere al menos un convocado."
- **S3** — "La desconvocatoria posterior a la publicación exige motivo e historial."
- **S4** — "Después del límite de confirmación, solo ADMIN puede modificar respuestas con observación obligatoria, mientras la competencia permanezca ABIERTA."
- **S5** — "Una competencia CERRADA conserva su listado definitivo. No permitir modificaciones silenciosas."
- **S6** — "Conservar las respuestas existentes si se modifican los datos permitidos de una competencia publicada y mostrar claramente los cambios."
- **S7** — "Utilizar la zona horaria de Argentina para los límites de inscripción, con validación del servidor."
- **S8** — "No implementar pagos por competencia, notificaciones externas, selección de distancias por las familias ni generación de listas de buena fe."
- **S9** — "Reutilizá la infraestructura existente, preservando autorización, aislamiento, CAS, auditoría, privacidad, accesibilidad y consistencia transaccional."
- **S10** — "Mantener COMPETENCIAS_HABILITADAS=false por defecto. No activar banderas ni desplegar." / "No iniciar Fase 7 ni Fase 8."
- **S11** — Recomendaciones R1–R10 aprobadas (`docs/F6-COMPETENCIAS.md` §4).
- **S12** — "Al finalizar, presentar el informe de cierre y las evidencias visuales."

## Tasks

| ID | Contenido | Specs | Ruta | Estado |
| --- | --- | --- | --- | --- |
| F6-1 | `V41`, permisos del runtime, bandera, alta/edición/listado/detalle ADMIN en `BORRADOR` | S7, S9, S10, S11 | delegada (contexto) | implementada; 1631 normales y 1378 db en verde; verificada, RDD aprobado (ac5f7cd, 13f8edb) |
| F6-2 | Convocar, desconvocar, publicar, editar publicada, cerrar, finalizar, cancelar | S1–S3, S5, S6 | delegada (contexto) | integrada (PR #125) |
| F6-3 | Lectura y respuesta familiar | S4, S7, S9 | delegada (contexto) | verificada; 4fa724a, 9787ee2 |
| F6-4 | Consolidado, advertencias, respuesta ADMIN, historial | S1, S4, S5 | delegada (contexto) | integrada (PR #127) |
| F6-5 | Panel ADMIN | S1–S7 | delegada (contexto) | integrada (PR #128) |
| F6-6 | Portal familiar mobile-first | S6, S7, S8 | delegada (contexto) | integrada (PR #129) |
| F6-7 | E2E integral, accesibilidad, evidencias visuales, cierre | S9, S10, S12 | delegada (contexto) | verificada; en PR de cierre |

Pronóstico: muy por encima de 400 líneas autoradas; se entrega por unidades.

## Log

- **L1** (2026-12-14, literal): "Apruebo la reconciliación del roadmap. Mantener Fase 2 cerrada con reserva y Fase 3 integrada con alcance pendiente. Apruebo las recomendaciones R1 a R10 de Fase 6 (…) Autorizo implementar completamente Fase 6 mediante las siete unidades ODD propuestas (…) Actualizá el diseño con estas decisiones antes de implementar. Comprobá la CI posterior al merge del PR #123 y creá un worktree independiente para Fase 6. (…) Cumplí ODD, verificación independiente, RDD y CI según corresponda. Autorizo commits, publicación, merge y verificación posterior de main de cada unidad cuando todos los controles obligatorios pasen. Continuá progresivamente sin pedir nuevas autorizaciones, salvo decisiones funcionales imprescindibles, bloqueantes reales o consentimiento obligatorio."
- **L2** — CI de `main` en `582204e` (PR #123): backend y frontend en verde. Worktree `~/worktrees/banfield-f6` creado desde `582204e`.
- **L3** — F6-1: verificación independiente con dos bloqueantes en `V41` (observación y motivo arrastrados), corregidos en `13f8edb` y reconfirmados. Normal + db: 3010 pruebas, 0 fallos. RDD `review-dfefc37477ebe60c` aprobado (risk, resilience, reliability) sobre `e52c1cc..13f8edb`. Los tres commits van en una sola PR a `main`.
- **L4** — F6-1 integrada (PR #124, `main` `033030e`, CI verde). F6-2 (`2af93d8`): verificación independiente sin bloqueantes; se corrigió el mensaje de bloqueo. Observaciones abiertas: la versión de la competencia no cubre el listado (cerrar tras cambios ajenos; el panel debe confirmar con totales); un motivo de solo espacios duros se acepta; la elegibilidad no bloquea la fila de temporada. F6-3 debe bloquear la competencia `FOR SHARE` antes de la inscripción.
- **L5** — F6-2 integrada (PR #125, `main` `956015f`); un test Vitest de `admin-vinculos` (paginación) falló una vez en CI y pasó al relanzar. F6-3: verificación independiente sin bloqueantes; `9787ee2` revalida sesión y escuela bajo bloqueo. Suites normal y db en verde. Observación abierta: si la transacción que publica empieza antes de una desconvocatoria en borrador que confirma primero, la familia vería ese deportista como «ya no está convocado».
- **L6** — F6-4: verificación independiente sin bloqueantes; `f091677` hace que un texto de solo espacios duros cuente como vacío (cierra la observación de L4). Supuesto a confirmar por el responsable: cualquier licencia `VIGENTE` `APROBADA` de la temporada evita la advertencia, también una `FEDERATIVA` en una competencia `NACIONAL`.
- **L7** — F6-4 (#127), F6-5 (#128) y F6-6 (#129) integradas. F6-5 y F6-6 sin revisión nativa (riesgo medio, `under_budget`) y con pruebas de pantalla escritas después del código. F6-7: E2E de competencias, shard 1 157/157 y shard 2 155/155 en local; el verificador halló una expectativa E2E del portal desactualizada (corregida). Pendiente: tres pruebas distintas de la extensión fallaron de forma intermitente en CI; no hay entrada «Competencias» en el menú de familias; no se probó con lector de pantalla.
