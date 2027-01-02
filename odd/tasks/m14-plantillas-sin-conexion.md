# Plantillas sin conexión (observación de la revisión nativa de #209: R4-001 / R3-001)

Objetivo: que Plantillas no quede cargando sin conexión. Rama `fix/9bis-plantillas-sin-conexion`, PR propio sobre `main`, sin integrar sin aprobación.
Entrega: un PR. Pruebas: Vitest (`frontend`), más recorrido en navegador. Solo frontend: no cambia ningún contrato.

## Specs

- S1. «Evitar estados de carga indefinidos.»
- S2. «Mostrar un mensaje comprensible cuando no haya conexión.»
- S3. «Ofrecer una acción para reintentar.»
- S4. «Recuperar el funcionamiento al restablecerse la conexión.»
- S5. «Evitar mostrar información desactualizada o perteneciente a otra sesión.»
- S6. «No habilitar operaciones cuya disponibilidad no pueda comprobarse.»
- S7. «Incorporar pruebas de regresión con y sin datos en caché.»
- S8. «Verificar el comportamiento en navegador.»

Decisiones: sin conexión (aviso del navegador) la pantalla se quita entera y, al volver, se monta de nuevo y relee todo. Con el navegador en línea y el
servidor inalcanzable, no se muestra nada que no se haya leído desde que se abrió la temporada en pantalla (cambiar de temporada la abre de nuevo). Lo leído
desde entonces sigue a la vista con la advertencia existente y sin acciones de cambio, como antes.
La respuesta de algo enviado antes del corte se conserva y se dice al volver, solo a la misma cuenta, temporada y tipo. El archivo elegido y no
enviado y un diálogo abierto se descartan con la pantalla.
Supuesto: el alcance es Plantillas; las demás pantallas usan la misma biblioteca de lecturas y no se tocan.

## Tasks

- [x] T1 · S1-S4, S6 · en línea · aviso, reintento y recuperación (`Connection.tsx`, ruta).
- [x] T2 · S5 · en línea · lecturas nuevas antes de mostrar (`PlantillasPage.tsx`).
- [x] T3 · S7, S8 · en línea · `conexion.test.tsx` y recorrido en navegador.
- [ ] T4 · verificador independiente (hecho), revisión nativa (no exigida: medium, under_budget), PR y CI.

## Log

### L1 — 2027-01-01 — Pedido
«Autorizo corregir la observación de RDD mediante un PR independiente después de integrar #209. […] Autorizo publicar el PR independiente de conexión,
pero esperá mi aprobación para integrarlo.» Los puntos están en S1-S8.

### L2 — 2027-01-01 — Implementación
RED 9 de 10 pruebas nuevas (la de temporadas ya se cumplía: no quedan en memoria) → GREEN; Vitest 2783/2783, tipos, lint y build. Navegador sobre la
demo: corte y regreso en tema claro y oscuro a 1280, 820 y 390 px, sin nada leído y con lectura anterior; sin problemas ni desbordes. Se preparó en
local mientras corría la CI de las integraciones; se publica recién con #209 en `main`.

### L3 — 2027-01-01 — Verificación independiente de `db99457`
Sin cargas indefinidas ni datos de antes o de otra cuenta a la vista. Dos regresiones: un corte con una escritura en curso perdía su respuesta
(corregida: se guarda fuera de la pantalla que se quita), y al volver a una temporada ya leída no se muestra lo anterior (se mantiene el código, más
estricto, y se corrigió la decisión escrita). Faltaba la prueba del aviso de temporadas anteriores (agregada). `hold` del backend falso ahora
retiene también las respuestas forzadas.

### L4 — 2027-01-02 — Recheque y dos casos bajos
El recheque dio por corregidas la respuesta perdida y la prueba faltante, y el texto de la decisión coincide con el código. Señaló que un mensaje ya dicho
reaparecía tras otro corte o al cambiar de temporada por el enlace: corregido con sus pruebas. Salir de Plantillas con algo en curso sigue perdiendo su
respuesta, como antes de este cambio. El verificador mutó por error dos archivos del worktree en una repetición y los restauró: árbol limpio comprobado.

### L5 — 2027-01-02 — Sobre `main`
Commits pasados sin conflictos sobre `076a950` (#209 integrado). `gentle-ai review assess` sobre el PR: medium, 569 líneas, `under_budget`: no se inicia
revisión; el límite queda pendiente y puede pedirse. Fuera de alcance y comprobado en navegador: las otras 11 pantallas de ADMIN quedan cargando sin red.
