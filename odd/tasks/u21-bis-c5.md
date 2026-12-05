# U21-bis/C5 — Contacto del deportista y correcciones de identidad

Objetivo: C5 por unidades; hoy se implementa solo C5-1. Rama `feat/u21-bis-c5-contacto` desde `main` @ `6934323`. Entrega: un PR contra `main` con merge commit; `size:exception` si supera ~400 líneas.
Pruebas: backend `./mvnw test` y suite `db` (PostgreSQL 17); frontend `npm test`; E2E `.github/scripts/frontend-e2e.sh`.

## Specs

Decisiones del usuario (2026-12-04), citadas:

- S1: «Incluir la corrección de identidad de adultos verificados.» (C5-4)
- S2: «Mantener las solicitudes administrativas para cambios de contacto de deportistas compartidos, con mensajes neutros y sin revelar información de otras familias.»
- S3: «Excluir email_federativo de la edición directa hasta confirmar su finalidad con el club.»
- S4: «Conservar el DNI aprobado y su historial ante cambios de identidad, señalando la necesidad de revisión administrativa. No considerar automáticamente válida la verificación anterior. Precisar este comportamiento en el contrato antes de implementar C5-3.»
- S5: «Utilizá V26 para la migración de C5, previa comprobación de las migraciones existentes.» Comprobado: la última es V25; no hay V26+ en ninguna rama. C5-1 no necesita migración ni concesiones nuevas (el runtime ya puede actualizar `deportista`).

C5-1 — edición directa de contacto y domicilio de deportistas exclusivos:

- S6 (contrato de lectura): `GET /api/familia/deportistas/{id}/contacto`, FAMILIA, `200` con `{habilitado, editable, domicilio, otrosDatosDomicilio, localidad, partido, codigoPostal, telefonoContacto, version}` (`version` cadena decimal), `Cache-Control: no-store`. No incluye `emailFederativo` ni identidad. Se lee aun con la bandera apagada. `editable` es verdadero solo si el deportista está activo y ninguna otra familia tiene un vínculo `ACTIVO`.
- S7 (contrato de escritura): `PUT /api/familia/deportistas/{id}/contacto` con cuerpo cerrado `{domicilio, otrosDatosDomicilio, localidad, partido, codigoPostal, telefonoContacto, versionEsperada}`; reemplazo completo de esos seis (en blanco u omitido = sin dato); tamaños de columna; sin caracteres de control. Cualquier otra propiedad (incluidas `emailFederativo`, `dni`, `familiaId`) es `400`. Responde `200` con el cuerpo de S6.
- S8 (errores): `503 AUTOSERVICIO_CONTACTO_DESHABILITADO` con la bandera apagada; `404 DEPORTISTA_NO_ENCONTRADO` uniforme (otra familia, otra escuela, vínculo no activo o inexistente; la sesión de una familia inactiva ya se rechaza con `401`, comportamiento previo); `409 CONTACTO_REQUIERE_SOLICITUD` para compartido o inactivo, mismo texto neutro, sin mencionar otras familias; `409 EDICION_DESACTUALIZADA` si `versionEsperada` no es la vigente, aun sin cambios; `409 CONFLICTO_CONCURRENCIA` si el bloqueo no se obtiene a tiempo. Mensajes fijos sin eco.
- S9 (exclusividad y concurrencia): la escritura toma el bloqueo explícito de la fila del deportista (mismo que la vinculación) y decide pertenencia, exclusividad y revisión después de obtenerlo. Una vinculación de otra familia o una revocación concurrente no puede quedar entre la comprobación y la escritura. Quien no tiene vínculo no bloquea filas ajenas. Una edición familiar avanza `version`, así que un formulario ADMIN viejo recibe `409`.
- S10 (aislamiento de datos): la escritura no cambia identidad, `emailFederativo`, estado, vínculos ni temporadas.
- S11 (auditoría): solo ante cambios reales, acción propia, con `familiaId` y nombres de campos; ningún valor personal en auditoría, logs ni errores.
- S12 (bandera): `AUTOSERVICIO_CONTACTO_HABILITADO`, `false` por defecto; encendida solo en la base descartable de E2E. No se activa ni se despliega.
- S13 (pantalla): en la ficha familiar, sección «Datos de contacto» (contacto y domicilio) que carga a pedido; edición solo si `habilitado` y `editable`; textos neutros cuando no se puede; conflicto de versión recarga y avisa; resultado incierto recarga sin reintentar solo; sin borradores en el almacenamiento del navegador; aislada por identidad y deportista; usable en móvil y con teclado.

Supuesto declarado: `otrosDatosDomicilio` es parte del domicilio y se edita junto con él.

Fuera de C5-1: solicitudes de corrección (C5-2), resolución (C5-3), adultos verificados (C5-4), cierre (C5-5).

## Tasks

- [x] T1 · S6–S12 · inline · backend C5-1 con pruebas unitarias/WebMvc/PostgreSQL y documentación de contrato · commit d030350
- [x] T2 · S13 S12 · inline · pantalla, Vitest y E2E real · commits 178121d, eb88001
- [x] T3 · S6–S13 · delegado (verificador independiente: Risk ítems 2 y 4) · verificación, RDD, PR #74, merge `b8688b6` y CI de `main` en verde

## Log

- L1 (2026-12-04, pedido literal): «Apruebo el plan de C5 y resuelvo las cuatro decisiones pendientes: [S1–S4] Utilizá V26 para la migración de C5, previa comprobación de las migraciones existentes. Autorizo iniciar C5-1: edición directa de contacto y domicilio de deportistas exclusivos. - Partí de main actualizado. - Definí los criterios de aceptación y contratos concretos. - Implementá backend, frontend y pruebas. - Garantizá aislamiento, versionEsperada, exclusividad, concurrencia y auditoría sin valores personales. - Mantené la feature flag apagada por defecto. - Cumplí las verificaciones independientes y los gates obligatorios de ODD/RDD. - Organizá los cambios en unidades pequeñas y coherentes. - Si todos los controles pasan, realizá los commits, publicá el PR e integralo mediante merge commit. - Verificá la CI posterior de main. Autorizo completar C5-1 sin confirmaciones intermedias, salvo decisiones funcionales imprescindibles, bloqueantes reales o consentimiento obligatorio. No reabras C4, no incorpores mejoras opcionales ni repitas verificaciones innecesarias. No despliegues ni actives las funcionalidades. Al finalizar, presentá un informe breve y el siguiente paso de C5.»
- L2: plan aprobado: C5-1 contacto directo → C5-2 pedir corrección → C5-3 resolver → C5-4 adultos verificados → C5-5 cierre.
- L3 (T1): RED 9/10 en `ContactoDeportistaHttpDbTest` sin implementación. GREEN: suite normal 1571/0; suite `db` 1218 con 1 error en `V5OperacionDbTest.lecturaPreviaProvocaLockTimeoutYLaLiberacionPermiteMigrar` (conexión rechazada al contenedor local); la clase pasa 11/11 en `main` y 11/11 dos veces en la rama. Los inventarios de rutas/OpenAPI se actualizaron con las dos rutas nuevas.
- L4 (T2): la ficha tenía pruebas que exigen no pedir ni mostrar domicilio o contacto al abrirla; la sección carga solo a pedido. Se actualizaron las listas exactas de encabezados, regiones y botones de `athlete-sheet-ui.test.tsx` (sin quitar la comprobación de valores). Vitest 2039/2039, tipos, lint y build en verde.
- L5: PR documental #73 (bitácora C4) integrado como `312eb1e`.
- L6 (verificador independiente, `312eb1e..c147fae`): S6–S13 conformes (S13 solo con Vitest), S3 y S5 respetadas, sin bloqueantes; login `banfield_runtime` con las concesiones actuales escribe y audita. Corrección: el bloqueo emitido es `FOR NO KEY UPDATE`, que la clave foránea de un vínculo nuevo no espera; la exclusividad se sostiene porque todos los caminos de vínculo toman ese bloqueo. Se corrigieron comentario y documentación, la prueba usa ese mismo bloqueo y se sumaron dos regresiones con las rutas reales de vinculación.
- L7 (observaciones no bloqueantes, sin cambios): ADMIN admite caracteres de control, y un tabulador guardado haría fallar la edición familiar hasta borrarlo; un sustituto UTF-16 suelto se acepta; un `codigoPostal` numérico se convierte a texto; S8 corregido: una familia inactiva recibe `401`.
- L8 (T2): primer E2E del shard 1: pasaron los 2 escenarios de contacto y falló la lista exacta de encabezados de `portal-ficha.real.spec.ts` (128 pasaron, 19 sin correr). La sección cerrada pasó a llamarse «Datos de contacto» (commit eb88001) y la lista esperada suma ese encabezado. Segundo E2E del shard 1: 148/148. `ContactoDeportista*` en base: 12/12; Vitest 2039/2039.
- L9 (RDD): revisión `review-35d74832dd3743e7` de cuatro lentes sobre `312eb1e..6414e41`, aprobada y reconocida; sin correcciones. Avisos no bloqueantes sin corregir: R4-001/R3-002 (si falla una relectura con el formulario abierto, se desmonta y se pierde lo escrito), R3-001 (un carácter de control ya guardado obliga a borrarlo), R3-003 (sin prueba propia del plazo de bloqueo; el verificador lo comprobó), R2-001 a R2-004 (legibilidad).
- L10 (PR #74): con los 16 controles en verde, la revisión automática marcó un P1 válido: el formulario no usaba React Hook Form + Zod ni mostraba errores por campo (`frontend/AGENTS.md`). No se integró. Corrección: validación Zod (largos y caracteres de control) con el error junto al campo; resuelve además la dificultad de R3-001. RED 1/9 antes del cambio; GREEN en Vitest completo, tipos, lint y build.
- L11 (cierre C5-1): PR #74 integrado como `b8688b6` con 16/16 controles en el head `26084c8`; backend (47455941420) y frontend (47455941446) de `main` en verde. La revisión automática no volvió a evaluar el head corregido; su único hallazgo quedó atendido por ese commit. La corrección (riesgo medio, bajo presupuesto) no requirió nueva revisión RDD. Bandera apagada; sin despliegue. Siguiente: C5-2, pedir corrección (V26).
