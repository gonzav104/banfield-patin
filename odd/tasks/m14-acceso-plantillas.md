# M14 — Acceso de ADMIN a las plantillas con Competencias oculta

Rama `feat/9bis-m14-acceso-plantillas`, PR apilado sobre #206 (`f9916ed`). Entrega: un PR. Pruebas: JUnit con base descartable, Vitest.
No se integra #202 a #206 ni este PR; sin banderas ni despliegues; U11.4 y M17 fuera.

## Specs

- S1 · «Si Competencias está disponible, mantener el acceso actual desde esa sección.»
- S2 · «Si Competencias está oculta y existen plantillas consultables, mostrar «Plantillas de listas de buena fe» dentro de Gestión deportiva.»
- S3 · «Si no existen plantillas pero ADMIN tiene permiso para cargarlas, mostrar igualmente el acceso, con un estado vacío informativo y una acción clara para cargar la primera plantilla.»
- S4 · «Si no existen plantillas y ADMIN solo tiene permiso de lectura, ocultar el acceso.»
- S5 · «Si el módulo de plantillas está deshabilitado, mantener las restricciones actuales.»
- S6 · «FAMILIA nunca debe recibir esta información ni visualizar el acceso.»
- S7 · «Evaluá si plantillasCargadas es suficiente o si resulta más adecuado expresar directamente las capacidades de consulta y carga disponibles para la sesión. Evitá duplicar reglas de permisos en el frontend.»
- S8 · «Mantener el aislamiento por escuela y usuario.» «Evitar consultas innecesarias.»
- S9 · «Corregir las migas de navegación y los enlaces para volver.» «Contemplar escritorio, tablet y celular.»
- S10 · «Actualizar OpenAPI y las pruebas correspondientes.» «Verificar los estados de carga, error y cambio de sesión.»
- S11 · «Prepará una demo navegable de los distintos escenarios para mi aprobación visual.»

Decisión (S7): una clave `accesoPlantillas` en `GET /api/modulos`, solo ADMIN: `ACTIVO` con plantillas habilitadas y carga posible; `CONSULTA` con plantillas
habilitadas, sin carga y al menos una plantilla de la escuela; ausente en el resto. `plantillasCargadas` obligaba al frontend a combinar reglas y consultaba siempre.

## Tasks

- [x] T1 · S2-S8, S10 · inline · Servidor, OpenAPI, contrato documentado y pruebas de base. Commit `0355e61`
- [x] T2 · S1-S3, S6, S9, S10 · inline · Menú, migas, regreso y estado vacío, con pruebas. Commit `286ccc7`
- [x] T3 · S1-S6, S10 · verificador independiente (solo worktrees) · Verificación hecha sobre `7ab8331`; ajuste `1ef31fb`; CI 18/18 sobre `c0bd197`.
- [x] T4 · S9, S11 · inline · Demo navegable en `http://127.0.0.1:5174/api/__demo` (scripts en `banfield-patin-evidencias/9bis/u11/demo-plantillas/`, fuera del repositorio).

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
