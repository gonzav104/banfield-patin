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
servidor inalcanzable, no se muestra nada que no se haya leído desde que se abrió la pantalla. Lo ya leído en esta visita sigue a la vista con la
advertencia existente y sin acciones de cambio, como antes.
Supuesto: el alcance es Plantillas; las demás pantallas usan la misma biblioteca de lecturas y no se tocan.

## Tasks

- [x] T1 · S1-S4, S6 · en línea · aviso, reintento y recuperación (`Connection.tsx`, ruta).
- [x] T2 · S5 · en línea · lecturas nuevas antes de mostrar (`PlantillasPage.tsx`).
- [x] T3 · S7, S8 · en línea · `conexion.test.tsx` y recorrido en navegador.
- [ ] T4 · verificador independiente, revisión nativa, PR y CI.

## Log

### L1 — 2027-01-01 — Pedido
«Autorizo corregir la observación de RDD mediante un PR independiente después de integrar #209. […] Autorizo publicar el PR independiente de conexión,
pero esperá mi aprobación para integrarlo.» Los puntos están en S1-S8.

### L2 — 2027-01-01 — Implementación
RED 9 de 10 pruebas nuevas (la de temporadas ya se cumplía: no quedan en memoria) → GREEN; Vitest 2783/2783, tipos, lint y build. Navegador sobre la
demo: corte y regreso en tema claro y oscuro a 1280, 820 y 390 px, sin nada leído y con lectura anterior; sin problemas ni desbordes. Se preparó en
local mientras corría la CI de las integraciones; se publica recién con #209 en `main`.
