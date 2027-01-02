# M14 — Acceso de ADMIN a las plantillas con Competencias oculta

Rama `feat/9bis-m14-acceso-plantillas`, PR apilado sobre #206 (`f9916ed`). Entrega: un PR. Pruebas: JUnit con base descartable, Vitest.
No se integra #202 a #206 ni este PR; sin banderas ni despliegues; U11.4 y M17 fuera.

## Specs

- S1 · «Si Competencias está disponible, mantener el acceso actual desde esa sección.»
- S2 · «Si Competencias está oculta y existen plantillas consultables, mostrar «Plantillas de listas de buena fe» dentro de Gestión deportiva.»
- S3 · «Si no existen plantillas pero ADMIN tiene permiso para cargarlas, mostrar igualmente el acceso, con un estado vacío informativo y una acción clara para cargar la primera plantilla.»
- S4 · «Si no existen plantillas y ADMIN solo tiene permiso de lectura, ocultar el acceso.» «debe aplicarse también dentro de Competencias. Mantener un comportamiento coherente independientemente del punto de entrada.»
- S5 · «Si el módulo de plantillas está deshabilitado, mantener las restricciones actuales.»
- S6 · «FAMILIA nunca debe recibir esta información ni visualizar el acceso.»
- S7 · «Evaluá si plantillasCargadas es suficiente o si resulta más adecuado expresar directamente las capacidades de consulta y carga disponibles para la sesión. Evitá duplicar reglas de permisos en el frontend.»
- S8 · «Mantener el aislamiento por escuela y usuario.» «Evitar consultas innecesarias.»
- S9 · «Corregir las migas de navegación y los enlaces para volver.» «Contemplar escritorio, tablet y celular.»
- S10 · «Actualizar OpenAPI y las pruebas correspondientes.» «Verificar los estados de carga, error y cambio de sesión.»
- S11 · «Prepará una demo navegable de los distintos escenarios para mi aprobación visual.»
- S12 · «Priorizar la temporada activa.»
- S13 · «Si solamente hay plantillas APM en esa temporada, abrir directamente APM.» «Si existen plantillas de ambos tipos, priorizar Nacional.»
- S14 · «Si la temporada activa no tiene plantillas pero existen en temporadas anteriores, informar de su existencia y ofrecer un acceso directo.»
- S15 · «No cambiar silenciosamente de temporada ni provocar cargas accidentales en temporadas anteriores.»
- S16 · «Respetar siempre la selección explícita del usuario y los parámetros válidos de la URL.»
- S17 · «Apruebo el comportamiento actual de ofrecer la creación de la primera temporada, siempre que el usuario tenga los permisos correspondientes.»
- S18 · «Comprobá que no se agreguen consultas innecesarias.» «Verificá los escenarios en ambos temas, escritorio, tablet y celular.»

Decisión (S14): `GET /api/admin/lista-buena-fe/plantillas/disponibles` (temporada y tipo con plantillas, una consulta por escuela), pedido solo cuando la
temporada en la que abre la pantalla no tiene ninguna. La alternativa sin contrato nuevo era consultar una por una las temporadas anteriores.

Decisión (S7): una clave `accesoPlantillas` en `GET /api/modulos`, solo ADMIN: `ACTIVO` con plantillas habilitadas y carga posible; `CONSULTA` con plantillas
habilitadas, sin carga y al menos una plantilla de la escuela; ausente en el resto. `plantillasCargadas` obligaba al frontend a combinar reglas y consultaba siempre.

## Tasks

- [x] T1 · S2-S8, S10 · inline · Servidor, OpenAPI, contrato documentado y pruebas de base. Commit `0355e61`
- [x] T2 · S1-S3, S6, S9, S10 · inline · Menú, migas, regreso y estado vacío, con pruebas. Commit `286ccc7`
- [x] T3 · S1-S6, S10 · verificador independiente (solo worktrees) · Verificación hecha sobre `7ab8331`; ajuste `1ef31fb`; CI 18/18 sobre `c0bd197`.
- [x] T4 · S9, S11 · inline · Demo navegable en `http://127.0.0.1:5174/api/__demo` (scripts en `banfield-patin-evidencias/9bis/u11/demo-plantillas/`, fuera del repositorio).
- [x] T5 · S4, S17 · inline · El mismo acceso en el menú, en Competencias y en la dirección escrita. Commit `bc13b67`
- [x] T6 · S12-S16 · inline · Temporada y tipo al abrir, aviso de temporadas anteriores y su consulta. Commits `fcb8a17`, `bc13b67`
- [x] T7 · S18 · verificador independiente focalizado (solo worktrees) · Verificación, demo, CI, revisión nativa y aprobación visual. Integrado en `076a950`.

## Log

### L1 — 2027-01-01 — Pedido
Textual:
> Apruebo la ampliación del contrato de GET /api/modulos para resolver el acceso a las plantillas, con un ajuste adicional.
>
> Ningún administrador autorizado debería necesitar escribir una URL manualmente para realizar la primera carga de una plantilla.
>
> Implementá el siguiente comportamiento:
>
> 1. Si Competencias está disponible, mantener el acceso actual desde esa sección.
>
> 2. Si Competencias está oculta y existen plantillas consultables, mostrar «Plantillas de listas de buena fe» dentro de Gestión deportiva.
>
> 3. Si no existen plantillas pero ADMIN tiene permiso para cargarlas, mostrar igualmente el acceso, con un estado vacío informativo y una acción clara para cargar la primera plantilla.
>
> 4. Si no existen plantillas y ADMIN solo tiene permiso de lectura, ocultar el acceso.
>
> 5. Si el módulo de plantillas está deshabilitado, mantener las restricciones actuales.
>
> 6. FAMILIA nunca debe recibir esta información ni visualizar el acceso.
>
> Evaluá si plantillasCargadas es suficiente o si resulta más adecuado expresar directamente las capacidades de consulta y carga disponibles para la sesión. Evitá duplicar reglas de permisos en el frontend.
>
> Además:
>
> - Mantener el aislamiento por escuela y usuario.
> - Evitar consultas innecesarias.
> - Corregir las migas de navegación y los enlaces para volver.
> - Contemplar escritorio, tablet y celular.
> - Actualizar OpenAPI y las pruebas correspondientes.
> - Verificar los estados de carga, error y cambio de sesión.
> - Mantener ODD, RDD, CI y verificación independiente.
>
> Autorizo implementarlo en un PR independiente apilado sobre #206, sin modificar los PR ya verificados.
>
> Prepará una demo navegable de los distintos escenarios para mi aprobación visual.
>
> No integres todavía #202 a #206 ni el nuevo PR.
> No avances con U11.4 ni M17.
> No actives banderas ni despliegues.

El registro va en este documento y no en `u11-cierre-transversal.md` para no modificar el PR #202, ya verificado.

### L2 — 2027-01-01 — Implementación
Pruebas escritas antes: base (1 error y 2 fallos, luego 9/9 en `ModulosHttpDbTest`, y OpenAPI 3/3) y Vitest (6 fallos y 5 que fijan lo actual, luego 11/11).
Frontend completo 2736/2736, tipos, lint y build.

### L3 — 2027-01-01 — Verificación independiente y demo
Verificador sobre `7ab8331`, solo en el worktree: sin bloqueantes, S1 a S10 cumplen. `ModulosHttpDbTest` 9/9, OpenAPI 3/3, Vitest 150/150, tipos.
Corregido: la entrada repetía el ícono de «Documentos pendientes». Agregada la prueba de escuela sin temporadas (Vitest 151/151).

Observaciones que quedan a criterio del usuario, sin cambios:
- Con Competencias visible, solo lectura y sin plantillas, el enlace sigue dentro de Competencias (S1, acceso actual).
- La pantalla abre en la temporada activa y Nacional: si la única plantilla es de otra temporada o de APM, primero se ve vacía.
- Sin temporadas, la acción es «Creá la primera» (temporada); el texto «para cargar su plantilla» es anterior a este cambio.
- Fuera de este cambio: pedir una descarga con un `Accept` que no la admite responde 500 en lugar de 406.

Demo: nueve escenarios recorridos en navegador a 1280, 820 y 390 px (menú, migas, regreso, primera carga, FAMILIA), sin desbordes ni errores de consola.

### L4 — 2027-01-01 — CI y revisión nativa
PR #209: 18/18 sobre `c0bd197`. `gentle-ai review assess` contra `f9916ed`: riesgo medio, `under_budget`; no corresponde revisión nativa y queda pendiente.
Siguiente paso: aprobación visual del usuario. Sin integrar #202 a #206 ni #209.

### L5 — 2027-01-01 — Ajustes antes de integrar
Textual:
> Apruebo la solución basada en accesoPlantillas.
>
> Antes de la integración definitiva, quiero realizar los siguientes ajustes en #209.
>
> 1. Visibilidad del acceso
>
> La regla de ocultar el acceso cuando no existen plantillas y el usuario solamente tiene permiso de lectura debe aplicarse también dentro de Competencias.
>
> Mantener un comportamiento coherente independientemente del punto de entrada.
>
> 2. Selección inteligente de plantillas
>
> - Priorizar la temporada activa.
> - Si solamente hay plantillas APM en esa temporada, abrir directamente APM.
> - Si existen plantillas de ambos tipos, priorizar Nacional.
> - Si la temporada activa no tiene plantillas pero existen en temporadas anteriores, informar de su existencia y ofrecer un acceso directo.
> - No cambiar silenciosamente de temporada ni provocar cargas accidentales en temporadas anteriores.
> - Respetar siempre la selección explícita del usuario y los parámetros válidos de la URL.
>
> 3. Escuela sin temporadas
>
> Apruebo el comportamiento actual de ofrecer la creación de la primera temporada, siempre que el usuario tenga los permisos correspondientes.
>
> 4. Verificación
>
> - Actualizá las pruebas de regresión.
> - Comprobá que no se agreguen consultas innecesarias.
> - Verificá los escenarios en ambos temas, escritorio, tablet y celular.
> - Repetí la verificación independiente focalizada.
> - Cumplí ODD, RDD y CI.
> - Confirmá que la CI esté completamente en verde sobre los commits definitivos de todos los PR.
>
> Autorizo las correcciones y su publicación en #209.
>
> Mantené disponible la demo para mi última revisión visual.
>
> No integres todavía #202 a #206 ni #209.
> No avances con U11.4 ni M17.
> No actives banderas ni despliegues.

### L6 — 2027-01-01 — Implementación de los ajustes
Pruebas antes: el endpoint no compilaba y 12 de Vitest fallaban. Después: `PlantillasListaHttpDbTest` 8/8, `PlantillasListaRuntimeDbTest` 8/8,
`ModulosHttpDbTest` 9/9, web y OpenAPI en verde; frontend completo 2758/2758, tipos, lint y build.
La consulta de temporadas con plantillas solo se pide cuando la temporada en la que abre la pantalla no tiene ninguna.

### L7 — 2027-01-01 — Verificación independiente focalizada
Sobre `fbaeeca`, solo en el worktree: sin bloqueantes; 25 pruebas de base, 225 de Vitest, web y OpenAPI en verde. Corregidas sus observaciones en `81dff80`:
con datos en memoria la pantalla cambiaba sola de pestaña o temporada; se consultaban temporadas anteriores sin haberlas y se volvía a pedir tras la
primera carga; sin temporada activa no se advertía; el tipo del enlace se arrastraba a otras temporadas; un fallo al releer ocultaba el aviso ya obtenido.
Sin cambios: el aviso aparece cuando responde su consulta, y el backend simulado admite combinaciones que el real no da. Frontend 2762/2762.

### L8 — 2027-01-01 — Recheque, demo y revisión nativa
Recheque del verificador limitado a sus observaciones sobre `81dff80`: corregidas, sin problemas nuevos; 229 pruebas y tipos. Sin conexión y con datos en memoria,
la pantalla espera la red en lugar de mostrarlos.
Demo: quince escenarios recorridos en tema claro y oscuro a 1280, 820 y 390 px, más FAMILIA en cada uno; sin desbordes ni errores de consola. El pedido de
temporadas con plantillas aparece solo en los dos escenarios de temporada anterior.
Revisión nativa: el riesgo medio queda bajo el presupuesto, pero la ruta nueva de ADMIN es riesgo 2, así que se escala sobre la cabeza final y se pide
el consentimiento al usuario.

### L9 — 2027-01-02 — Revisión definitiva, aprobación e integración
- Revisión nativa `review-457cff4f864d259a` (riesgo, resiliencia y fiabilidad) sobre `39a8ad7`, consentida, **aprobada** y reconocida. Dos advertencias no
  bloqueantes con la misma causa (R4-001 y R3-001): sin conexión y con datos en memoria la pantalla quedaba en «Cargando temporadas…». Se corrigen en
  `m14-plantillas-sin-conexion.md`.
- Textual: «Apruebo visualmente M14 y el PR #209. Apruebo también la ampliación del contrato mediante GET /api/admin/lista-buena-fe/plantillas/disponibles.
  En adelante, cualquier ampliación de contrato que no esté expresamente autorizada deberá presentarse antes de implementarse.»
- #209 integrado con merge commit (`076a950`) con 18/18, después de #202 a #206.
