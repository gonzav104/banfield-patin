# U21-bis/C4 — Gestión de responsabilidades familiares

Rama `feat/u21-bis-c4-responsabilidades`, base `e1fad07fa4984a25e9d8601607ed3be379230d59`; estrategia `ask-on-risk`, sin publicación; previsión T1: más de ~400 líneas con pruebas.
Verificación: Java 21, Maven `./mvnw -o test` y perfil `-Pdb-tests` sobre PostgreSQL 17 descartable; RDD sobre candidatos nuevos.

## Specs

### S1 · D10 — Alcance

C4 permite solicitar exclusivamente nuevas responsabilidades sobre adultos activos de la propia familia y deportistas con vínculo familiar ACTIVO.

El adulto puede estar DECLARADO y no tener cuenta.

La responsabilidad no verifica identidad, representación legal ni concede permisos.

No modificar ni reemplazar vigencias existentes mediante solicitudes familiares. Su gestión continúa siendo administrativa mediante los mecanismos existentes.

No incorporar confirmaciones conjuntas con C3, nuevas cuentas, adjuntos, cambios de identidad ni nuevos permisos.

### S2 · D11 — Ciclo, duplicados e idempotencia

- Máximo inicial configurable de cinco solicitudes abiertas de C4 por familia.
- Una única solicitud abierta por familia, tutor y deportista.
- Corrección del tipo declarado permitida.
- No permitir cambiar las personas seleccionadas: retirar y volver a solicitar.
- Retiro permitido mientras la solicitud esté abierta.
- Protección de idempotencia inicial configurable de 100 claves por familia durante 30 días.
- Cuotas lógicas independientes de C3, con límites físicos explícitos y acotados.

Reutilizar los mecanismos de idempotencia probados en C3 cuando sea compatible, sin duplicar innecesariamente la infraestructura.

Garantizar separación de tipos de operación y evitar colisiones entre claves de C3 y C4.

Una clave vigente con idéntico contenido reproduce la respuesta original. Con contenido diferente devuelve 409.

Una nueva clave para una solicitud abierta con idénticos datos devuelve la solicitud existente sin duplicarla, conservando la semántica de idempotencia y respetando la capacidad de almacenamiento.

Una solicitud abierta para las mismas personas con un tipo declarado diferente devuelve conflicto.

Una responsabilidad ya vigente no debe duplicarse, reemplazarse ni modificarse mediante este flujo.

Documentá los códigos HTTP, la capacidad física y las transiciones exactas antes de implementarlos. No asumir compatibilidad de los contratos sin comprobarla.

### S3 · D12 — Pérdida de elegibilidad

Revalidar la elegibilidad al confirmar una solicitud.

Si el vínculo dejó de estar activo o el adulto dejó de ser elegible, impedir la confirmación sin abrir vigencias ni modificar permisos.

No introducir cancelaciones automáticas.

Permitir que ADMIN observe o rechace la solicitud y que la familia, cuando siga autorizada a gestionar sus propias solicitudes, pueda retirarla.

Las consultas de solicitudes propias no deben recuperar ni revelar datos de fichas o personas cuyo acceso se haya perdido.

Cualquier confirmación posterior requiere una nueva acción explícita y comprobación de elegibilidad.

### S4 · D13 — Motivos

Reutilizar el catálogo cerrado de C3:

- DATOS_INCOMPLETOS.
- NO_PUDIMOS_VERIFICAR.
- CONTACTE_AL_CLUB.

Detalle adicional acotado únicamente al observar, conforme a las garantías de privacidad existentes.

### S5 · D14 — Activación y retención

Feature flag independiente de C4, deshabilitada por defecto.

Mantener operativos C3 y las consultas existentes de responsables.

Las operaciones de C4 deshabilitadas deben fallar de forma cerrada, sin modificar los contratos existentes.

No eludir mediante C4 las restricciones de la gestión administrativa de responsabilidades vigente. Documentar la interacción exacta entre ambas banderas.

Conservar las solicitudes terminales y la auditoría. No implementar purgas ni activar C4 en producción.

Los límites y políticas definitivas de producción siguen pendientes de confirmación con el club.


### S6 · Autorización, verificación y exclusiones

#### Implementación autorizada: únicamente T1

- Versioná el diseño aprobado y prepará la unidad ODD correspondiente.
- Comprobá la disponibilidad de V24.
- Implementá la persistencia aditiva y el detalle tipado de solicitudes de responsabilidad.
- Implementá los contratos familiares de alta, consulta, corrección y retiro.
- Garantizá aislamiento por escuela y familia.
- Aplicá validaciones de elegibilidad, concurrencia optimista e idempotencia.
- Garantizá que C3 conserve sus contratos y comportamiento.
- Verificá las restricciones y permisos reales de PostgreSQL.

Si encontrás una contradicción material entre estas decisiones y las invariantes existentes, detenete antes de introducir una solución no aprobada.

#### Verificación

Aplicá pruebas en rojo y verde conforme a ODD.

Incluí pruebas unitarias, WebMvc/OpenAPI y PostgreSQL real para:

- Migración desde V23.x poblada.
- Conservación de solicitudes de C3.
- Aislamiento entre escuelas y familias.
- Familias que comparten un deportista.
- Referencias ajenas e inexistentes indistinguibles.
- Adultos sin cuenta.
- Vínculos inactivos.
- Responsabilidades vigentes.
- Duplicados concurrentes.
- Idempotencia y cuotas independientes.
- Corrección y cancelación versionadas.
- Bandera apagada.
- Privacidad ante pérdida de elegibilidad.

Aplicá RDD al candidato según su riesgo y solicitá el consentimiento específico cuando corresponda.

#### Restricciones

- No iniciar T2, T3 ni T4.
- No iniciar C5 ni U22.
- No modificar migraciones históricas.
- No modificar Supabase ni producción.
- No modificar el checkout principal.
- No modificar el worktree de C3.
- No incorporar la documentación independiente de C2.
- No tocar los datos, contenedores, volúmenes ni scripts de demostración.
- No hacer push, PR ni merge.
- No realizar un rediseño visual.
- No instalar herramientas ni dependencias innecesarias.

Conservá los seguimientos técnicos de C3 fuera de este alcance.



## Tasks

- [ ] T1 · S1–S6 · en línea tras mapa delegado; riesgo 1/2/4; funcional e independientemente verificado; decisión RDD pendiente.
- [ ] T2 · S1–S6 · resolución administrativa transaccional; no autorizado.
- [ ] T3 · S1–S6 · frontend familiar y administrativo; no autorizado.
- [ ] T4 · S6 · verificación integral y preparación de demostración; no autorizado.

## Log

### L1 — Autorización de T1

```text
Apruebo el relevamiento y el plan general de U21-bis/C4 registrado en Engram #1773 y #1774, con las decisiones y precisiones siguientes.

Respondé íntegramente en español. Respetá AGENTS.md, Gentle AI, ODD, RDD y Engram, incluyendo las asignaciones vigentes de modelos para los workers.

## Decisiones funcionales aprobadas

### D10 — Alcance

C4 permite solicitar exclusivamente nuevas responsabilidades sobre adultos activos de la propia familia y deportistas con vínculo familiar ACTIVO.

El adulto puede estar DECLARADO y no tener cuenta.

La responsabilidad no verifica identidad, representación legal ni concede permisos.

No modificar ni reemplazar vigencias existentes mediante solicitudes familiares. Su gestión continúa siendo administrativa mediante los mecanismos existentes.

No incorporar confirmaciones conjuntas con C3, nuevas cuentas, adjuntos, cambios de identidad ni nuevos permisos.

### D11 — Ciclo, duplicados e idempotencia

- Máximo inicial configurable de cinco solicitudes abiertas de C4 por familia.
- Una única solicitud abierta por familia, tutor y deportista.
- Corrección del tipo declarado permitida.
- No permitir cambiar las personas seleccionadas: retirar y volver a solicitar.
- Retiro permitido mientras la solicitud esté abierta.
- Protección de idempotencia inicial configurable de 100 claves por familia durante 30 días.
- Cuotas lógicas independientes de C3, con límites físicos explícitos y acotados.

Reutilizar los mecanismos de idempotencia probados en C3 cuando sea compatible, sin duplicar innecesariamente la infraestructura.

Garantizar separación de tipos de operación y evitar colisiones entre claves de C3 y C4.

Una clave vigente con idéntico contenido reproduce la respuesta original. Con contenido diferente devuelve 409.

Una nueva clave para una solicitud abierta con idénticos datos devuelve la solicitud existente sin duplicarla, conservando la semántica de idempotencia y respetando la capacidad de almacenamiento.

Una solicitud abierta para las mismas personas con un tipo declarado diferente devuelve conflicto.

Una responsabilidad ya vigente no debe duplicarse, reemplazarse ni modificarse mediante este flujo.

Documentá los códigos HTTP, la capacidad física y las transiciones exactas antes de implementarlos. No asumir compatibilidad de los contratos sin comprobarla.

### D12 — Pérdida de elegibilidad

Revalidar la elegibilidad al confirmar una solicitud.

Si el vínculo dejó de estar activo o el adulto dejó de ser elegible, impedir la confirmación sin abrir vigencias ni modificar permisos.

No introducir cancelaciones automáticas.

Permitir que ADMIN observe o rechace la solicitud y que la familia, cuando siga autorizada a gestionar sus propias solicitudes, pueda retirarla.

Las consultas de solicitudes propias no deben recuperar ni revelar datos de fichas o personas cuyo acceso se haya perdido.

Cualquier confirmación posterior requiere una nueva acción explícita y comprobación de elegibilidad.

### D13 — Motivos

Reutilizar el catálogo cerrado de C3:

- DATOS_INCOMPLETOS.
- NO_PUDIMOS_VERIFICAR.
- CONTACTE_AL_CLUB.

Detalle adicional acotado únicamente al observar, conforme a las garantías de privacidad existentes.

### D14 — Activación y retención

Feature flag independiente de C4, deshabilitada por defecto.

Mantener operativos C3 y las consultas existentes de responsables.

Las operaciones de C4 deshabilitadas deben fallar de forma cerrada, sin modificar los contratos existentes.

No eludir mediante C4 las restricciones de la gestión administrativa de responsabilidades vigente. Documentar la interacción exacta entre ambas banderas.

Conservar las solicitudes terminales y la auditoría. No implementar purgas ni activar C4 en producción.

Los límites y políticas definitivas de producción siguen pendientes de confirmación con el club.

## Organización del trabajo

- T1: persistencia y API familiar.
- T2: resolución administrativa transaccional.
- T3: frontend familiar y administrativo.
- T4: verificación integral y preparación de demostración.

Autorizo crear la rama feat/u21-bis-c4-responsabilidades y el worktree ~/worktrees/banfield-u21bis-c4 sobre e1fad07fa4984a25e9d8601607ed3be379230d59, previa revalidación de la base.

## Implementación autorizada: únicamente T1

- Versioná el diseño aprobado y prepará la unidad ODD correspondiente.
- Comprobá la disponibilidad de V24.
- Implementá la persistencia aditiva y el detalle tipado de solicitudes de responsabilidad.
- Implementá los contratos familiares de alta, consulta, corrección y retiro.
- Garantizá aislamiento por escuela y familia.
- Aplicá validaciones de elegibilidad, concurrencia optimista e idempotencia.
- Garantizá que C3 conserve sus contratos y comportamiento.
- Verificá las restricciones y permisos reales de PostgreSQL.

Si encontrás una contradicción material entre estas decisiones y las invariantes existentes, detenete antes de introducir una solución no aprobada.

## Verificación

Aplicá pruebas en rojo y verde conforme a ODD.

Incluí pruebas unitarias, WebMvc/OpenAPI y PostgreSQL real para:

- Migración desde V23.x poblada.
- Conservación de solicitudes de C3.
- Aislamiento entre escuelas y familias.
- Familias que comparten un deportista.
- Referencias ajenas e inexistentes indistinguibles.
- Adultos sin cuenta.
- Vínculos inactivos.
- Responsabilidades vigentes.
- Duplicados concurrentes.
- Idempotencia y cuotas independientes.
- Corrección y cancelación versionadas.
- Bandera apagada.
- Privacidad ante pérdida de elegibilidad.

Aplicá RDD al candidato según su riesgo y solicitá el consentimiento específico cuando corresponda.

## Restricciones

- No iniciar T2, T3 ni T4.
- No iniciar C5 ni U22.
- No modificar migraciones históricas.
- No modificar Supabase ni producción.
- No modificar el checkout principal.
- No modificar el worktree de C3.
- No incorporar la documentación independiente de C2.
- No tocar los datos, contenedores, volúmenes ni scripts de demostración.
- No hacer push, PR ni merge.
- No realizar un rediseño visual.
- No instalar herramientas ni dependencias innecesarias.

Conservá los seguimientos técnicos de C3 fuera de este alcance.

Persistí las decisiones aprobadas, el progreso y las verificaciones en ODD y Engram.

Al finalizar T1, presentá el candidato, contratos implementados, resultados de pruebas, estado RDD, riesgos residuales y condiciones necesarias para comenzar T2.
```

### L2 — Preflight

- `origin/main` local y Git HEAD de la rama nueva coinciden con el merge aprobado. `V24` libre en la base. Worktree C4 aislado; el principal, C3, C2 y la demostración quedan intactos. Engram #1773/#1774 describen el relevamiento previo.

### L3 — Contrato y evidencia de implementación

- Contrato versionado: `docs/U21-BIS-C4-RESPONSABILIDADES.md`. Alta/página/detalle/corrección/retiro; sin resolución ni apertura de vigencias en T1.
- V24 agrega el detalle y el registro de claves separado, con FKs de alcance y discriminadores en ambos sentidos. C3 conserva sus sentencias, rutas, cuotas y migraciones históricas. El servicio reutiliza la protección de errores de C3 y el timeout local; no hay cambio de permisos familiares.
- RED observado: `OpenApiResponsabilidadesTest` 1 fallo por ausencia de las rutas; integración HTTP C4 sobre e1fad07 y PostgreSQL 17.4, 1 fallo 201 esperado / 404 observado. Se documentaron los códigos, transiciones y límites antes de agregar código.
- Suite normal: `./mvnw -o test`, 1561/1561. El laboratorio usó copia aislada y permiso de ejecución por el attach local de Mockito; no se instalaron dependencias.
- PostgreSQL 17.4 real, clúster descartable en loopback separado y fixture de conexión temporal en una copia, sin alterar el fixture versionado ni tocar la demostración. V24 desde V23.4 poblada y roles reales: 1/1. Regresión C3: V23 10/10, API 32/32 y bandera apagada 1/1. API C4 activa 7/7; apagada con C3 activo y rol FAMILIA vigente 1/1. Total de escenarios PostgreSQL distintos: 52. La limpieza de la vigencia se cambió a rollback de la transacción de prueba, sin desactivar restricciones.
- Condición para T2: el trigger de V23.4 sigue impidiendo resoluciones desde el login común y etiqueta el evento con `SOLICITUD_DEPORTISTA_`. Para T2 se requiere soporte de auditoría por tipo y resultado de vigencia, con login dedicado, orden de bloqueos y revalidación de elegibilidad. No se cambia ese trigger en T1.
- Riesgo: ítems 1/2/4 (migración y constraints sobre datos, límites y alcance, serialización por familia). RDD encendido por defecto; consentimiento específico pendiente, sin acceso a producción.
- Verificación independiente `odd-verify` (`gpt-6.2-sol`, `medium`): sin bloqueantes para S1–S6 dentro de T1; sonda WebMvc/OpenAPI y unitarias 5/5 (Mockito como agente local preinstalado). No se ejecutó E2E ni la suite PostgreSQL global: se verificó el conjunto focal C4 y la regresión C3.
