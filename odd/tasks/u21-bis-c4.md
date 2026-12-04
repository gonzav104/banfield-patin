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



### S7 · T2 — Diseño previo a la implementación

Documentá el contrato exacto de T2 antes de modificar código.

Definí:

- Acciones administrativas admitidas para solicitudes de responsabilidad.
- Despacho según el tipo persistido de solicitud.
- Compatibilidad con el contrato existente de C3.
- Interacción entre la bandera de C4 y la bandera de gestión administrativa de responsabilidades.
- Orden global de adquisición de bloqueos.
- Frontera de confianza y privilegios de la conexión administrativa dedicada.
- Transiciones de estado y códigos HTTP.
- Semántica ante una responsabilidad vigente creada concurrentemente.
- Resultado registrado al confirmar la responsabilidad.
- Auditoría específica para C4.
- Tratamiento de fallos de permisos, auditoría y concurrencia.

Si alguna decisión de negocio material no está cubierta por D10–D14, detenete y consultame antes de implementarla.

### S8 · T2 — Resolución administrativa

Implementá:

- Consulta y detalle administrativo de solicitudes de responsabilidad, reutilizando la infraestructura de C3 cuando sea compatible.
- Filtro explícito por tipo de solicitud.
- Confirmación, observación y rechazo.
- Control de concurrencia mediante versionEsperada.
- Motivos cerrados aprobados en D13.
- Detalle acotado únicamente para observaciones.
- Registro de la responsabilidad utilizando el modelo vigente de vigencias tutor–deportista.

La confirmación debe comprobar nuevamente:

- Escuela correspondiente.
- Familia autorizada.
- Adulto activo y perteneciente a esa familia.
- Vínculo ACTIVO entre familia y deportista.
- Estado y versión de la solicitud.
- Ausencia de una responsabilidad vigente incompatible con el alta.
- Banderas habilitadas y restricciones administrativas existentes.

No modificar, reemplazar ni revocar una vigencia existente mediante este flujo.

No confirmar solicitudes cuya elegibilidad se haya perdido.

### S9 · T2 — Seguridad y atomicidad

- Mantener ADMIN, MFA, CSRF y aislamiento por escuela.
- Utilizar la conexión administrativa dedicada conforme a la frontera de confianza existente.
- No ampliar privilegios del rol común.
- No permitir que un UUID de ADMIN aportado por un cliente sustituya la autorización real.
- Distinguir las resoluciones C3 y C4 en auditoría.
- Registrar el resultado de vigencia sin duplicar datos personales.
- Garantizar atomicidad entre vigencia, resolución y auditoría.
- Verificar la participación de JPA y JDBC en la misma transacción y conexión física cuando corresponda.
- Ante cualquier fallo de permisos o auditoría, revertir la operación completa.
- Mantener respuestas cerradas ante fallos de infraestructura.

No modificar familia_deportista, permisos efectivos, cuentas, identidad ni documentación como efecto de una resolución C4.

### S10 · T2 — Concurrencia

No encadenar los servicios existentes sin comprobar sus órdenes de bloqueo.

Establecé un orden compatible con:

- Resolución de solicitudes.
- Creación administrativa de vigencias.
- Revocación del vínculo familiar.
- Inactivación de tutores.
- Corrección y retiro de solicitudes.
- Resoluciones simultáneas.

Comprobá las garantías mediante PostgreSQL real, no únicamente mediante mocks.

Si la solución requiere modificar sustancialmente un contrato existente, ampliar privilegios o cambiar invariantes aprobadas, detenete y presentá la propuesta.

### S11 · T2 — Verificación

Aplicá ODD con evidencia en rojo y verde.

Incluí pruebas unitarias, WebMvc/OpenAPI y PostgreSQL 17 real para:

- Confirmación válida de un adulto declarado sin cuenta.
- Observación y rechazo.
- Resolución con versión obsoleta.
- Doble confirmación concurrente.
- Creación directa de una vigencia concurrente con la resolución.
- Revocación del vínculo antes y después de confirmar.
- Inactivación del adulto concurrente.
- Aislamiento entre escuelas y familias.
- Familias distintas que comparten un deportista.
- Autorización ADMIN, MFA y CSRF.
- Permisos insuficientes del rol común y del dedicado.
- Fallo de auditoría y rollback completo.
- Invariancia de los permisos efectivos.
- Combinaciones relevantes de las banderas C3, C4 y gestión administrativa de responsabilidades.
- Regresión de los contratos compartidos con C3.

Ejecutá la suite normal completa y la suite PostgreSQL global antes del cierre técnico de T2. No atribuyas a esas suites resultados anteriores.

Aplicá verificación independiente de los cambios de alto riesgo.

### S12 · T2 — RDD

Prepará candidatos acotados y coherentes conforme a las instrucciones vigentes.

Solicitá consentimiento específico cuando corresponda. No reutilices el reconocimiento de T1 para los cambios nuevos.

Persistí los hallazgos, correcciones y recibos conforme al procedimiento nativo.

### S13 · T2 — Restricciones

- No iniciar T3 ni T4.
- No iniciar C5 ni U22.
- No modificar migraciones históricas.
- No ampliar el alcance funcional aprobado.
- No modificar Supabase ni producción.
- No tocar el entorno de demostración, su base, volumen ni scripts.
- No modificar otros worktrees ni el checkout principal.
- No incorporar la documentación independiente de C2.
- No hacer push, PR ni merge.
- No realizar rediseños visuales.
- No instalar herramientas o dependencias innecesarias.

### S14 · D15 — Privilegios del rol dedicado

Autorizo conceder exclusivamente EXECUTE a banfield_resolucion_admin sobre las dos nuevas funciones acotadas de C4:

- Consulta del detalle administrativo.
- Resolución administrativa.

Condiciones obligatorias:

- Sin nuevos accesos directos a tablas.
- Sin nuevos privilegios para banfield_runtime ni PUBLIC.
- Sin ampliar membresías de roles.
- Sin modificar los contratos ni privilegios existentes de C3.
- Mantener ADMIN, MFA, CSRF y aislamiento por escuela como parte de la frontera de confianza.
- Si se utiliza SECURITY DEFINER, garantizar propietario apropiado, search_path seguro, referencias calificadas y revocación explícita de EXECUTE a PUBLIC dentro de la migración.
- Evitar ventanas intermedias de permisos excesivos durante la aplicación de V25.
- Demostrar los permisos efectivos mediante PostgreSQL 17 real y conexiones con los roles correspondientes.

### S15 · D16 — Responsabilidad ya vigente

Si al confirmar una solicitud existe una vigencia tutor–deportista, devolver HTTP 409 con código RESPONSABILIDAD_YA_VIGENTE, incluso cuando coincida el tipo declarado.

En ese escenario:

- No modificar ni reemplazar la vigencia.
- No modificar el estado ni la versión de la solicitud.
- No registrar una confirmación exitosa.
- No modificar permisos, vínculos familiares, identidad ni cuentas.
- Permitir que ADMIN posteriormente observe o rechace la solicitud mediante una nueva acción explícita.

Respetar el formato de errores vigente.

### S16 · Concurrencia

Autorizo evaluar e implementar el orden de bloqueos propuesto:

familia → solicitud → deportista con NOWAIT → tutor y vínculo → marcas de V16.

Este orden es una hipótesis técnica que debe demostrarse mediante PostgreSQL 17 real.

Verificá especialmente:

- Alta administrativa directa concurrente.
- Doble confirmación.
- Revocación del vínculo.
- Inactivación del tutor.
- Corrección y retiro concurrentes.
- Fallos de adquisición NOWAIT y rollback.
- Ausencia de modificaciones parciales.
- Ausencia de regresiones en las operaciones existentes de C3 y de vigencias.

No introducir reintentos automáticos que reproduzcan una decisión administrativa sin nueva confirmación del usuario.

Si el orden propuesto resulta incompatible con las invariantes existentes, detenete y presentá la evidencia y una alternativa.

## Tasks

- [x] T1 · S1–S6 · en línea tras mapa delegado; riesgo 1/2/4; verificado y aprobado por RDD. Candidato `e3ae59f`; evidencia en L3–L4.
- [ ] T2 · S1–S5, S7–S16 · en línea tras mapa delegado; riesgos 1/2/3/4; D15/D16 aprobadas (L6); implementación y verificación cerradas en L7–L8; RDD pendiente.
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

### L4 — Cierre de la revisión RDD de T1

- Consentimiento específico: `granted`. Candidato `e3ae59f96df2a77e91d98c719d6119976d87254c`, árbol `fc0d955643d884e9ee05905748a9338ddd58df0a`. Los cuatro lentes nativos aprobaron, sin bloqueantes ni transición de corrección. El reconocimiento exacto devolvió `gentle-ai.review-acknowledged/v1`, `action=acknowledged` y `authority=burned` para el linaje `review-47811a6588179f2b`, revisión consumida `sha256:eafe1f09c4c23e774641e951ef6bc8051ff50f11ba11e4684c538d89d63e663b`.
- Avisos no bloqueantes, para seguimientos separados; no reabren la revisión:
  - **R1-001:** documentar y reevaluar la frontera de confianza del rol interno de ejecución. La bandera y la auditoría C4 se aplican en el backend; el revisor no identificó una vía HTTP que eluda esos controles.
  - **R2-001:** documentar el orden de despliegue: aplicar V24, ejecutar `backend/ops/postgresql/autorizar-runtime-c4.sql` como propietario del esquema y verificar los permisos antes de habilitar C4.
  - **R3-001:** cubrir el detalle con el rol real de ejecución, antes y después de revocar el acceso.
  - **R3-002:** cubrir dos cuentas de la misma familia: cuota y solicitud abierta compartidas, repeticiones independientes.
  - **R4-001:** medir el bloqueo de V24 con datos representativos y tráfico C3 antes de desplegarla, aun con C4 apagada.
- Sin correcciones, reejecución de pruebas, publicación ni inicio de T2. El candidato versionado permanece intacto; este cierre queda en la bitácora local y en Engram.

### L5 — Autorización exclusiva y diseño previo de T2

```text
Acepto el cierre de T1 de U21-bis/C4 sobre el candidato e3ae59f96df2a77e91d98c719d6119976d87254c, aprobado y reconocido mediante review-47811a6588179f2b.

Autorizo exclusivamente la implementación de T2 — Resolución administrativa de solicitudes de responsabilidad.

Respondé íntegramente en español. Respetá AGENTS.md, Gentle AI, ODD, RDD y Engram, incluyendo las asignaciones vigentes de los workers.

## 1. Recuperación y alcance

- Recuperá Engram #1773, #1775, #1781 y el cierre RDD registrado en ODD L4.
- Verificá HEAD, rama, worktree y candidato reconocido.
- Conservá el commit de T1 intacto.
- Recuperá las decisiones D10–D14 aprobadas.
- Relevá los servicios existentes de vigencias tutor–deportista, resolución C3, permisos PostgreSQL y auditoría.
- Clasificá los cinco avisos no bloqueantes de T1 según su relación con T2.

No reabras el linaje reconocido ni repitas verificaciones cuya evidencia siga vigente.

## 2. Diseño previo a la implementación

Documentá el contrato exacto de T2 antes de modificar código.

Definí:

- Acciones administrativas admitidas para solicitudes de responsabilidad.
- Despacho según el tipo persistido de solicitud.
- Compatibilidad con el contrato existente de C3.
- Interacción entre la bandera de C4 y la bandera de gestión administrativa de responsabilidades.
- Orden global de adquisición de bloqueos.
- Frontera de confianza y privilegios de la conexión administrativa dedicada.
- Transiciones de estado y códigos HTTP.
- Semántica ante una responsabilidad vigente creada concurrentemente.
- Resultado registrado al confirmar la responsabilidad.
- Auditoría específica para C4.
- Tratamiento de fallos de permisos, auditoría y concurrencia.

Si alguna decisión de negocio material no está cubierta por D10–D14, detenete y consultame antes de implementarla.

## 3. Resolución administrativa

Implementá:

- Consulta y detalle administrativo de solicitudes de responsabilidad, reutilizando la infraestructura de C3 cuando sea compatible.
- Filtro explícito por tipo de solicitud.
- Confirmación, observación y rechazo.
- Control de concurrencia mediante versionEsperada.
- Motivos cerrados aprobados en D13.
- Detalle acotado únicamente para observaciones.
- Registro de la responsabilidad utilizando el modelo vigente de vigencias tutor–deportista.

La confirmación debe comprobar nuevamente:

- Escuela correspondiente.
- Familia autorizada.
- Adulto activo y perteneciente a esa familia.
- Vínculo ACTIVO entre familia y deportista.
- Estado y versión de la solicitud.
- Ausencia de una responsabilidad vigente incompatible con el alta.
- Banderas habilitadas y restricciones administrativas existentes.

No modificar, reemplazar ni revocar una vigencia existente mediante este flujo.

No confirmar solicitudes cuya elegibilidad se haya perdido.

## 4. Seguridad y atomicidad

- Mantener ADMIN, MFA, CSRF y aislamiento por escuela.
- Utilizar la conexión administrativa dedicada conforme a la frontera de confianza existente.
- No ampliar privilegios del rol común.
- No permitir que un UUID de ADMIN aportado por un cliente sustituya la autorización real.
- Distinguir las resoluciones C3 y C4 en auditoría.
- Registrar el resultado de vigencia sin duplicar datos personales.
- Garantizar atomicidad entre vigencia, resolución y auditoría.
- Verificar la participación de JPA y JDBC en la misma transacción y conexión física cuando corresponda.
- Ante cualquier fallo de permisos o auditoría, revertir la operación completa.
- Mantener respuestas cerradas ante fallos de infraestructura.

No modificar familia_deportista, permisos efectivos, cuentas, identidad ni documentación como efecto de una resolución C4.

## 5. Concurrencia

No encadenar los servicios existentes sin comprobar sus órdenes de bloqueo.

Establecé un orden compatible con:

- Resolución de solicitudes.
- Creación administrativa de vigencias.
- Revocación del vínculo familiar.
- Inactivación de tutores.
- Corrección y retiro de solicitudes.
- Resoluciones simultáneas.

Comprobá las garantías mediante PostgreSQL real, no únicamente mediante mocks.

Si la solución requiere modificar sustancialmente un contrato existente, ampliar privilegios o cambiar invariantes aprobadas, detenete y presentá la propuesta.

## 6. Verificación

Aplicá ODD con evidencia en rojo y verde.

Incluí pruebas unitarias, WebMvc/OpenAPI y PostgreSQL 17 real para:

- Confirmación válida de un adulto declarado sin cuenta.
- Observación y rechazo.
- Resolución con versión obsoleta.
- Doble confirmación concurrente.
- Creación directa de una vigencia concurrente con la resolución.
- Revocación del vínculo antes y después de confirmar.
- Inactivación del adulto concurrente.
- Aislamiento entre escuelas y familias.
- Familias distintas que comparten un deportista.
- Autorización ADMIN, MFA y CSRF.
- Permisos insuficientes del rol común y del dedicado.
- Fallo de auditoría y rollback completo.
- Invariancia de los permisos efectivos.
- Combinaciones relevantes de las banderas C3, C4 y gestión administrativa de responsabilidades.
- Regresión de los contratos compartidos con C3.

Ejecutá la suite normal completa y la suite PostgreSQL global antes del cierre técnico de T2. No atribuyas a esas suites resultados anteriores.

Aplicá verificación independiente de los cambios de alto riesgo.

## 7. RDD

Prepará candidatos acotados y coherentes conforme a las instrucciones vigentes.

Solicitá consentimiento específico cuando corresponda. No reutilices el reconocimiento de T1 para los cambios nuevos.

Persistí los hallazgos, correcciones y recibos conforme al procedimiento nativo.

## 8. Restricciones

- No iniciar T3 ni T4.
- No iniciar C5 ni U22.
- No modificar migraciones históricas.
- No ampliar el alcance funcional aprobado.
- No modificar Supabase ni producción.
- No tocar el entorno de demostración, su base, volumen ni scripts.
- No modificar otros worktrees ni el checkout principal.
- No incorporar la documentación independiente de C2.
- No hacer push, PR ni merge.
- No realizar rediseños visuales.
- No instalar herramientas o dependencias innecesarias.

Conservá los avisos de T1 y C3 que queden fuera del alcance de esta unidad.

Al finalizar, presentá los contratos, decisiones técnicas, orden de bloqueos, cambios de persistencia y permisos, resultados de pruebas, candidatos, estado RDD y riesgos residuales.

Persistí el avance en ODD y Engram. Detenete antes de iniciar T3.
```

- Verificados HEAD, árbol y worktree contra L4 y Engram #1773/#1775/#1781/#1782. No se ejecutó el linaje reconocido.
- Mapa delegado `odd-explorer` (`gpt-6-luna`, `medium`), luego cotejo del padre: los grants C3 se limitan a C3 y T1 concede acciones solo al rol familiar interno. T2 requiere EXECUTE nuevo para el login dedicado. Véase [diseño previo](../../docs/U21-BIS-C4-T2-RESOLUCION.md).
- Bloqueo humano según la autorización de T2: aprobar las dos funciones nuevas para el login dedicado sin nuevos grants al rol común, y confirmar el tratamiento conservador de una vigencia concurrente. T2 permanece sin código, migraciones, grant, RED/GREEN, candidato ni RDD nuevo; T3 y T4 no autorizados.

### L6 — Aprobación de D15/D16 y reanudación exclusiva de T2

```text
Apruebo ambas decisiones pendientes de T2.

Registralas como D15 y D16 en el diseño de C4, ODD y Engram.

### D15 — Privilegios del rol dedicado

Autorizo conceder exclusivamente EXECUTE a banfield_resolucion_admin sobre las dos nuevas funciones acotadas de C4:

- Consulta del detalle administrativo.
- Resolución administrativa.

Condiciones obligatorias:

- Sin nuevos accesos directos a tablas.
- Sin nuevos privilegios para banfield_runtime ni PUBLIC.
- Sin ampliar membresías de roles.
- Sin modificar los contratos ni privilegios existentes de C3.
- Mantener ADMIN, MFA, CSRF y aislamiento por escuela como parte de la frontera de confianza.
- Si se utiliza SECURITY DEFINER, garantizar propietario apropiado, search_path seguro, referencias calificadas y revocación explícita de EXECUTE a PUBLIC dentro de la migración.
- Evitar ventanas intermedias de permisos excesivos durante la aplicación de V25.
- Demostrar los permisos efectivos mediante PostgreSQL 17 real y conexiones con los roles correspondientes.

### D16 — Responsabilidad ya vigente

Si al confirmar una solicitud existe una vigencia tutor–deportista, devolver HTTP 409 con código RESPONSABILIDAD_YA_VIGENTE, incluso cuando coincida el tipo declarado.

En ese escenario:

- No modificar ni reemplazar la vigencia.
- No modificar el estado ni la versión de la solicitud.
- No registrar una confirmación exitosa.
- No modificar permisos, vínculos familiares, identidad ni cuentas.
- Permitir que ADMIN posteriormente observe o rechace la solicitud mediante una nueva acción explícita.

Respetar el formato de errores vigente.

### Concurrencia

Autorizo evaluar e implementar el orden de bloqueos propuesto:

familia → solicitud → deportista con NOWAIT → tutor y vínculo → marcas de V16.

Este orden es una hipótesis técnica que debe demostrarse mediante PostgreSQL 17 real.

Verificá especialmente:

- Alta administrativa directa concurrente.
- Doble confirmación.
- Revocación del vínculo.
- Inactivación del tutor.
- Corrección y retiro concurrentes.
- Fallos de adquisición NOWAIT y rollback.
- Ausencia de modificaciones parciales.
- Ausencia de regresiones en las operaciones existentes de C3 y de vigencias.

No introducir reintentos automáticos que reproduzcan una decisión administrativa sin nueva confirmación del usuario.

Si el orden propuesto resulta incompatible con las invariantes existentes, detenete y presentá la evidencia y una alternativa.

### Continuidad

Autorizo retomar exclusivamente T2 conforme al plan anterior y a estas decisiones adicionales.

Recuperá Engram #1783 y ODD L5.

Aplicá V25 de manera aditiva, sin modificar migraciones históricas.

Completá la implementación, las pruebas en rojo y verde, la suite normal completa, la suite PostgreSQL global y la verificación independiente.

Aplicá RDD a los candidatos nuevos y solicitá consentimiento específico cuando corresponda.

Mantené todas las restricciones anteriores:

- No iniciar T3, T4, C5 ni U22.
- No modificar el entorno de demostración ni sus datos.
- No modificar Supabase ni producción.
- No publicar ni integrar cambios.
- No reabrir el linaje reconocido de T1.

Conservá los seguimientos no bloqueantes que queden fuera del alcance de T2.

Persistí las decisiones, la implementación y la evidencia en ODD y Engram.

Al finalizar, presentá el candidato, los permisos efectivos, las garantías transaccionales, los resultados de concurrencia y pruebas, el estado RDD y los riesgos residuales.
```

### L7 — Implementación de resolución administrativa y verificación focal

- RED en PostgreSQL 17.11 frente a `e3ae59f`: la bandeja `tipo=RESPONSABILIDAD` devolvió 400 en lugar de 200. Primera fase GREEN: 5 escenarios PostgreSQL nuevos. Foco ampliado: 29 unitarias/WebMvc/OpenAPI y 16 PostgreSQL, todos aprobados. Escenario adicional de revocación en curso y suites globales pendientes de readback.
- V25 conserva referencias por solicitud, escuela, familia, tutor y deportista sin conceder DML. Las ACL se cierran dentro de la migración; el script concede exclusivamente los dos EXECUTE de D15 al login dedicado. El test migra desde V24 poblada bajo propietario real, usa conexiones del rol común y del dedicado, y fuerza un fallo en el evento de resolución: revierte vigencia, resultado, estado, versión y auditoría de vigencia.
- Despacho por tipo persistido; bandeja C3 sigue siendo predeterminada. C4 solo confirma con ambas banderas. La resolución usa JDBC en la transacción sobre la conexión dedicada; no llama a JPA ni encadena altas directas. Los escenarios PostgreSQL prueban NOWAIT, doble confirmación, D16, inactivación del tutor, corrección/retiro concurrentes, revocación antes/después, grupos que comparten deportista y respuesta cerrada sin permisos.

### L8 — Corrección y pruebas de concurrencia antes de congelar el candidato

- Primera pasada global sobre el snapshot previo a la corrección independiente: 1565/1565 normal y 1201/1201 PostgreSQL 17.11; no se atribuyen al candidato final.
- Revisión independiente `odd-verify` (`gpt-6.2-sol`, `medium`): primera sonda PG 2/2 (ACL/rollback V25 y revocación que gana primero). Encontró que C4 aceptaba `deportistaId: null` al compartir adaptador con C3 y que faltaba forzar la carrera de revocación inversa.
- Corrección acotada: distinguir presencia de un campo de su valor en el adaptador HTTP, sin cambiar qué acepta C3. RED del regresor: 200 en vez de 400 antes del ajuste. GREEN final: 4 unitarias/WebMvc y 17 PostgreSQL. Ambas direcciones de revocación usan dos conexiones y bloqueos observados; si gana la revocación, resultado/vigencia/auditoría de confirmación no se escriben.
- Diferencial HTTP C3 (8 peticiones de bandeja, resoluciones y validaciones; incluye campo nulo explícito y UUID): mismos códigos y cuerpos contra e3ae59f y el árbol corregido. Las pruebas temporales del diferencial no se versionan.
- Recheck independiente acotado: 2/2 WebMvc/OpenAPI y 2/2 carreras en PostgreSQL 17.11; ambos hallazgos resueltos. Spot check del padre 2/2 WebMvc/OpenAPI.
- Suites finales sobre los mismos 16 archivos backend del candidato, comparación byte a byte sin diferencias: `./mvnw -o test` 1565/1565 y `DOCKER_HOST=unix:///var/run/docker.sock ./mvnw -o -Pdb-tests test` 1202/1202 en PostgreSQL 17.11; cero fallos, errores u omitidas. La suite global final incluye la nueva revocación concurrente. Sin consentimiento RDD de T2 todavía.
- Unidad T2 única y coherente por atomicidad: V25, grants, resolución/consulta y sus pruebas. Supera la heurística de ~400 líneas por la cobertura transaccional, regresión y bitácora, sin separar la evidencia del comportamiento.
