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

### S17 · T3-A — Portal familiar

- Consulta de solicitudes de responsabilidad propias.
- Formulario para seleccionar un deportista elegible.
- Selección de un adulto activo de la propia familia, aunque no tenga cuenta.
- Selección del tipo de responsabilidad admitido por el backend.
- Envío de la solicitud con idempotencia.
- Estados de carga, éxito, error y ausencia de registros.
- Tratamiento de las cuotas, duplicados y errores previstos por T1.
- Respeto de la feature flag de C4.

No utilizar búsquedas por DNI ni permitir introducir identificadores arbitrarios desde el formulario.

La interfaz debe explicar que registrar una responsabilidad no concede permisos, no verifica identidad y no acredita representación legal.

No duplicar innecesariamente los mecanismos de idempotencia de C3.

### S18 · T3-B — Seguimiento familiar

- Listado y detalle de solicitudes propias.
- Representación de los estados persistidos.
- Visualización de los motivos de observación y rechazo permitidos.
- Corrección exclusiva del tipo declarado.
- Retiro de solicitudes abiertas.
- Confirmación explícita de acciones cuando corresponda.
- Concurrencia optimista mediante la versión observada.
- Manejo de conflictos 409 sin reintentos automáticos de mutaciones versionadas.

Decisión del usuario (L15): las familias deben poder identificar sus solicitudes; el cambio de contrato aditivo quedó autorizado en L16.

No permitir cambiar el tutor ni el deportista de una solicitud existente.

Si se pierde la elegibilidad, respetar la representación redactada que entrega el backend.

No recuperar datos ocultos desde otras consultas, cachés o registros anteriores.

### S19 · T3-C — Administración

- Filtro explícito entre solicitudes de incorporación y responsabilidades.
- Detalle según el tipo persistido de solicitud.
- Visualización del adulto, deportista y responsabilidad declarada según los permisos efectivos.
- Confirmación, observación y rechazo.
- Catálogo cerrado de motivos.
- Detalle de observación de 1 a 500 caracteres después de recortarlo.
- Confirmación explícita antes de registrar la vigencia.
- Manejo del conflicto RESPONSABILIDAD_YA_VIGENTE.
- Manejo de versiones obsoletas y pérdida de elegibilidad.
- Respeto de las banderas de C4 y gestión administrativa de responsabilidades.

Ante un conflicto, actualizar el detalle cuando corresponda y exigir una nueva decisión explícita.

No repetir automáticamente la resolución.

Confirmar una solicitud no debe modificar vínculos familiares, cuentas, identidad ni permisos efectivos.

### S20 · T3 — Seguridad y experiencia

- Aislamiento de cachés entre usuarios y familias.
- Limpieza de datos sensibles al cambiar de sesión.
- Respuestas asíncronas recibidas después de cerrar sesión o cambiar de cuenta.
- Datos que dejan de estar autorizados tras una revocación.
- Acciones pendientes durante cambios de permisos.
- Tratamiento de 401, 403, 404, 409, 429 y 503 conforme a los contratos reales.
- Ausencia de mutaciones automáticas ante conflictos.
- Ausencia de datos de otras familias que compartan un deportista.

El frontend no sustituye la autorización del backend.

- Formularios claros y breves.
- Etiquetas accesibles.
- Navegación por teclado.
- Manejo del foco.
- Mensajes de error comprensibles.
- Funcionamiento básico correcto en dispositivos móviles.
- Confirmaciones visibles de operaciones relevantes.

No realizar un rediseño general, introducir otro sistema de diseño ni modificar pantallas ajenas a C4.

### S21 · T3 — Verificación y exclusiones

Aplicá pruebas en rojo y verde conforme a ODD.

- Selección exclusiva de adultos y deportistas elegibles.
- Adultos declarados sin cuenta.
- Alta exitosa y reenvío idempotente.
- Solicitud duplicada y cuotas agotadas.
- Corrección y retiro versionados.
- Pérdida de acceso.
- Cambio de sesión durante consultas y mutaciones.
- Bandeja C3 sin regresiones.
- Filtrado y detalle C4.
- Confirmación, observación y rechazo.
- Detalle de observación inválido.
- Responsabilidad ya vigente.
- Conflictos de versión.
- Banderas habilitadas y deshabilitadas.
- Accesibilidad y funcionamiento móvil.

Ejecutá la suite integral de frontend, lint, typecheck y build antes del cierre técnico de T3.

Reutilizá la evidencia de backend de T2 únicamente si el código correspondiente permanece intacto.

Reservá la consolidación de E2E reales y la verificación integral de publicación para T4.

Si detectás que el contrato OpenAPI actual impide representar correctamente los campos por acción, documentá la limitación y presentá la corrección propuesta antes de modificar el backend reconocido.

- No iniciar T4, C5 ni U22.
- No modificar código backend reconocido sin autorización adicional.
- No modificar migraciones.
- No modificar Supabase ni producción.
- No tocar el entorno de demostración, su base, volumen ni scripts.
- No modificar el checkout principal ni otros worktrees.
- No incorporar la documentación independiente de C2.
- No hacer push, PR ni merge.
- No instalar dependencias innecesarias.
- No emprender el rediseño visual general.

## Tasks

- [x] T1 · S1–S6 · en línea tras mapa delegado; riesgo 1/2/4; verificado y aprobado por RDD. Candidato `e3ae59f`; evidencia en L3–L4.
- [x] T2 · S1–S5, S7–S16 · en línea tras mapa delegado; riesgos 1/2/3/4; D15/D16 aprobadas (L6); implementación `2ea7ce6` (L7–L8), corrección y candidato reconocido `75f7bb5` (L9), suites finales aprobadas.
- [x] T3-A · S1–S6, S17, S20–S21 · contratos, consultas y alta familiar; escritura delegada en paralelo; riesgo 2. Commit `989a761` (L25).
- [x] T3-B · S1–S6, S18, S20–S21 · seguimiento, corrección y retiro; riesgo 2/4. Commit `989a761` (L25).
- [x] T3-C · S7–S16, S19–S21 · bandeja y resolución administrativa; escritura delegada en paralelo; riesgo 2/3/4. Commit `bffc6bc` (L25).
- [x] T3-D · S17, S19–S21 · inline · sesión sin verificar, elegibilidad, recuperación y foco; riesgo 2. Commits `c5059fe`, `989a761`, `bffc6bc` (L25).
- [x] T3-E · S3, S8, S9, S18, S19 · inline · `referencias` aditivas en contratos T1/T2, sin migración; riesgo 2/3. Commit `3a3ca70` (L25).
- [x] T3-F · S17–S21 · inline · consumo de `referencias`; riesgo 2. Commits `989a761`, `bffc6bc` (L25).
- [x] T3-G · S17–S21 · inline · lote H1–H4 y corrección R1; riesgo 2. Recheck R1 PASS (L23). Commits `c5059fe`, `989a761`, `bffc6bc` (L25).
- [x] P1 · S20 · inline · aislamiento de sesión entre pestañas y en `/admin/familias/nueva`; riesgo 2. Commit `5aab8bc` (L28).
- [x] T4-1 · S6 · inline · entorno E2E descartable con C4 y línea base de la suite real; riesgo 5. Commit `59d128f`.
- [x] T4-2 · S6, S20 · inline · E2E reales de C4 y P1; riesgo 2/5. Commit `59d128f`. Reabierta por L32 y cerrada en L33 (`b3a79da`).
- [x] T4-3 · S6, S21 · inline · móvil y accesibilidad en navegador. Ver L31. Reabierta por L32 y cerrada en L33 (`b3a79da`).
- [x] T4-4 · S6 · inline · suites completas, preparación de la demostración y propuesta de PRs. Ver L31. Reabierta por L32 y cerrada en L33 (`b3a79da`).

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

### L9 — Cierre RDD de T2 y verificación de la corrección

- Consentimiento específico recibido: `granted` sobre `2ea7ce688535dda08b2e18672322b66c8f2ea193`. Cuatro revisores nativos; el único bloqueante admitido, `R3-001`, era la longitud aplicada antes de recortar el detalle en `OBSERVAR` C4. RED: HTTP 400 en vez de 200 para 500 caracteres de texto con espacios externos.
- Corrección acotada, 96 líneas (91 altas, 5 bajas) de un plan de 100: `75f7bb57353bc58f09ae942feb21b9b4c9c3d3c5`, árbol `d8358472af202389c797fd4b14db9cf2f4249d6f`. Solo C4 mide el detalle después de recortarlo; se comprueba el límite y el valor persistido. C3 conserva el límite original. El diferencial independiente detectó una regresión transitoria (400→500 ante fallo de la consulta de tipo); RED explícito y recheck 2/2: el HTTP 400 y el JSON C3 coinciden byte por byte con la base ante ese fallo. 500 caracteres recortados en C4: 200; 501: 400. No se modifican SQL, permisos, transacciones ni el candidato T1.
- GREEN del commit de corrección: 30/30 focales Java/WebMvc/OpenAPI y `./mvnw -o test` 1566/1566, sin fallos, errores ni omitidas; fuentes de backend cotejadas con el commit. Un intento previo de suite normal sobre un snapshot superado falló por restricciones de sockets del sandbox y no se usa como evidencia. Otra corrida PostgreSQL sobre ese snapshot se canceló; no se atribuye al commit final.
- Validación dirigida nativa aprobada. Recibo `gentle-ai.review-acknowledged/v1`, linaje `review-1e41bb1128ad67d2`, destino `sha256:ad31c1eff15d625acd50d9d8b7947150a8897c31d21989534695d4530afce55c`, revisión consumida `sha256:c413ba4d5ac4e23ec4d65235ffb9de4a3a540ae8a7802dd0993c46db904c4fef`, autoridad consumida (`burned`). No reabrir el linaje.
- Avisos separados, no bloqueantes: `R2-001` — OpenAPI no expresa todas las restricciones de campos por acción; `R2-002` — la preparación HTTP PostgreSQL puede omitir el script de grants si no resuelve su ruta (la prueba de migración sí lo exige); `R4-001` — al revocar solo EXECUTE de escritura también queda indisponible el detalle C4, porque se comprueban juntos los dos permisos. No se corrigen en este candidato; conservar los seguimientos de C3 y T1.
- Suite PostgreSQL 17 global del commit corregido: `DOCKER_HOST=unix:///var/run/docker.sock ./mvnw -o -Pdb-tests test` — 1202/1202, sin fallos, errores ni omitidas, 08:11, PostgreSQL 17.11, en Testcontainers descartable. Incluye 17/17 específicos de resolución (15 HTTP, 1 migración/ACL/rollback, 1 de banderas); el HTTP de observación comprueba en PostgreSQL que se guardan exactamente los 500 caracteres recortados. El backend de ambas suites se cotejó con el commit. Evidencia local: `/tmp/banfield-c4-t2-evidencia.P5uPDo`. T2 cerrado localmente; la bitácora de cierre queda fuera del commit reconocido. Nada publicado ni desplegado; T3 no iniciado.

### L10 — Apertura de T3

> Acepto el cierre de T2 de U21-bis/C4 sobre el candidato 75f7bb57353bc58f09ae942feb21b9b4c9c3d3c5, aprobado y reconocido mediante review-1e41bb1128ad67d2.
>
> Autorizo la implementación de T3 — Portal familiar y bandeja administrativa de responsabilidades.

- Base y recibo de T2 cotejados con Git, L9, Engram #1775/#1783/#1799 y el recibo local. El único cambio previo es la nota ODD L9.
- Mapa delegado ODD: los adultos activos y deportistas vinculados activos ya se pueden seleccionar con las consultas existentes, sin solicitar nuevos contratos. C4 se habilita por respuesta del backend, no por la bandera C2/C3. Versiones viajan como cadenas decimales. No usar caché de fichas para completar un detalle familiar redactado.
- T3-A y T3-C se preparan en snapshots aislados con superficies de código disjuntas; T3-B prosigue sobre A. El padre integra candidatos de forma secuencial, registra RED/GREEN, verificación y consentimiento RDD de cada corte. Previsión superior a ~400 líneas para T3 total; sin publicación. Runner local: Vitest, ESLint, TypeScript y Vite; dependencias copiadas de una instalación local con lockfile idéntico, sin descargas.

### L11 — Traspaso a Claude Code, integración de T3 y corrección de hallazgos (2026-12-03)

Autorización del usuario para el paso 3 (fragmentos textuales):

> Integración completa aprobada. Autorizo el paso 3: corrección de los hallazgos abiertos de U21-bis/C4 T3.
>
> Retirar el enlace "Solicitar una responsabilidad" de la ficha del deportista y conservar el acceso desde el panel familiar. Esta decisión responde al criterio S20 y preserva el contrato preexistente de la ficha. No modificar las pruebas existentes para acomodar el enlace ni eliminar otras funcionalidades.
>
> Si el contrato aprobado exige conservar la clave y existe un incumplimiento, presentá la corrección mínima necesaria y su cobertura. Si resolverlo requiere una nueva decisión funcional, persistencia adicional o modificar el contrato aprobado, no lo implementes sin autorización. Presentá el análisis y las alternativas.
>
> No modificar el backend validado. No alterar el respaldo persistente. No realizar commits, push, PR ni merge. No iniciar T4. No declarar aprobada la verificación independiente antes de realizarla. No omitir ningún gate obligatorio de RDD.

Traspaso: auditoría de solo lectura, respaldo persistente fuera del worktree (`~/worktrees/banfield-c4-t3-respaldo`, manifiesto SHA-256 verificado) e integración sin commit sobre `75f7bb5` de 17 archivos de frontend. Línea base focal: 302/307.

Correcciones (en línea, sin escritores paralelos; riesgo 2):

- S19/S20: el detalle administrativo rechaza una respuesta cuyo identificador no sea el consultado; una relectura cruzada retira datos y acciones.
- S20/S21: retirado el enlace nuevo de la ficha; el acceso familiar queda en el panel.
- S17/S19: con una bandera apagada la bandeja conserva los filtros; `ALTA_RESPONSABLES_DESHABILITADA` oculta solo la confirmación; C4 apagada retira detalle y acciones; otros 503 siguen genéricos.
- S19: la observación C4 se mide recortada sin tope nativo; C3 conserva `maxLength=500`.
- S17/S18: mensajes por código real para conflictos de alta y seguimiento. La prueba que fijaba el texto genérico para `SOLICITUD_ABIERTA_DUPLICADA` pasa a exigir el específico.
- S20: errores asociados a campos, foco en errores, etiquetas administrativas legibles sin identificadores; corregido el selector de texto de la prueba de paginación.
- S17: defecto hallado en esta sesión. Un fallo al releer o paginar la lista desmontaba el alta y perdía la clave de un envío incierto; ahora el formulario permanece ante fallos transitorios y se retira ante 401/403/404 o bandera apagada.

Idempotencia: sin cambios de contrato. La clave se genera por envío, vive solo en memoria mientras el resultado es incierto y se pierde al salir del formulario o cambiar de cuenta, igual que C3. Con clave nueva (V24): solicitud idéntica abierta devuelve la existente; ya aprobada, `RESPONSABILIDAD_YA_VIGENTE`; rechazada o retirada, crea otra; sin elegibilidad, 404. Conservarla entre navegaciones exige decisión humana pendiente.

Evidencia: RED observado (23 fallos antes de implementar; pérdida de clave reproducida en ambos casos). GREEN focal 334/334 en 31 archivos. Suite frontend 1859/1859 en 98 archivos; `eslint .`, typecheck y build sin errores (aviso preexistente de chunk mayor a 500 kB, no comparado contra la base). `git diff --check` limpio en rastreados y nuevos; `backend` idéntico a `75f7bb5` (árbol `1c87c4cc3a7decb6ac6f042d8bcdcc5e7427efc6`). Revisión angosta con API simulada a 320/360/390 px en seis pantallas: sin desborde horizontal ni controles menores de 40 px; no es E2E de T4.

T3-A, T3-B y T3-C siguen sin marcar: faltan verificación independiente, gate RDD y cierre autorizado.

RDD (encendido por defecto): evaluación del candidato completo con 13 archivos nuevos y escalada por ítem 2: riesgo alto, `review_due: true` (`high_risk`). El STATUS de solo lectura ofrece `review.start` para un destino nuevo; no se ejecutó START ni se creó autoridad. Gate pendiente: la verificación independiente precede a la revisión y requiere autorización. Cualquier cambio posterior, incluida esta nota, cambia el destino: volver a consultar STATUS antes de iniciar.

### L12 — Autorización de la verificación independiente y decisión sobre idempotencia (2026-12-03)

Fragmentos textuales del usuario:

> Candidato del paso 3 aprobado. Autorizo exclusivamente el paso 4: verificación independiente de U21-bis/C4 T3.
>
> Apruebo la alternativa A: mantener el comportamiento actual, sin persistir claves entre navegaciones ni introducir almacenamiento adicional.
>
> La decisión se fundamenta en el contrato aprobado y la consistencia con C3.
>
> Documentá expresamente la limitación conocida de abandonar el formulario durante un envío incierto. Si la verificación independiente demuestra que contradice una garantía contractual existente, deberá registrarse como hallazgo y no darse por aceptada automáticamente.
>
> No modificar el código del candidato. No modificar las pruebas existentes. No modificar el backend. No realizar commits, push, PR ni merge. No iniciar T4. No ejecutar Judgment Day. No cerrar T3. No corregir automáticamente los hallazgos.

Limitación conocida aceptada (alternativa A), condicionada a que la verificación no demuestre contradicción con una garantía contractual: si el resultado de un alta es incierto y la persona abandona el formulario, sale de la pantalla, recarga o cambia de cuenta, la clave de idempotencia se pierde y la respuesta original deja de poder recuperarse. Un envío posterior usa otra clave: con una solicitud idéntica aún abierta devuelve la existente; si ya fue aprobada responde `RESPONSABILIDAD_YA_VIGENTE`; si fue rechazada o retirada crea una solicitud nueva; sin elegibilidad responde 404.

Verificación: un único verificador independiente (`odd-verify`, Sonnet, effort high). RDD sigue en riesgo alto y pendiente; la verificación precede a `review.start`.

### L13 — Resultado de la verificación independiente de T3 y estado RDD (2026-12-03)

Verificador único `odd-verify`; modelo efectivo `claude-sonnet-5-5`, effort `high` (metadatos de su transcripción). La guía `_shared/verify-method.md` no está instalada; el método fue en el encargo. Candidato: base `75f7bb5`, árbol completo `37e15d343f04a4d918d01dd8287c4abe450764e0`, frontend `75512fa7c418be10481b7270617dc337ce5e812d`, backend `1c87c4cc3a7decb6ac6f042d8bcdcc5e7427efc6`; manifiesto SHA-256 de 20 archivos 20/20 al inicio y al final.

Dictamen: **REQUIERE CORRECCIONES**. S17 parcial, S18 no cumple, S19 parcial, S20 parcial, S21 parcial. Solo API simulada.

- B1 (bloqueante, S18/S20): `DetalleResponsabilidadPropia.tsx:99` oculta el detalle durante la relectura por foco; la corrección se desmonta, vuelve al tipo anterior y puede enviarse otro del elegido. El padre repitió la sonda en jsdom: elegido PADRE, queda MADRE y foco en BODY.
- No bloqueantes: N1 longitud C4 distinta del backend (puntos de código contra UTF-16, expuesta al quitar el tope nativo); N2 error de elegibles sin salida; N3 foco perdido en transiciones; N4 la familia no identifica adulto ni deportista; N5 reenvío tras respuesta definitiva; N6 403 CSRF o 401 sin código retiran la clave; N7 referencias administrativas descargan fichas completas sin mostrarlas.
- Preexistentes: P1 el cierre de sesión en otra pestaña no limpia la pantalla (afecta C4, requiere seguimiento y decisión humana); P2 borrador de observación perdido por relectura.
- Pruebas: 376/376 focales, typecheck y ESLint de las áreas sin errores; 8 de 18 mutaciones detectadas (sobreviven M4, M6, M7, M9–M13, M16, M18). RED y expectativas anteriores no verificables por el verificador.
- Idempotencia, alternativa A: no se halló contradicción con una garantía contractual; la limitación de L12 se mantiene.

RDD: STATUS de solo lectura sobre el árbol verificado `37e15d34…`: destino `sha256:b016e5a423a5ea0545f6917e456b78efdd7f8a36476fff798b44d2af0ca8010d`, 20 rutas, ofrece `review.start`. No ejecutado; sin autoridad creada. Riesgo alto y gate pendientes. Esta entrada cambia el árbol completo (no el de frontend): consultar STATUS otra vez antes de iniciar.

Sin correcciones, commits ni publicación. T3 sigue abierto.

### L14 — Lote de correcciones tras el FAIL independiente (2026-12-03)

La verificación de L13 queda registrada como **FAIL**; T3 no está aprobado ni cerrado. Autorización textual:

> Autorizo el siguiente lote de correcciones de U21-bis/C4 T3, con el alcance y las decisiones detalladas a continuación.
>
> La verificación independiente queda registrada como FAIL. No se considera aprobado ni cerrado T3.
>
> ## 1. Preservación de evidencias
>
> Antes de modificar el candidato:
>
> - Preservá en almacenamiento persistente el manifiesto SHA-256, las sondas independientes, los resultados de mutación y las evidencias relevantes del paso 4.
> - Utilizá una carpeta privada fuera del repositorio y de los worktrees.
> - No dependas de /tmp para conservar evidencias.
> - Registrá los identificadores de los árboles verificados y la referencia de Engram #1826.
> - No modifiques el respaldo original del trabajo de Codex.
>
> ## 2. Corrección obligatoria B1
>
> Corregir la pérdida involuntaria del tipo seleccionado en el seguimiento familiar durante una relectura.
>
> El comportamiento debe garantizar:
>
> - La relectura transitoria no sustituye silenciosamente la selección del usuario.
> - La selección y el borrador se conservan mientras sigan perteneciendo a la misma solicitud y sesión autorizada.
> - No se muestran datos obsoletos ni se habilitan mutaciones con versiones inválidas.
> - Si cambia la versión o el estado de la solicitud, se aplica el tratamiento de concurrencia aprobado.
> - No se reutilizan borradores entre solicitudes, familias ni sesiones.
> - Una pérdida definitiva de autorización elimina el borrador y las acciones correspondientes.
> - Nunca se envía un tipo distinto del elegido por el usuario debido a un remontaje del formulario.
>
> Reutilizá la sonda independiente de B1 como prueba de regresión.
>
> Incluí escenarios de relectura por foco, fallo transitorio, cambio concurrente de versión, cambio de solicitud y cambio de sesión.
>
> ## 3. Correcciones N1 y N2
>
> ### N1 — Longitud
>
> - Identificá la semántica exacta de normalización y conteo de caracteres del backend.
> - Alineá el frontend con ese contrato.
> - No asumas que JavaScript y Java cuentan los caracteres de la misma manera.
> - Cubrí emojis, caracteres suplementarios, espacios y los límites de 500 y 501.
> - No trunques silenciosamente el contenido.
> - No descartes innecesariamente el borrador ante un error de validación recuperable.
>
> ### N2 — Recuperación de errores
>
> - Ante un fallo transitorio al cargar elegibles, ofrecer recuperación y navegación.
> - Permitir reintentar la consulta o regresar de manera accesible.
> - Diferenciar errores transitorios de pérdida de autorización.
> - No habilitar el formulario con datos inválidos o no autorizados.
>
> ## 4. Correcciones adicionales autorizadas
>
> ### N3 — Accesibilidad
>
> Corregí las pérdidas de foco introducidas por C4 al abrir formularios, confirmar operaciones y regresar a una pantalla anterior.
>
> Preservá los patrones de accesibilidad existentes. No realices un rediseño global.
>
> ### N5 — Reintentos
>
> Corregí la disponibilidad de reintento cuando ya existe una respuesta definitiva.
>
> Distinguí los resultados inciertos de los rechazos definitivos según los contratos reales del backend.
>
> No introduzcas reintentos automáticos de mutaciones.
>
> ### N6 — Idempotencia
>
> Investigá específicamente los escenarios 403 por CSRF y 401 sin código.
>
> Determiná si representan pérdida definitiva de autorización o un error potencialmente recuperable dentro de la misma sesión.
>
> Si existe un defecto en el tratamiento de errores de C4, implementá la corrección mínima y sus pruebas.
>
> Preservá la decisión aprobada de no persistir claves entre navegaciones. No introduzcas almacenamiento en el navegador ni modifiques los contratos del backend.
>
> Ante un cambio efectivo de sesión, las claves y los datos anteriores deben eliminarse.
>
> ## 5. Hallazgos que requieren evaluación
>
> ### N4 — Identificación de solicitudes familiares
>
> Contrastá el hallazgo con S17 y S18.
>
> Determiná si la interfaz permite identificar adecuadamente al adulto y al deportista utilizando exclusivamente información autorizada por los contratos existentes.
>
> Si es posible resolverlo sin ampliar los datos expuestos ni cambiar el backend, implementá la solución mínima.
>
> En caso contrario, documentá la limitación y presentá una propuesta.
>
> ### N7 — Minimización de datos
>
> Evaluá si descargar fichas completas es necesario para mostrar las referencias.
>
> Buscá una alternativa utilizando consultas y datos autorizados ya existentes.
>
> No agregues endpoints ni amplíes permisos. Si la solución requiere modificar el backend, dejala pendiente de autorización.
>
> ### P1 — Cierre de sesión entre pestañas
>
> Registralo como defecto transversal preexistente y tarea separada prioritaria.
>
> Documentá:
>
> - Alcance afectado.
> - Información que permanece visible.
> - Diferencia entre datos visibles y operaciones efectivamente autorizadas.
> - Comportamiento esperado.
> - Propuesta de corrección y pruebas.
>
> No modifiques todavía la infraestructura global de autenticación.
>
> Este hallazgo deberá resolverse o contar con una decisión explícita antes del cierre definitivo de C4.
>
> ### P2 — Borrador de observación
>
> Determiná si la pérdida del borrador afecta al nuevo flujo administrativo C4.
>
> Si puede corregirse dentro del alcance de C4 sin alterar el comportamiento de C3, aplicá una solución mínima.
>
> Si requiere modificar componentes compartidos o contratos preexistentes, presentá la propuesta antes de implementarla.
>
> ## 6. Fortalecimiento de las pruebas
>
> Recuperá las mutaciones supervivientes relacionadas con:
>
> - Eliminación de verificaciones de sesión en el alta familiar.
> - Eliminación de verificaciones de sesión en el seguimiento.
> - Caché y respuestas tardías.
> - Pérdida de autorización.
> - Identidad de la solicitud.
> - Conservación de borradores y versiones esperadas.
>
> Agregá pruebas que fallen cuando se eliminen las garantías correspondientes.
>
> No persigas artificialmente una puntuación de mutación del 100 %. Priorizá mutaciones relevantes para los contratos y la seguridad.
>
> Registrá las evidencias RED/GREEN de manera persistente y reproducible.
>
> ## 7. Validaciones
>
> Al finalizar:
>
> - Pruebas focalizadas de las áreas afectadas.
> - Reproducción de las sondas independientes corregidas.
> - Reejecución de las mutaciones relevantes.
> - Lint y typecheck.
> - git diff --check, incluyendo archivos nuevos.
> - Confirmación de que el backend sigue idéntico a 75f7bb5.
> - Actualización de ODD y Engram.
>
> Consultá nuevamente STATUS de RDD sobre el candidato actualizado, sin omitir el escalamiento por datos personales y caché de sesión.
>
> ## 8. Restricciones
>
> - Trabajá directamente, sin escritores paralelos.
> - No modifiques el backend validado.
> - No debilites pruebas existentes.
> - No realices refactorizaciones ajenas a T3.
> - No realices commits, push, PR ni merge.
> - No intervengas en demo ni producción.
> - No inicies T4.
> - No inicies Judgment Day.
> - No inicies review.start todavía, salvo que un gate obligatorio exija detenerse y solicitar autorización.
> - No declares cerrada T3.
> - No ejecutes todavía la reverificación independiente.
>
> ## 9. Entregable
>
> Presentá:
>
> 1. Evidencias preservadas y ubicación persistente.
> 2. Correcciones realizadas por identificador.
> 3. Evidencias RED/GREEN.
> 4. Resultados de las pruebas y mutaciones relevantes.
> 5. Matriz actualizada S17–S21.
> 6. Decisiones y limitaciones pendientes de N4, N6, N7, P1 y P2.
> 7. Estado de Git e identidad del nuevo candidato.
> 8. Estado actualizado de RDD.
> 9. Riesgos residuales.
>
> No marques un criterio como cumplido únicamente porque las pruebas existentes pasan.
>
> Finalizá con un dictamen: APTO PARA RECHECK INDEPENDIENTE, REQUIERE CORRECCIONES ADICIONALES o BLOQUEADO.
>
> Detenete después del informe.

#### Correcciones

- B1: la selección de corrección vive junto a la decisión (acción, versión, tipo). Una relectura oculta datos y acciones sin perderla; un cambio de versión, estado o elegibilidad la descarta con aviso; 403/404/401 `NO_AUTENTICADO`/bandera apagada la eliminan; un fallo transitorio ofrece releer.
- N1: C4 recorta como `String.strip` de Java y cuenta unidades UTF-16, sin truncar; un 400 conserva el borrador. El cliente es además más estricto con texto hecho solo de espacios de no separación. C3 no cambia.
- N2: fallo transitorio de elegibles con reintento y regreso; con datos previos conserva lo elegido y bloquea el envío; pérdida de acceso retira el formulario.
- N3: foco recuperado al abrir el alta y los paneles, confirmar, recibir el resultado y volver (componente `FocusIfLost`, que no roba el foco).
- N5: un rechazo definitivo en el reenvío retira el reintento y conserva lo elegido; los resultados que no dicen nada del primer intento conservan la misma clave. Sin reintentos automáticos.
- N6: `403 CSRF_INVALIDO` (rechazado antes de procesar) y 401 sin código (el backend siempre envía código) no son pérdida definitiva de acceso. Lo son 401 `NO_AUTENTICADO`, 403 `ACCESO_DENEGADO`, 404 y la bandera apagada. Un cambio efectivo de sesión desmonta la pantalla y elimina claves y datos. Alternativa A de L12 intacta: nada se persiste.
- P2: el borrador administrativo de C4 sobrevive a relecturas; versión o estado nuevos anulan la decisión con aviso; ante CSRF o 400 se conservan observación y rechazo. `CONFIRMAR`, sin borrador, vuelve a exigir la decisión. Limitado a responsabilidades.

#### Evaluaciones

- N4: el detalle familiar muestra adulto y deportista con las consultas propias ya autorizadas, solo cuando el backend entrega las referencias; sin ellas no consulta nada. Limitación: la lista no trae identificadores y no identifica a las personas sin una consulta por fila. Propuesta pendiente de autorización: que el backend proyecte los nombres autorizados en lista y detalle.
- N7: las referencias administrativas usan `/admin/familias/{id}` y `/admin/familias/{id}/deportistas` (nombres y estado del vínculo) en lugar de la ficha completa. Limitación: el detalle de familia sigue trayendo DNI enmascarado, teléfono y correo de los tutores. Propuesta pendiente de autorización: nombres en el detalle administrativo de la solicitud.
- Pruebas previas modificadas: `c4-ui` y `c4-correcciones` simulan la consulta de vínculos en lugar de la ficha; `identidad-c4` además exige que tampoco se pidan vínculos; `seguimiento` cambia «lista consultada una vez» por la secuencia exacta de consultas propias (lista y mi familia).

#### P1 — Cierre de sesión entre pestañas (preexistente, prioritario, sin corregir)

- Alcance: toda pantalla privada montada, familiar y administrativa, incluida la base (por ejemplo `/familia/deportistas`) y C4.
- Visible: los datos que ya estaban en pantalla permanecen; una resolución pendiente no se aborta y su éxito tardío muestra «Se registró la responsabilidad.».
- Visible contra autorizado: la pantalla no concede autorización; el backend decide cada petición. En la sonda, confirmar sin petición pendiente no envió ningún POST. Una petición ya despachada antes del cierre puede haberse aplicado.
- Esperado: al recibir la señal, retirar datos privados, abortar peticiones en curso y llevar al ingreso.
- Causa probable (lectura, sin probar con corrección): `resetSessionCache` usa `clear()` y recrea la entrada de sesión; el observador montado no se entera.
- Propuesta: en la señal `logout`, usar el mismo camino que el evento `lost` (`clearPrivateState` y `setQueryData(sessionKey, null)`). Pruebas: pantallas familiar y administrativa, base y C4, sin datos en DOM ni caché; escritura pendiente abortada y respuesta tardía ignorada; ninguna escritura posterior.

#### Evidencia

- Paso 4 preservado en `~/banfield-patin-evidencias/u21-bis-c4-t3-paso4/`; este lote en `~/banfield-patin-evidencias/u21-bis-c4-t3-lote2/` (RED, GREEN, sondas, mutaciones).
- RED: 46 fallos y 20 aprobadas en las pruebas nuevas; luego 2 (NBSP y CSRF al confirmar) y 1 (lista ante 401). La primera RED se obtuvo con un sustituto mínimo de `texto.ts` para permitir la importación.
- GREEN: suite completa 1929/1929 en 100 archivos; typecheck, ESLint y build sin errores; `git diff --check` sin hallazgos, archivos nuevos incluidos; backend idéntico a `75f7bb5`.
- Sondas independientes, con las simulaciones adaptadas a N7: 135/141. Las 6 restantes: 3 suponían el recorte de JavaScript, 1 afirmaba el defecto N1, 1 esperaba cerrar la corrección ante CSRF (N6) y 1 es P1.
- Mutaciones: 32 de 34 detectadas. M13 (respuesta tardía del alta) y N16 (clave retenida tras perder acceso) se consideran sin efecto observable: ambas solo ocurren con la vista desmontada o la rama reemplazada.

#### Matriz S17–S21 (autoevaluación sobre API simulada; pendiente de recheck independiente)

| Spec | Estado | Pendiente |
| --- | --- | --- |
| S17 | Cubierto | Limitación aprobada: la clave no sobrevive a la navegación |
| S18 | Parcial | Detalle cubierto; la lista no identifica personas (N4, decisión) |
| S19 | Cubierto | Datos de contacto de tutores aún descargados (N7, decisión) |
| S20 | Parcial | P1 abierto; foco al entrar al detalle administrativo (patrón C3); 401 sin código en una relectura administrativa descarta el borrador; móvil sin reverificar |
| S21 | Parcial | Falta verificación independiente, móvil en navegador real y E2E real (T4) |

Sin commits, push, PR ni merge. T3-A, T3-B y T3-C siguen sin marcar. El STATUS RDD de este candidato se consulta después de esta entrada y queda en la carpeta de evidencia y en Engram.

### L15 — Recheck independiente focalizado de T3: PASS en su alcance (2026-12-03)

L13 sigue registrada como FAIL. T3 sigue abierto. Autorización textual:

> Apruebo el candidato para el recheck independiente focalizado de U21-bis/C4 T3.
>
> La verificación anterior permanece registrada como FAIL. T3 continúa abierta.
>
> ## Candidato
>
> - HEAD base: 75f7bb5.
> - Árbol completo: ea8562f125ed54c43d329874dabbad4f74de4730.
> - Frontend: 396f0a04e212f8f5c6822df7ad6d181b9db2d725.
> - Backend intacto.
> - Suite completa: 1929/1929.
> - Mutaciones: 32/34.
> - Sondas independientes adaptadas: 135/141.
> - ODD hasta L14.
> - RDD de riesgo alto, review_due: true.
>
> ## Estrategia
>
> Delegá en un único odd-verify con modelo Sonnet y effort High, según las asignaciones configuradas.
>
> El orquestador permanece en Sonnet Medium.
>
> No repetir la auditoría completa anterior. Concentrar la verificación en los hallazgos corregidos, las garantías afectadas y los riesgos residuales.
>
> El verificador debe emitir conclusiones independientes, sin asumir que los hallazgos están resueltos por el informe del implementador.
>
> ## 1. Recheck obligatorio
>
> ### B1
>
> Verificar que la corrección familiar nunca sustituya silenciosamente el tipo elegido.
>
> Comprobar:
>
> - Relectura por foco.
> - Fallos transitorios.
> - Cambios concurrentes de versión y estado.
> - Cambio de solicitud.
> - Cambio de cuenta.
> - Pérdida de elegibilidad o autorización.
> - Ausencia de mutaciones con datos o versiones obsoletos.
>
> ### N1
>
> Contrastar directamente la normalización y el conteo del frontend con el backend.
>
> Verificar UTF-16, emojis, caracteres suplementarios, espacios Unicode, NBSP y límites.
>
> Evaluar expresamente la diferencia reconocida para textos compuestos exclusivamente por NBSP.
>
> No declarar equivalencia exacta si existe una divergencia contractual.
>
> ### N2, N3, N5 y N6
>
> Verificar recuperación de consultas, navegación, foco, resultados definitivos frente a inciertos y conservación de claves de idempotencia.
>
> Revisar especialmente:
>
> - 403 CSRF_INVALIDO.
> - 401 sin código.
> - 401 NO_AUTENTICADO.
> - 403 ACCESO_DENEGADO.
> - Cambio efectivo de sesión.
> - Respuestas tardías.
>
> Determinar si el descarte del borrador administrativo ante un 401 sin código es coherente con el contrato y con el tratamiento familiar.
>
> ### P2
>
> Verificar que C4 conserva correctamente el borrador de observación y que C3 no sufrió cambios de comportamiento.
>
> ## 2. Sondas y mutaciones
>
> Recuperá las evidencias persistentes del paso 4 y lote 2.
>
> Evaluá individualmente las seis sondas que siguen fallando:
>
> - Determinar si la expectativa anterior quedó legítimamente obsoleta.
> - Identificar cualquier regresión real.
> - Mantener registrada la falla conocida P1.
> - No considerar aprobada una sonda únicamente porque contradice la implementación nueva.
>
> Evaluá M13 y N16 para determinar si realmente carecen de efecto observable o si existe una carencia de cobertura.
>
> No perseguir artificialmente un 100 % de mutaciones detectadas.
>
> ## 3. N4 y N7: propuesta contractual
>
> Considero funcionalmente necesario que las familias puedan identificar sus solicitudes y deseable minimizar los datos descargados para resolver nombres.
>
> Prepará una propuesta conjunta para N4 y N7 que incluya:
>
> - DTO y endpoints concretos afectados.
> - Campos mínimos necesarios.
> - Autorización y aislamiento por familia y escuela.
> - Comportamiento cuando una referencia ya no sea accesible.
> - Compatibilidad con C3.
> - Impacto sobre OpenAPI, pruebas y contratos de T2.
> - Consultas adicionales que podrían eliminarse.
> - Riesgo de exposición de información.
> - Estimación del alcance de implementación.
>
> No implementes todavía esta propuesta ni modifiques el backend.
>
> ## 4. P1: defecto transversal de autenticación
>
> Queda decidido que P1 deberá resolverse antes del cierre definitivo de C4.
>
> Conservarlo como tarea independiente de T3.
>
> Prepará una propuesta delimitada de corrección, incluyendo invalidación de sesión entre pestañas, limpieza de caché y DOM, operaciones pendientes y respuestas tardías.
>
> No implementar todavía.
>
> Diferenciar claramente la exposición de datos en pantalla de una eventual autorización indebida de operaciones en el servidor.
>
> ## 5. Accesibilidad
>
> Reverificar los flujos C4 mediante navegador cuando sea posible, utilizando datos sintéticos y API simulada.
>
> Comprobar navegación por teclado, foco visible, transiciones y anchos móviles.
>
> No confundir estas verificaciones con los E2E de T4 sobre backend real.
>
> ## 6. Evidencia y RDD
>
> - Identificar exactamente el candidato al inicio y al final.
> - Preservar sondas y resultados en almacenamiento persistente privado.
> - Actualizar ODD y Engram con el dictamen real.
> - Consultar nuevamente STATUS de RDD sobre el destino actualizado.
> - Mantener el riesgo alto por tratamiento de datos personales y caché de sesión.
> - No ejecutar review.start todavía.
>
> Respetar cualquier gate obligatorio de la metodología.
>
> ## Restricciones
>
> - No modificar código ni pruebas del candidato.
> - No corregir automáticamente hallazgos.
> - No modificar el backend.
> - No realizar commits, push, PR ni merge.
> - No alterar respaldos anteriores.
> - No intervenir en demo ni producción.
> - No iniciar T4 ni Judgment Day.
> - No repetir innecesariamente la suite completa.
> - No cerrar T3.
>
> ## Entregable
>
> 1. Identidad exacta del candidato.
> 2. Modelo y effort efectivos del verificador.
> 3. Dictamen por hallazgo.
> 4. Clasificación fundamentada de las seis sondas fallidas.
> 5. Evaluación de M13 y N16.
> 6. Matriz actualizada S17–S21.
> 7. Evidencia de accesibilidad.
> 8. Propuesta contractual N4/N7.
> 9. Propuesta delimitada para P1.
> 10. Estado actualizado de RDD.
> 11. Riesgos y decisiones pendientes.
>
> Finalizá con PASS o FAIL respecto del alcance del recheck, diferenciando las limitaciones conocidas de los nuevos defectos bloqueantes.
>
> Detenete después del informe.

Ejecución: el primer verificador fue detenido sin informe ni dictamen y el arnés no permitió reanudarlo. El usuario respondió «sí, reanudá ese mismo verificador y que termine el recheck» y, tras proponerse uno nuevo, «reanuda, segui con lo que estabas hacindo»; se lanzó un único verificador nuevo. Modelo efectivo `claude-sonnet-5-5`, effort `high` (metadatos de su transcripción). Candidato `ea8562f125ed54c43d329874dabbad4f74de4730` (frontend `396f0a04e212f8f5c6822df7ad6d181b9db2d725`, backend `1c87c4cc3a7decb6ac6f042d8bcdcc5e7427efc6`), idéntico al inicio y al final; el padre lo comprobó y repitió las cinco áreas afectadas: 446/446.

Dictamen: **PASS respecto del alcance del recheck**, sin bloqueantes nuevos. No cierra T3 ni C4.

- B1 corregido. N1 corregido sin equivalencia exacta: 535 casos contra el controlador real con PostgreSQL 17, 524 coinciden y en 11 el cliente es más estricto (textos que quedan solo con U+00A0, U+2007, U+202F o U+FEFF). N2, N3 corregidos con residuos. N4 parcial. N5 corregido. N6 parcial. N7 corregido en lo pedido. P2 corregido con la excepción del 401 sin código en relectura. P1 abierto y preexistente, observado en navegador también en la base.
- Seis sondas: cinco expectativas obsoletas por contrato (NBSP + 500, solo U+001C, U+001C + 500, 499 ASCII + emoji, cierre de la corrección ante CSRF) y una vigente (P1).
- M13 y N16 sin efecto observable. Supervivientes propios V9, V12 y V13: faltan pruebas; el candidato se comporta bien.
- No bloqueantes nuevos: (1) un 401 sin código en `/auth/me` antes de enviar se toma como cambio de sesión: falso «Cambió tu sesión», pérdida de clave o borrador familiar y bloqueo administrativo; helper preexistente, mecanismo confirmado por el padre; deja incompleto N6; (2) administración pierde sin aviso el borrador ante 401 sin código al releer, incoherente con familia; (3) una confirmación preparada reaparece tras perder y recuperar elegibilidad, sin enviar sin clic; (4) foco perdido al reintentar nombres en administración; (5) sin «Volver a solicitudes» ni foco durante el reintento sin datos, y sin reintento de nombres en familia; (6) U+200B, U+0085 y U+180E solos aceptados por cliente y backend; (7) cobertura V9, V12, V13; (8) preexistente: la navegación inferior tapa controles enfocados a 320x568.
- Accesibilidad: Chromium headless con API simulada; sin desborde ni controles de `main` menores de 44 px en 320, 375 y 768 px; foco en BODY durante cargas y, en administración, al entrar al detalle, volver y tras relectura fallida. No es E2E real (T4); sin lector de pantalla, contraste, zoom ni dispositivos reales.

| Spec | Estado tras el recheck |
| --- | --- |
| S17 | Cumple con observaciones |
| S18 | Parcial: la lista no identifica personas y el usuario lo considera necesario |
| S19 | Cumple con observaciones |
| S20 | Parcial: P1 y residuos de foco |
| S21 | Parcial: sin suite integral ni build propios del verificador, sin móvil real ni E2E real |

Propuestas N4/N7 y P1 en `~/banfield-patin-evidencias/u21-bis-c4-t3-recheck/propuestas/`; informe en `…/v2/informe-verificador.md`. Aparte de P1: el cierre de sesión expira la cookie y audita, pero no incrementa `version_sesion`.

Sin correcciones, commits ni publicación. `review.start` no ejecutado. El STATUS RDD posterior a esta entrada queda en la carpeta de evidencia y en Engram.

### L16 — Último lote de T3: residuos de frontend y contrato N4/N7 (2026-12-03)

L13 permanece como FAIL histórico. T1/T2 se reabren solo en los contratos que toca N4/N7; no hay reapertura general del backend. Autorización textual:

> Recheck focalizado aprobado. B1 queda resuelto y la verificación anterior permanece registrada como FAIL histórico.
>
> Autorizo un último lote de implementación de T3, incluyendo las correcciones residuales y la modificación contractual acotada N4/N7.
>
> ## 1. Decisiones aprobadas
>
> - N1: aceptar y documentar los 11 casos donde el frontend aplica una validación más restrictiva que el backend.
> - N4/N7: autorizar la incorporación de referencias nominales mínimas en las respuestas C4.
> - N6/P2: completar el tratamiento de errores recuperables de autenticación.
> - P1: resolver mediante una tarea independiente después del cierre técnico de T3 y antes de T4. No implementarlo en este lote.
> - Revocación de tokens: queda fuera del alcance autorizado.
> - Caracteres invisibles aceptados por frontend y backend: documentar como observación, sin introducir una política global nueva.
>
> ## 2. Preservación del candidato
>
> Antes de modificar:
>
> - Verificá el HEAD base 75f7bb5 y los árboles registrados en L15.
> - Preservá las evidencias del recheck.
> - Leé las propuestas persistentes de N4/N7 y P1.
> - Recuperá los contratos originales de S1–S21.
> - Actualizá la planificación ODD para reflejar la reapertura acotada de los contratos afectados de T2.
>
> No se autoriza una reapertura general del backend.
>
> ## 3. Correcciones residuales de frontend
>
> ### Autenticación y sesión
>
> Corregí los defectos 1 y 2:
>
> - Un 401 sin código de /auth/me no debe interpretarse automáticamente como cambio efectivo de identidad.
> - Diferenciá una sesión cuya identidad todavía no pudo verificarse de una sesión definitivamente perdida.
> - Conservá los borradores y claves que corresponda preservar ante errores recuperables, sin mostrar datos privados indebidamente.
> - Bloqueá las mutaciones mientras no pueda verificarse la identidad.
> - Permití recuperar el flujo cuando vuelva a verificarse la misma sesión.
> - Eliminá datos, borradores y claves ante un cambio efectivo de cuenta o pérdida definitiva de autorización.
> - No habilites operaciones basándote únicamente en información almacenada en caché.
> - Informá apropiadamente cualquier descarte de borradores.
>
> No modifiques globalmente el mecanismo de autenticación para resolver estos defectos sin identificar antes la necesidad.
>
> ### Elegibilidad y confirmaciones
>
> - Invalidá las confirmaciones preparadas cuando cambie o se pierda la elegibilidad.
> - No restaures silenciosamente una confirmación obsoleta.
> - Exigí una nueva decisión explícita cuando corresponda.
> - Preservá las garantías de versión esperada y concurrencia.
>
> ### Recuperación y accesibilidad
>
> - Mantener disponible la navegación de regreso durante reintentos de carga.
> - Recuperar el foco después de cargas y errores relevantes.
> - Corregir pérdidas de foco del detalle administrativo C4.
> - No robar el foco si el usuario ya está interactuando con otro control.
> - Preservar el comportamiento de C3.
> - Evitar introducir refactorizaciones globales de navegación.
>
> Registrar el solapamiento preexistente de la navegación inferior a 320×568 para su evaluación durante T4.
>
> ## 4. Cambio contractual N4/N7
>
> Autorizo una modificación aditiva y limitada a C4.
>
> ### Backend
>
> Incorporá referencias nominales mínimas de adulto y deportista en:
>
> - Listado familiar de solicitudes de responsabilidad.
> - Detalle familiar de solicitudes de responsabilidad.
> - Detalle administrativo C4.
>
> Utilizá las convenciones existentes del proyecto para definir los DTO y el campo opcional referencias.
>
> Requisitos:
>
> - Incluir únicamente los nombres y apellidos necesarios.
> - Mantener el aislamiento por escuela, familia y rol.
> - Resolver la autorización de cada referencia según los contratos vigentes.
> - Omitir las referencias que hayan dejado de ser accesibles.
> - No revelar mediante errores o diferencias de respuesta información sobre entidades ajenas.
> - No incorporar DNI, teléfonos, correos, direcciones ni otros datos innecesarios.
> - No crear nuevas facultades de consulta.
> - No modificar los permisos asociados a una responsabilidad.
> - No utilizar nombres como mecanismo de autorización.
> - No modificar persistencia, cuotas, auditoría, concurrencia ni resolución de solicitudes.
> - No introducir migraciones.
> - Evitar consultas N+1 en los listados paginados.
> - Mantener intactos los contratos C3 y las respuestas idempotentes previamente aprobadas.
>
> Si alguno de estos requisitos resulta incompatible con el modelo existente, detener esa parte y presentar el problema antes de ampliar el alcance.
>
> ### Frontend
>
> - Mostrar las referencias autorizadas directamente desde las respuestas C4.
> - Permitir a la familia identificar a qué adulto y deportista corresponde cada solicitud.
> - Eliminar las consultas adicionales utilizadas exclusivamente para obtener esos nombres.
> - No recurrir a fichas completas como mecanismo alternativo.
> - Manejar referencias ausentes de manera neutral y segura.
> - Preservar el rechazo de respuestas con identificadores cruzados.
> - No ampliar las acciones disponibles cuando falten referencias.
> - Mantener los mecanismos de aislamiento de sesión y caché.
>
> ### Contratos y pruebas
>
> Actualizar:
>
> - OpenAPI.
> - DTO y proyecciones afectados.
> - Pruebas de controlador y servicio correspondientes.
> - Pruebas de aislamiento por escuela y familia.
> - Pruebas con referencias no accesibles.
> - Paginación y cantidad de consultas.
> - Pruebas de regresión C3.
> - Pruebas de frontend de listado y detalle.
> - Pruebas que demuestren la eliminación de consultas innecesarias.
>
> ## 5. Metodología
>
> - Implementación directa y secuencial.
> - Ciclos RED/GREEN reproducibles.
> - Preservar evidencias en almacenamiento persistente.
> - No debilitar pruebas existentes.
> - Separar claramente las correcciones frontend de los cambios contractuales N4/N7.
> - No repetir auditorías anteriores que no estén afectadas.
> - Mantener el escalamiento de riesgo alto por datos personales, caché y autorización.
>
> ## 6. Validaciones
>
> Sobre el candidato final:
>
> Backend:
>
> - Pruebas focalizadas de contratos y autorización.
> - Pruebas PostgreSQL reales de los componentes afectados.
> - Suite normal completa.
> - Suite PostgreSQL integral.
>
> Frontend:
>
> - Pruebas focalizadas.
> - Suite completa.
> - ESLint.
> - Typecheck.
> - Build.
> - Pruebas de regresión de sesión, idempotencia, accesibilidad y concurrencia.
>
> Controles adicionales:
>
> - git diff --check.
> - Comparación del backend respecto de 75f7bb5, justificando cada diferencia.
> - Verificación de que no existen migraciones nuevas.
> - Identificación exacta del nuevo candidato.
> - Actualización de ODD y Engram.
> - STATUS de RDD sobre el candidato definitivo.
>
> Respetá cualquier gate obligatorio de ODD/RDD. Si requiere una autorización adicional, detenete e informá.
>
> ## 7. Restricciones
>
> - No implementar P1 ni la revocación de tokens.
> - No modificar contratos ajenos a C4.
> - No realizar commits, push, PR ni merge.
> - No intervenir en demo ni producción.
> - No modificar respaldos anteriores.
> - No iniciar T4.
> - No ejecutar Judgment Day.
> - No iniciar todavía la reverificación independiente ni review.start.
> - No declarar cerradas T2 o T3 respecto de los contratos modificados hasta completar sus verificaciones correspondientes.
>
> ## 8. Entregable
>
> Presentá:
>
> 1. Correcciones realizadas.
> 2. Contrato definitivo N4/N7.
> 3. Archivos y componentes de backend modificados.
> 4. Garantías de autorización y minimización.
> 5. Consultas adicionales eliminadas.
> 6. Evidencias RED/GREEN.
> 7. Resultados completos de frontend y backend.
> 8. Matriz S17–S21.
> 9. Garantías de T2 afectadas y revalidadas.
> 10. Identidad del candidato.
> 11. Estado de RDD.
> 12. Riesgos residuales.
> 13. Propuesta de división de commits y unidades de revisión, considerando el tamaño acumulado.
>
> Finalizá con APTO PARA VERIFICACIÓN FINAL FOCALIZADA, REQUIERE CORRECCIONES o BLOQUEADO.
>
> Detenete después del informe.

### L17 — Lote final de T3 implementado (2026-12-03)

Sin commits. T2 (contratos reabiertos) y T3 no se declaran cerradas. L13 sigue FAIL. Base `75f7bb5`; candidato de partida: árbol `d782ba51`, frontend `396f0a04`, backend `1c87c4cc`. Evidencias: `~/banfield-patin-evidencias/u21-bis-c4-t3-lote3/` (`base/`, `red/`, `green/`, `identidad/`). Ruta: inline y secuencial.

T3-D (S17, S19–S21; riesgo 2):
- Necesidad identificada antes de tocar autenticación: la guarda de rutas decide la identidad, por lo que un 401 sin código en `/api/auth/me` desmontaba todas las pantallas y sus borradores; no se podía corregir solo en C4. Cambio acotado: con una sesión ya conocida pasa a «sin verificar» (montado y oculto, sin envíos, hasta una verificación exitosa; un 503 o falta de red posterior no la levanta). Sin sesión previa, `fetchSession` conserva su comportamiento. Los verificadores previos al envío usan la lectura estricta solo en C4; C3 conserva el suyo.
- Detalle administrativo C4: un 401 sin código o CSRF al releer ya no descarta el borrador; 403, 404, bandera apagada o 401 con código sí, con aviso cuando la pantalla permanece. Cambio de cuenta: descarte y aviso.
- Confirmación administrativa preparada: se invalida si cambia o se pierde la elegibilidad, el alta o las referencias, y no reaparece.
- Foco: carga, error y reintento de personas y lista familiar con regreso disponible; entrada, carga, error, reintento y vuelta del detalle administrativo C4, sin quitarlo a otro control.
- RED: `red/frontend-sesion.log` 17 fallan / 4 pasan (guardas de no regresión); `red/frontend-sesion-pegajosa.log` 2 fallan / 10 pasan (hueco hallado al revisar el propio diff).

T3-E (reapertura acotada de T1/T2; riesgo 2/3):
- `referencias` opcional `{adulto:{nombre,apellido}, deportista:{nombre,apellido}}` en lista y detalle familiar (GET y PUT) y detalle administrativo C4. FAMILIA: misma sentencia, bajo `c4_referencias_elegibles`. ADMIN opción A: conexión común, después de autorizar en la dedicada; alcance de la ficha administrativa. Sin migración, privilegios, persistencia, cuotas, auditoría, concurrencia ni resolución nuevos; POST, DELETE, bandeja, resolución, respuestas idempotentes y C3 sin cambios. No se halló incompatibilidad con el modelo.
- RED: OpenAPI 1 falla; PostgreSQL 7 de 28 fallan; unitaria sin compilar. Un primer intento verde de la unitaria falló por nombres de fixture que coincidían con el texto redactado; corregido en la prueba (`green/backend-unit-intento1-error-de-prueba.log`).

T3-F (riesgo 2):
- El portal muestra los nombres desde las respuestas C4; se eliminan en el detalle familiar `GET /familia/mi-familia` y las páginas de `/familia/deportistas`, y en el detalle administrativo `GET /admin/familias/{id}` y `/{id}/deportistas`. El alta sigue consultando elegibles.
- RED: `red/frontend-referencias.log` 7 fallan. Pruebas que exigían las consultas eliminadas se reescribieron contra el contrato nuevo; los casos de referencias cruzadas de otra familia ya no existen en el cliente (los nombres llegan en la respuesta cuyo identificador se valida) y se reemplazaron por referencias ausentes, mal formadas y respuesta de otra solicitud.

Verificación del autor sobre los bytes finales:
- Frontend: suite 1964/1964 (104 archivos; antes 1929), ESLint, typecheck y build sin errores.
- Backend: `./mvnw -o clean verify` 1568/1568; `-Pdb-tests test` (PostgreSQL 17) 1208/1208 (antes 1202).
- `git diff --check` limpio, incluidos archivos nuevos; sin migraciones nuevas (última V25).

Decisiones y observaciones:
- N1: aceptados y documentados los 11 casos de validación más estricta del portal. Caracteres invisibles (U+200B, U+0085, U+180E): observación documentada, sin política nueva.
- Para T4: a 320×568 la navegación inferior fija del portal familiar tapa controles enfocados (preexistente).
- P1 sin implementar; revocación de tokens fuera de alcance.
- Residuos: los verificadores de C3 aún informan cambio de cuenta ante un 401 sin código al enviar; sin verificar, los datos quedan en el DOM oculto; tras una sesión definitivamente perdida no hay aviso de borrador en el ingreso; el aviso de cambio de cuenta es genérico; sin comprobación en navegador real ni a 320 px de este lote; las sentencias nuevas no se ejercitaron específicamente bajo `banfield_runtime`.
- Riesgo: ítems 2 (sesión, datos personales, autorización) y 3 (contrato aditivo de respuestas C4).

### L18 — Verificación final focalizada: FAIL (2026-12-03)

Autorización textual:

> Autorizo la verificación final focalizada de U21-bis/C4 T3 y de los contratos afectados de T2.
>
> El PASS del recheck anterior permanece válido exclusivamente para su alcance. T3 continúa abierta y L13 permanece como FAIL histórico.
>
> ## 1. Candidato
>
> - HEAD: 75f7bb5.
> - Árbol completo: 733b620dc6341327e7daa02a2d9d63d5a503d569.
> - Frontend: 71cf08123d03768143e28f7aa17a40578479777e.
> - Backend: 6be9c72ca27764ed0ecbd610e15aea9781baeb38.
> - ODD hasta L17.
> - Frontend: 1964/1964.
> - Backend: 1568/1568.
> - PostgreSQL integral: 1208/1208.
> - RDD: riesgo alto, review_due: true.
> - Evidencias: ~/banfield-patin-evidencias/u21-bis-c4-t3-lote3/.
>
> Verificá la identidad exacta del candidato antes de iniciar.
>
> ## 2. Estrategia
>
> Delegá en un único odd-verify, utilizando Sonnet 5.5 con effort High conforme a las asignaciones de Gentle AI.
>
> El orquestador permanece en Sonnet Medium.
>
> La verificación debe centrarse en el último lote, los contratos modificados y las regresiones potenciales derivadas de esos cambios.
>
> No repetir la auditoría completa de las etapas anteriores ni las suites integrales que ya cuentan con evidencia válida sobre el mismo candidato, salvo necesidad técnica justificada.
>
> El verificador debe emitir un dictamen independiente.
>
> ## 3. Backend: referencias N4/N7
>
> Verificar:
>
> - Contrato definitivo de referencias nominales.
> - Representación de campos opcionales en OpenAPI.
> - Compatibilidad de los DTO con los consumidores existentes.
> - Aislamiento por escuela, familia y rol.
> - Ausencia de referencias cruzadas.
> - Redacción cuando una persona deja de ser accesible.
> - Diferencia entre elegibilidad familiar y autorización administrativa.
> - Comportamiento con adultos o deportistas inactivos, desvinculados o pertenecientes a otra escuela.
> - Ausencia de exposición de DNI, teléfonos, correos y otros datos innecesarios.
> - Ausencia de filtraciones en logs y representaciones de DTO.
> - Paginación y ausencia de consultas N+1.
> - Ausencia de nuevas migraciones.
> - Preservación de los contratos C3.
> - Preservación de las respuestas idempotentes originales.
>
> Comprobar que las referencias administrativas obtenidas mediante la conexión común no puedan eludir el aislamiento aplicado inicialmente por la conexión dedicada.
>
> Evaluar cambios concurrentes de vínculos, autorización y elegibilidad entre ambas consultas.
>
> Las referencias son exclusivamente informativas y no pueden sustituir los controles de autorización de una mutación.
>
> ## 4. PostgreSQL: privilegios efectivos
>
> Esta comprobación es obligatoria.
>
> Ejercitá las consultas nuevas bajo el rol real banfield_runtime y los roles diferenciados aplicables al flujo administrativo, utilizando PostgreSQL real en un entorno aislado.
>
> No aceptar como evidencia suficiente una ejecución con superusuario, propietario del esquema u otro rol más privilegiado.
>
> Verificá:
>
> - Permisos de lectura efectivos.
> - Consultas familiares y administrativas autorizadas.
> - Imposibilidad de consultar referencias ajenas.
> - Ausencia de privilegios adicionales.
> - Preservación de las restricciones del rol dedicado de resolución.
> - Compatibilidad con las migraciones existentes hasta V25.
>
> Si las consultas requieren permisos inexistentes o privilegios excesivos, registrar un hallazgo bloqueante.
>
> No modificar los permisos para hacer pasar las pruebas.
>
> ## 5. Autenticación compartida
>
> Revisá específicamente las modificaciones de useSession, la guarda de rutas y los componentes compartidos.
>
> Aunque fueron introducidas para corregir C4, su alcance es transversal.
>
> Verificar mediante pruebas independientes:
>
> - Sesión inicialmente desconocida.
> - Sesión previamente conocida.
> - 401 sin código.
> - 401 NO_AUTENTICADO.
> - 403 CSRF_INVALIDO.
> - 403 ACCESO_DENEGADO.
> - 503 posterior a una sesión sin verificar.
> - Corte de red posterior.
> - Recuperación de la misma cuenta.
> - Recuperación con otra cuenta.
> - Pérdida definitiva de sesión.
> - Respuestas tardías.
> - Mutaciones pendientes.
> - Navegación durante la incertidumbre.
> - Preservación del comportamiento de rutas y áreas preexistentes.
>
> Evaluar expresamente la decisión de mantener las pantallas montadas, pero ocultas.
>
> Comprobar:
>
> - Si los datos quedan accesibles mediante DOM, árbol de accesibilidad o teclado.
> - Si existen acciones ejecutables durante ese estado.
> - Si el estado oculto puede reaparecer con datos obsoletos.
> - Si se producen efectos secundarios mientras la sesión está sin verificar.
> - Si las respuestas pendientes quedan correctamente asociadas a la sesión original.
> - Si existe una alternativa acotada que preserve borradores sin mantener información privada innecesaria.
>
> Diferenciar entre ocultación visual, limpieza de datos y autorización efectiva del servidor.
>
> No considerar que ocultar elementos constituye por sí solo una garantía de seguridad.
>
> El defecto P1 de logout entre pestañas permanece registrado como preexistente y será tratado por separado. Cualquier regresión nueva causada por los cambios compartidos sí forma parte de esta verificación.
>
> ## 6. Frontend C4
>
> Verificar:
>
> - Identificación de adulto y deportista en listado y detalle.
> - Manejo neutral de referencias ausentes.
> - Respuestas mal formadas y cruzadas.
> - Eliminación efectiva de consultas adicionales.
> - Ausencia de fallback a fichas completas.
> - Invalidación de confirmaciones ante cambios de elegibilidad.
> - Conservación de borradores y claves ante errores recuperables.
> - Eliminación de datos ante pérdida definitiva de autorización.
> - Ausencia de reintentos automáticos de mutaciones.
> - Preservación de B1 y de las garantías de concurrencia.
> - Tratamiento de las banderas C3, C4 y alta de responsables.
>
> Revisar las pruebas que fueron reemplazadas al eliminar las consultas de fichas.
>
> Confirmar que la eliminación de esas consultas no haya provocado una pérdida de cobertura relevante de aislamiento y autorización.
>
> ## 7. Navegador y accesibilidad
>
> Realizar verificaciones focalizadas mediante Chromium y Playwright, utilizando datos sintéticos y API simulada.
>
> Priorizar:
>
> - Alta y seguimiento familiar.
> - Identificación de solicitudes.
> - Detalle y resolución administrativa.
> - Sesión sin verificar y recuperación.
> - Teclado y foco.
> - Confirmaciones invalidadas.
> - Recuperación de consultas fallidas.
> - Anchos móviles de 320, 375 y 390 px.
>
> El problema preexistente de navegación inferior a 320×568 permanece registrado para T4, salvo que el candidato haya agravado su comportamiento.
>
> No confundir la emulación móvil con pruebas realizadas en dispositivos físicos ni con los E2E reales de T4.
>
> ## 8. Cobertura y evidencias
>
> - Recuperar las evidencias RED/GREEN del lote 3.
> - Crear sondas independientes para los cambios de autenticación compartida y las referencias del backend.
> - Ejecutar mutaciones focalizadas únicamente cuando aporten evidencia relevante sobre sesión, identidad o autorización.
> - No perseguir artificialmente porcentajes de cobertura.
> - Preservar las evidencias en almacenamiento persistente privado.
> - Identificar el candidato al principio y al final.
>
> ## 9. RDD y división del candidato
>
> Mantener el riesgo alto por los ítems 2 y 3.
>
> Consultar STATUS nuevamente sobre el candidato exacto al terminar la verificación y registrar los cambios de destino derivados de ODD.
>
> Evaluar la viabilidad de dividir los cambios en:
>
> 1. Backend N4/N7.
> 2. Autenticación compartida.
> 3. T3-A.
> 4. T3-B.
> 5. T3-C.
> 6. Documentación ODD.
>
> Identificar dependencias, orden y posibles estados intermedios incompatibles.
>
> No separar ni crear commits todavía. Tampoco asumir que una revisión del candidato integrado habilita automáticamente todos los candidatos intermedios.
>
> ## 10. Restricciones
>
> - No modificar código ni pruebas del candidato.
> - Las sondas nuevas deben permanecer fuera del candidato.
> - No implementar P1.
> - No implementar revocación de tokens.
> - No modificar permisos PostgreSQL ni introducir migraciones.
> - No ejecutar review.start.
> - No omitir gates obligatorios.
> - No realizar commits, push, PR ni merge.
> - No intervenir en demo ni producción.
> - No iniciar T4 ni Judgment Day.
> - No corregir automáticamente hallazgos.
>
> ## 11. Entregable
>
> Presentá:
>
> 1. Identidad exacta del candidato.
> 2. Modelo y effort efectivos del verificador.
> 3. Dictamen independiente sobre N4/N7.
> 4. Evidencias bajo los roles PostgreSQL reales.
> 5. Evaluación de autenticación compartida.
> 6. Evaluación de datos ocultos en el DOM y respuestas tardías.
> 7. Matriz S17–S21 y garantías de T2 afectadas.
> 8. Resultados de pruebas y sondas independientes.
> 9. Evidencias de navegador y accesibilidad.
> 10. Hallazgos clasificados por severidad.
> 11. Riesgos residuales.
> 12. Viabilidad de la división propuesta.
> 13. Estado actualizado de RDD.
>
> Clasificar los hallazgos en incumplimientos contractuales, riesgos de seguridad, defectos preexistentes y mejoras opcionales.
>
> No ampliar indefinidamente el alcance por mejoras no esenciales.
>
> Finalizá con PASS o FAIL respecto del alcance autorizado, indicando expresamente si el candidato está apto para iniciar RDD.
>
> Actualizá ODD y Engram y detenete después del informe.

Candidato verificado (idéntico al inicio y al final): HEAD `75f7bb5`, árbol `733b620dc6341327e7daa02a2d9d63d5a503d569`, frontend `71cf08123d03768143e28f7aa17a40578479777e`, backend `6be9c72ca27764ed0ecbd610e15aea9781baeb38`. Verificador único: `claude-sonnet-5-5`, effort high. Evidencias e informe: `~/banfield-patin-evidencias/u21-bis-c4-t3-verificacion-final/`.

Dictamen: **FAIL**; no apto para iniciar RDD. L13 sigue FAIL; el PASS de L15 vale solo para su alcance. T2 reabierta y T3 no se cierran. Sin correcciones.

- Backend N4/N7 y roles reales (`banfield_runtime`, `banfield_resolucion_admin`, PostgreSQL 17, aprovisionados con los scripts del repositorio): PASS; sin privilegios faltantes ni excesivos. La sonda informa 57 PASS y 4 FAIL atribuidos a la propia sonda.
- H1 (alta, bloqueante, S20, regresión): con un diálogo nativo abierto, un 401 sin código deja la página inerte; reproducido en Chromium en `/admin/temporadas`.
- H2 (alta, riesgo 2 y L16): tras 401 sin código e ingreso de otra cuenta ADMIN, queda visible el enlace de invitación de un solo uso de la anterior, sin aviso; `/admin/familias/nueva` conserva lo escrito. Por la vía 200 directa ya ocurría en la base.
- H3 (media-alta, L16, regresión): con MFA pendiente el secreto TOTP sigue visible y se envía la confirmación sin identidad verificada.
- H4 (media, L16, regresión): escrituras amparadas en caché se envían con la sesión sin verificar (reproducido en crear temporada; otros cuatro puntos solo por código).
- Opcionales: aviso contradictorio en C3; desborde con apellido largo sin espacios a 320/375 px; sin salida a ingreso ante 401 persistente; aviso administrativo de cambio de cuenta dependiente de `tipo`; función de elegibilidad evaluada por fila.
- Comprobación del padre: sondas de H2 (`linkOfAVisibleToB: true`) y H3 (se envía `mfa/confirmar`) repetidas sobre la copia del candidato.
- Matriz: S17–S19 cumplen con observaciones; S20 no cumple; S21 parcial. T2: S2, S3, S8, S9, S14 cumplen; S15 cumple en alta familiar y la resolución se apoya en la suite previa; S10 y S16 sin cambios en el diff, apoyadas en 1208/1208.
- Preexistentes: P1, navegación inferior a 320×568 (sin agravar), tratamiento del 401 sin código en C3 y alta administrativa, una prueba de foco inestable en `deportista-documentos`.
- División: backend N4/N7 viable primero; la unidad de autenticación no trae pruebas propias y contiene H1–H4; T3-A y T3-B no se separan sin editar código; T3-C depende de la autenticación.
- RDD antes de este registro: riesgo alto, `review_due: true`, 47 rutas; `review.start` ofrecido y no ejecutado.
- Siguiente paso: decisión del usuario sobre un lote de corrección; no autorizado.

### L19 — Lote acotado H1–H4 (2026-12-03)

L18 permanece como FAIL. T3 continúa abierta; `review.start` no autorizado. Autorización textual:

> Verificación final registrada como FAIL. No autorizo review.start ni el cierre de T3.
>
> Autorizo un lote estrictamente acotado a corregir H1, H2, H3 y H4, preservando el backend N4/N7 que superó la verificación independiente.
>
> ## 1. Decisión arquitectónica
>
> La estrategia global de mantener pantallas privadas montadas durante una sesión sin verificar no queda aprobada.
>
> Recuperá el comportamiento preexistente de autenticación para las áreas ajenas a C4.
>
> Para C4, evaluá la alternativa mínima que permita preservar únicamente los borradores y claves de idempotencia necesarios, vinculados a la identidad, solicitud y operación correspondientes.
>
> No autoriza mantener indefinidamente datos privados, secretos, documentos, diálogos ni componentes ajenos a C4 en el DOM.
>
> Limitar la retención por ruta puede ser una solución válida, pero no debe basarse exclusivamente en la URL si C3 y C4 comparten componentes o rutas.
>
> Antes de implementar, documentá brevemente el diseño elegido y sus invariantes de seguridad. Si no requiere ampliar el alcance autorizado, continuá directamente.
>
> ## 2. Preservación de garantías
>
> - Mantener el backend exactamente en el árbol 6be9c72ca27764ed0ecbd610e15aea9781baeb38.
> - Preservar los contratos N4/N7.
> - Preservar B1 y las correcciones aprobadas de idempotencia, concurrencia y elegibilidad.
> - No introducir almacenamiento persistente de borradores o claves en el navegador.
> - No reutilizar datos entre cuentas, escuelas, solicitudes ni operaciones.
> - No modificar permisos PostgreSQL ni migraciones.
> - Preservar las evidencias de la verificación fallida.
>
> ## 3. Correcciones obligatorias
>
> ### H1 — Diálogos y recuperación de sesión
>
> Reproducir la falla en /admin/temporadas con un diálogo abierto.
>
> Corregir el bloqueo de la interfaz y comprobar que la recuperación de sesión no quede impedida por diálogos, portales, controles modales ni mecanismos de bloqueo del foco.
>
> Las áreas ajenas a C4 deben conservar su comportamiento original, salvo las correcciones de seguridad autorizadas.
>
> ### H2 — Invitaciones entre cuentas
>
> Corregir la exposición de enlaces de invitación de un solo uso pertenecientes a una sesión anterior.
>
> Aunque parte del defecto sea preexistente, no queda aceptado como riesgo residual.
>
> Verificar:
>
> - Cambio directo de cuenta.
> - Cambio de cuenta después de una sesión sin verificar.
> - Respuesta tardía de una generación de invitación.
> - Limpieza del estado local y caché asociado.
> - Ausencia del enlace anterior en el DOM de la nueva sesión.
> - Cambio entre administradores de escuelas diferentes, utilizando datos sintéticos.
>
> No registrar secretos ni enlaces reales en las evidencias.
>
> No ampliar los permisos de acceso ni modificar los contratos de invitaciones.
>
> ### H3 — MFA y secreto TOTP
>
> Las pantallas de configuración MFA no deben conservar ni exponer secretos TOTP asociados a una identidad anterior o no verificada.
>
> Comprobar que:
>
> - No se envíen confirmaciones de MFA durante una incertidumbre de identidad.
> - Las respuestas tardías no vuelvan a mostrar secretos anteriores.
> - Un cambio efectivo de cuenta elimine el estado sensible.
> - El flujo normal de configuración MFA siga funcionando.
>
> ### H4 — Escrituras sin identidad verificada
>
> Corregir la escritura reproducida en temporadas.
>
> Inspeccionar también los otros cuatro puntos identificados por el verificador y determinar si el defecto es reproducible.
>
> Impedir el inicio de nuevas mutaciones durante el estado de identidad sin verificar.
>
> Diferenciar las nuevas operaciones de las peticiones que ya fueron enviadas: no afirmar que abortar una petición cliente revierte una transacción del servidor.
>
> Las respuestas de operaciones anteriores no deben actualizar la interfaz de otra sesión.
>
> ## 4. Preservación de C4
>
> Verificar que la solución elegida no reintroduzca:
>
> - B1: sustitución involuntaria del tipo seleccionado.
> - P2: pérdida del borrador de observación durante errores recuperables.
> - N6: pérdida de claves de idempotencia ante errores recuperables.
> - Confirmaciones obsoletas.
> - Reutilización de borradores entre identidades.
> - Acciones habilitadas con versiones o autorizaciones obsoletas.
>
> Ante una identidad definitivamente perdida o diferente, descartar los borradores y claves anteriores.
>
> Ante una incertidumbre recuperable, conservar exclusivamente el estado mínimo necesario sin permitir mutaciones hasta verificar la identidad correspondiente.
>
> ## 5. Pruebas y evidencias
>
> Recuperá las sondas independientes H1–H4 y utilizalas como pruebas de regresión.
>
> Generá evidencia RED/GREEN persistente.
>
> Agregá pruebas propias en el módulo de autenticación compartida, sin depender únicamente de los tests de C4.
>
> Comprobá como mínimo:
>
> - Temporadas.
> - Invitaciones administrativas.
> - Configuración MFA.
> - Documentos privados.
> - C3.
> - C4 familiar.
> - C4 administrativo.
> - Cambio efectivo de cuenta.
> - Recuperación de la misma cuenta.
> - Respuestas tardías.
> - Diálogos abiertos.
> - Navegación y recuperación mediante teclado.
>
> Utilizá Chromium o Playwright para reproducir los defectos que dependen del comportamiento real del navegador.
>
> ## 6. Aclaración PostgreSQL
>
> Revisá las cuatro fallas de la sonda de privilegios efectivos.
>
> Demostrá que corresponden a defectos de la sonda y no a incumplimientos del candidato.
>
> Corregí exclusivamente las sondas aisladas si corresponde y preservá la justificación reproducible.
>
> No modifiques el backend ni sus permisos.
>
> ## 7. Validación
>
> Al finalizar:
>
> - Ejecutá las pruebas focalizadas de autenticación y áreas afectadas.
> - Ejecutá la suite completa de frontend.
> - Ejecutá ESLint, typecheck y build.
> - Reproducí las sondas H1–H4.
> - Comprobá la integridad del backend mediante su identificador de árbol.
> - Ejecutá git diff --check incluyendo archivos nuevos.
> - Actualizá ODD y Engram.
> - Identificá el nuevo candidato.
> - Consultá STATUS de RDD manteniendo el riesgo alto.
>
> No repitas las suites completas de backend si su árbol permanece idéntico y las evidencias existentes siguen siendo válidas.
>
> ## 8. Límites estrictos
>
> - No implementar P1 en este lote.
> - No implementar revocación de tokens.
> - No corregir mejoras cosméticas.
> - No realizar refactorizaciones generales de autenticación.
> - No modificar el backend.
> - No debilitar pruebas.
> - No realizar commits, push, PR ni merge.
> - No iniciar T4.
> - No ejecutar Judgment Day.
> - No iniciar review.start.
> - No realizar todavía otro recheck independiente.
> - No declarar T3 cerrada.
>
> Si una corrección exige ampliar sustancialmente la arquitectura o el alcance, detenete y presentá el problema concreto.
>
> ## 9. Entregable
>
> Presentá:
>
> 1. Diseño elegido y justificación.
> 2. Correcciones H1–H4.
> 3. Cambios respecto de la autenticación original.
> 4. Evidencias RED/GREEN.
> 5. Garantías de C4 preservadas.
> 6. Pruebas de aislamiento y respuestas tardías.
> 7. Resultado de las cuatro sondas PostgreSQL.
> 8. Resultados de las verificaciones.
> 9. Identidad del candidato.
> 10. Estado de RDD.
> 11. Riesgos residuales.
>
> Finalizá con APTO PARA RECHECK H1–H4, REQUIERE CORRECCIONES o BLOQUEADO.
>
> Detenete después del informe.

Diseño registrado antes de implementar (copia en `~/banfield-patin-evidencias/u21-bis-c4-t3-lote4/diseno/`):

Elegido: autenticación preexistente para todo, más una retención mínima en memoria que solo activa C4.

1. `useSession` vuelve a su comportamiento base: un 401 en `/auth/me` cierra la sesión. Excepción única: una sesión ya conocida,
   sin MFA pendiente, que recibe un 401 sin código mientras una pantalla C4 montada declara una operación propia preparada
   (borrador, decisión, confirmación o clave de envío). No depende de la URL: C3 comparte rutas y componentes y no declara nada.
2. En ese caso la identidad queda «sin verificar»: la guarda desmonta toda el área (layout, pantallas, diálogos, portales) y
   muestra solo el aviso con reintento. Nada privado queda en el DOM y la caché privada se elimina.
3. Se conserva en memoria de la pestaña (WeakMap por QueryClient; sin localStorage, sessionStorage ni IndexedDB) lo mínimo,
   con clave identidad + operación + solicitud: alta (valores elegidos y clave pendiente), corrección o retiro (versión y tipo),
   observación o rechazo administrativo (versión y borrador). Una confirmación administrativa no se conserva.
4. La retención se descarta ante: otra identidad (con aviso en C4), 401 con código, MFA pendiente, logout, ingreso nuevo,
   evento `lost`, o navegación distinta tras recuperar. Cada entrada se consume al restaurar.
5. Mientras dura la duda, `apiWrite` rechaza todo despacho (incluidas escrituras ya preparadas antes de la duda). Lo ya enviado
   no se revierte: se aborta la espera en el cliente y C4 conserva la clave o la versión para resolverlo con el servidor.
6. H2/H3: la pantalla de invitaciones y la de MFA se remontan al cambiar la identidad (clave por cuenta), también en el cambio
   directo 200, que ya fallaba en la base.

Invariantes: sin datos privados, secretos, documentos ni diálogos en el DOM sin identidad verificada; nada retenido cruza
cuenta, escuela, solicitud ni operación; ningún despacho de escritura sin identidad; C3 y áreas ajenas como en la base.

Costo aceptado: en una pantalla C4 sin operación preparada y en el resto de la aplicación, un 401 sin código vuelve a cerrar
la sesión como en la base. No amplía el alcance autorizado.

### L20 — Lote H1–H4 implementado (2026-12-03)

Implementado según el diseño de L19, inline. T3 sigue abierta; sin commit; sin `review.start`; sin recheck independiente.

Cambios: `features/auth/retention.ts` (nuevo), `session.ts`, `guards.tsx`, `UnverifiedSession.tsx`, `useAccountChanged.ts`,
`api.ts`, `AdminMfaPage.tsx`, `lib/http.ts` (barrera de escritura), `providers.tsx`, invitaciones (remonte por identidad),
tres componentes C4 y `SolicitudesAdminPage.tsx`; pruebas en `features/auth/aislamiento-sesion.test.tsx` (38). Docs:
`docs/U21-BIS-C4-RESPONSABILIDADES.md` y `frontend/README.md`.

Hallazgos propios durante el lote, corregidos:
- una confirmación MFA preparada se despachaba tras perder o cambiar la identidad;
- la respuesta tardía de un paso de código MFA ya despachado reemplazaba o reabría otra sesión (`startSession`);
- dos grupos de pruebas de respuesta tardía (MFA e invitaciones) pasaban en vacío (efecto revertido por la relectura en
  un caso; respuesta sin `estado` en el otro); se rehicieron con control positivo y ahora fallan en el candidato anterior.

H4, otros cuatro puntos: activación de temporada, vinculación, corrección de apto y revisión documental reproducían el
despacho sin identidad verificada en el candidato fallido (`red/frontend-h4-otros.log`); los cuatro quedan cubiertos.

Evidencia (`~/banfield-patin-evidencias/u21-bis-c4-t3-lote4/`):
- RED contra el candidato fallido: 29 fallan, 9 pasan (guardas de comportamiento que ya existía y controles); MFA tardía
  `red/frontend-mfa-tardia.log`: 2 fallan, 1 control pasa.
- GREEN sobre los bytes finales: suite completa 105 archivos, 2002/2002; áreas de autenticación y afectadas 973/973;
  ESLint, typecheck y build exit 0.
- Sondas originales H1–H4: 41/44; las 3 restantes (P13 ×2, P15) exigen un botón que el diseño elimina. Adaptadas solo en
  copia (`sondas/auth-adaptadas/`): sin botón en el ingreso, sin secreto y sin envío de confirmación.
- Chromium headless con API simulada y datos sintéticos: H1–H4, C3 y C4 (320 y 390) sin errores; el candidato anterior
  reproduce H1–H4.
- PostgreSQL: en contenedor propio descartable la sonda original repite 57 PASS / 4 FAIL; con la siembra del superusuario
  parametrizada (solo copia de la sonda, `sondas/postgres/correccion.diff`) da 61 PASS / 0 FAIL y ningún literal en el
  log. Las 4 fallas eran de la sonda. Backend, permisos y migraciones sin cambios.
- Backend: árbol `6be9c72ca27764ed0ecbd610e15aea9781baeb38`; no se repiten sus suites completas. `git diff --check` limpio,
  incluidos los archivos nuevos.

Residuales:
- preexistente (también en la base): tras un cambio directo de cuenta (200), el texto tipeado en `/admin/familias/nueva`
  permanece en pantalla;
- P1 sin implementar: el logout de otra pestaña no saca la pantalla; con retención C4 queda el aviso hasta reintentar, y
  lo retenido ya fue descartado;
- una petición ya despachada puede completarse en el servidor; abortar la espera no la revierte;
- sin operación C4 preparada, un 401 sin código cierra la sesión y se pierde lo tipeado, como en la base;
- la retención vive en la memoria de la pestaña: recargar la pierde;
- ante un 401 sin código persistente con retención, la única salida del aviso es reintentar o navegar;
- sin E2E contra backend real en este lote; sin revocación de tokens (fuera de alcance).

Riesgo: ítem 2. Siguiente paso: decisión del usuario sobre el recheck independiente H1–H4.

### L21 — Recheck independiente H1–H4: FAIL (2026-12-03)

Autorización textual:

> Autorizo continuar con el cierre técnico de T3.
>
> 1. Delegá un único recheck independiente focalizado en H1–H4 mediante odd-verify, Sonnet High.
> 2. Verificá el candidato c44da119f070bde5998417a091ad3abac696615a, la preservación de B1, P2 y N6, la barrera de escrituras, el aislamiento entre cuentas y las respuestas tardías.
> 3. Validá la justificación de las tres sondas originales adaptadas y las cuatro sondas PostgreSQL corregidas.
> 4. Si el recheck resulta PASS, actualizá ODD y Engram y consultá STATUS de RDD.
> 5. Si el candidato está apto, autorizo iniciar la revisión RDD de riesgo alto, siempre que el gate admita esta autorización. Si exige consentimiento específico sobre el destino, presentalo para confirmación.
> 6. Informá el resultado de RDD y los bloqueantes reales, si existen.
>
> No repitas auditorías generales ni suites completas que ya tengan evidencia válida sobre el mismo candidato.
>
> No amplíes el alcance. Registrá el defecto preexistente de aislamiento del formulario de alta familiar para evaluarlo junto con la tarea transversal P1.
>
> No implementes P1 todavía, no modifiques el backend aprobado, no inicies T4 y no realices commits, push, PR ni merge.
>
> Avanzá sin solicitar confirmaciones intermedias, excepto ante un bloqueante real o un gate obligatorio.
>
> El objetivo es terminar T3 y continuar con el proyecto. Presentá un informe conciso, centrado en el resultado y las acciones pendientes.

Un verificador (odd-verify, Sonnet High) sobre árbol `c44da119f070bde5998417a091ad3abac696615a`, frontend
`ff263d8e32ffd44ffa2bf911a3b9655cd7495cae`, backend `6be9c72ca27764ed0ecbd610e15aea9781baeb38`; identificadores iguales al
inicio y al final. L18 permanece como FAIL.

Dictamen: **FAIL**. H1, H2, H3, preservación (B1, P2, N6), respuestas tardías, las tres sondas adaptadas y las cuatro
sondas PostgreSQL (57/4 original, 61/0 corregida): conformes. H4/S20: no conforme.

Bloqueante R1, introducido por este candidato: la barrera de escritura impide `POST /auth/logout` con `SesionSinVerificar`
(un `ApiError` `unauthenticated`), `logout()` lo toma como sesión ya cerrada y `useLogout` limpia, avisa a otras pestañas y
muestra el ingreso, con la sesión del servidor viva. Dos caminos: cierre preparado antes de la duda; y, durante la duda,
volver a un área de otro rol, donde la guarda evalúa el rol antes que `sinVerificar` y ofrece «Cerrar sesión». Base y
candidato fallido envían 1 petición en la primera secuencia; este candidato, 0. El padre repitió las sondas: 2 aserciones
fallan.

No bloqueantes: una creación de invitación preparada se despacha tras cerrarse o cambiar la sesión (como la base; el
invariante de L19 sobre despachos solo vale durante la duda y en rutas con guarda propia); tras una segunda duda se pierde
el aviso de resultado no confirmado en C4 (el borrador se conserva); una prueba tardía de invitación con duda previa es
débil y el secreto MFA tardío no tiene control positivo en la suite (cubiertos por sondas del verificador).

No verificado: suites completas, lint, build y backend (evidencia de L20); E2E contra backend real; diálogos de
vinculación, apto y revisión en Chromium.

RDD no iniciado: el candidato no está apto. Evidencia: `~/banfield-patin-evidencias/u21-bis-c4-t3-recheck-h1h4/`.
Siguiente paso: decisión del usuario sobre un lote de corrección de R1 y su verificación. Riesgo: ítem 2.

### L22 — Corrección de R1 (2026-12-03)

Autorización textual:

> Autorizo corregir R1 mediante la excepción específica de POST /auth/logout en la barrera de escrituras y la priorización del aviso de sesión sin verificar sobre la pantalla de acceso denegado.
>
> Requisitos:
>
> - El cierre de sesión debe llegar al servidor, conservando las protecciones CSRF correspondientes.
> - No interpretar un fallo local o de transporte como confirmación de cierre de sesión.
> - Mantener la barrera para las demás mutaciones.
> - Preservar H1–H4 y las garantías de C4.
> - Agregar las pruebas de regresión correspondientes.
>
> Ejecutá las pruebas de las áreas afectadas y un recheck independiente limitado a R1.
>
> Si el resultado es PASS, actualizá ODD y Engram, consultá STATUS e iniciá RDD de riesgo alto. Autorizo la revisión del candidato corregido, siempre que el gate admita este consentimiento.
>
> Avanzá sin solicitar confirmaciones intermedias, salvo bloqueantes reales o gates obligatorios.
>
> No incorpores las tres observaciones no bloqueantes de L21. No modifiques el backend, no implementes P1, no repitas auditorías generales y no inicies T4.
>
> Presentá el resultado de RDD y los pendientes estrictamente necesarios para cerrar T3.

Implementado, inline: la barrera de `apiWrite` exceptúa exactamente `POST /auth/logout` (`lib/http.ts`), que sigue pidiendo
su token CSRF; `logout()` solo toma como cierre una respuesta exitosa o un `401 NO_AUTENTICADO` (antes cualquier error
`unauthenticated`, incluido un 401 sin código y un rechazo local); la guarda muestra el aviso de sesión sin verificar antes
de evaluar el rol. Docs actualizadas.

Evidencia (`~/banfield-patin-evidencias/u21-bis-c4-t3-lote5-r1/`): 12 casos nuevos en `aislamiento-sesion.test.tsx`; contra
`c44da119` 6 fallan y 6 pasan (comportamiento que ya existía). Sobre el candidato: `src/features`, `src/layouts`, `src/app` y
`src/lib` 99 archivos, 1939/1939; ESLint, typecheck y build exit 0. Backend sin cambios. Recheck independiente limitado a R1
pendiente. Riesgo: ítem 2.

### L23 — Recheck independiente limitado a R1: PASS (2026-12-03)

Un verificador (odd-verify, Sonnet High) sobre árbol `32649508f0a1b3f81612f78c91d6c8d43926a0fd`, frontend
`56ce71d5420f03abc9636d8338f0a1272fd601cf`, backend `6be9c72ca27764ed0ecbd610e15aea9781baeb38`; identificadores iguales al
inicio y al final. L18 y L21 permanecen como FAIL.

Dictamen: **PASS** para R1: el cierre llega al servidor con CSRF; ningún fallo local o de transporte se toma como cierre; la
barrera sigue bloqueando las demás mutaciones; el aviso tiene prioridad sobre el acceso denegado; sin regresión de H1–H4 ni
de la retención C4 por este cambio. `aislamiento-sesion.test.tsx` 50/50; auth, lib, app y layouts 134/134; sondas propias
165/165 y Chromium con API simulada. El padre repitió las 12 pruebas R1: pasan.

No bloqueantes: `ForbiddenScreen` no informa un cierre fallido; un cierre preparado que falla durante la duda no deja
mensaje tras recuperar; durante la duda una cuenta familiar puede ver el formulario de ingreso administrativo (su envío lo
frena la barrera); con un 401 sin código persistente y retención el aviso no ofrece cierre.

No verificado: suites completas, backend, PostgreSQL y E2E contra backend real.

Evidencia: `~/banfield-patin-evidencias/u21-bis-c4-t3-recheck-r1/`. Siguiente paso autorizado: STATUS e inicio de RDD de
riesgo alto, si el gate admite el consentimiento. Riesgo: ítem 2.

### L24 — Inicio de RDD bloqueado por presupuesto de contexto (2026-12-03)

Se ejecutó sin cambios el `review.start` devuelto por STATUS (riesgo alto, lentes risk, resilience y reliability, ítem 2)
sobre árbol `b730b0059534b13c3947c1c3f3eae108998188a1` (frontend `56ce71d5420f03abc9636d8338f0a1272fd601cf`, backend
`6be9c72ca27764ed0ecbd610e15aea9781baeb38`). Resultado: `lens_context_budget_exceeded`, fase `preflight`,
`mutation_outcome: not_started`; no se creó autoridad de revisión ni hubo pedido de consentimiento. Reintentar este mismo
candidato no puede funcionar.

Tamaño del diff contra HEAD antes de esta entrada: unos 405 KB (6347 líneas): documentación y ODD 103 KB; backend 29 KB;
autenticación compartida 63 KB; C4 familiar y resto 116 KB; C4 administrativo 93 KB.

Salida prevista por el gate: dividir en commits encadenados que entren en el presupuesto y revisar cada rango. Los commits
no están autorizados. Pendiente: decisión del usuario. Evidencia: `~/banfield-patin-evidencias/u21-bis-c4-t3-rdd/`.

### L25 — Entrega por tramos, RDD y cierre técnico de T3 (2026-12-03)

Autorización del usuario:

```text
Autorizo dividir el candidato actual en commits locales y ejecutar RDD por tramos.

Objetivo: superar lens_context_budget_exceeded y cerrar T3 sin modificar el comportamiento funcional ya verificado.

Procedé con la división propuesta, ajustando el orden y tamaño según las dependencias reales y los límites de RDD.

Condiciones:

- Preservá el candidato completo mediante un respaldo Git local verificable antes de comenzar.
- Cada unidad debe ser coherente, compilable y contar con las pruebas correspondientes.
- Consultá STATUS y ejecutá RDD sobre el destino exacto de cada unidad, respetando los gates y el consentimiento requerido.
- No utilices la división para reducir artificialmente la clasificación de riesgo ni eludir controles obligatorios.
- Si un tramo excede el presupuesto de contexto, subdividilo coherentemente.
- No introduzcas cambios funcionales adicionales ni refactorizaciones innecesarias.
- No repitas auditorías o suites completas sin justificación técnica.
- Comprobá al finalizar que los árboles de frontend y backend coincidan con el candidato validado: 56ce71d5 y 6be9c72c, respectivamente, salvo correcciones exigidas por RDD.

Autorizo los commits locales y las revisiones RDD correspondientes, siempre que el gate admita este consentimiento.

Avanzá sin confirmaciones intermedias, salvo que exista un bloqueante real, un hallazgo que requiera modificar el código o un gate que solicite consentimiento específico.

Si todas las unidades superan sus controles, registrá el cierre técnico de T3 en ODD y Engram.

No desactives RDD. No hagas push, PR ni merge. No implementes P1 ni inicies T4 todavía.

Presentá un informe conciso con los commits, resultados de RDD y estado final de T3.
```

Respaldo previo: ref `refs/backup/u21-bis-c4-t3-candidato`, commit `3c68a925ca5f6ecde8d8ec50626d9a9967e275d3`, árbol
`9e330f09f252ceed911aca2238cb5454e107a87c`, y bundle en `~/banfield-patin-evidencias/u21-bis-c4-t3-tramos/`.

Cada tramo de código: riesgo alto, ítem 2; lentes risk, resilience y reliability; consentimiento específico `granted`;
aprobado sin corrección y reconocido (autoridad consumida).

| Commit | Contenido | Linaje | Comprobación del tramo |
|---|---|---|---|
| `3a3ca70` | referencias en backend | `review-e3d8b126ea3cee20` | árbol backend ya validado `6be9c72c` |
| `c5059fe` | autenticación compartida y R1 | `review-6e0485f3fa2a4a93` | lint, build; frontend 1837/1837 |
| `989a761` | C4 familiar | `review-c298a3c659eb7ebe` | lint, build; frontend 1946/1946 |
| `bffc6bc` | C4 administrativo | `review-3abcdf7db2a91ad4` | lint, build; frontend 2014/2014 |

`aislamiento-sesion.test.tsx` se repartió entre los tres tramos de frontend; el archivo final es idéntico al validado.
La documentación y el ODD, antes de esta entrada, pasaron como riesgo bajo sin código ejecutable, sin revisores
(`review-e7bf7d46e10623c9`, reconocido). El código final coincide con el candidato validado: frontend
`56ce71d5420f03abc9636d8338f0a1272fd601cf`, backend `6be9c72ca27764ed0ecbd610e15aea9781baeb38`.

Avisos no bloqueantes de RDD, sin corregir, para trabajo posterior (8 avisos y 4 sugerencias):

- Backend (R3-001, R4-001): el detalle administrativo C4 falla entero si falla la lectura opcional de nombres.
- Autenticación (R3-001): las pruebas de la rama sin verificar llegan en los tramos siguientes; (R3-002) el aviso no
  ofrece cerrar sesión; (R3-003, sugerencia) faltan controles positivos en las pruebas de no despacho.
- C4 familiar (R3-001, R4-001): abrir una fila de la lista con un envío sin confirmar pierde la clave de reenvío;
  sugerencias: nota retenida inexacta tras rechazo CSRF (R3-002) y sin prueba de corrección o retiro en vuelo (R3-003).
- C4 administrativo (R4-001, R3-002 sugerencia): el estado de función deshabilitada no se limpia sin salir del detalle;
  (R3-001) una segunda interrupción puede perder la nota de resultado sin confirmar.

**Cierre técnico de T3**: T3-A a T3-G implementadas, verificadas y entregadas en commits locales. Sin push, PR ni merge.
No hubo E2E contra backend real sobre el candidato final. Siguen pendientes P1 (anterior a T4) y T4 (no autorizada).
Riesgo: ítem 2.

### L26 — Autorización de P1 (2026-12-03)

```text
T3 cerrada y aprobada. Autorizo continuar con P1.

Implementá la corrección acotada del aislamiento de sesión:

- El cierre de sesión desde otra pestaña debe retirar los datos privados de pantalla, limpiar la caché correspondiente y llevar al ingreso.
- Las respuestas tardías no deben restaurar información ni estados de una sesión anterior.
- Corregí el defecto preexistente de /admin/familias/nueva, evitando que los datos introducidos por una cuenta permanezcan visibles para otra.
- Preservá R1, H1–H4 y las garantías de C4.
- No implementes revocación de tokens ni rediseñes la autenticación.

Ejecutá las pruebas de regresión, las verificaciones necesarias de frontend y la verificación independiente focalizada.

Si el resultado es PASS, ejecutá RDD según los gates correspondientes y, una vez aprobado, realizá el commit local de P1 y actualizá ODD y Engram.

Autorizo toda esta secuencia sin confirmaciones intermedias, salvo bloqueantes reales o consentimiento obligatorio de RDD.

No reabras T3, no incorpores los avisos no bloqueantes de L25, no modifiques el backend y no hagas push, PR ni merge.

Al finalizar P1, presentá un informe breve y el plan original de T4 para continuar.

Priorizá cerrar la tarea y avanzar, sin ampliar su alcance.
```

Base: `9bfbd05`. Diseño: la señal `logout` sigue el camino del evento `lost`; ver propuesta en
`~/banfield-patin-evidencias/u21-bis-c4-t3-recheck/propuestas/P1.md`.

### L27 — P1: implementación y verificación (2026-12-03)

- RED: 8 de 10 pruebas nuevas fallan sobre `9bfbd05`. Cambios: la señal `logout` usa el mismo camino que la sesión
  perdida y conserva la entrada observada; una escritura o descarga de una sesión terminada o reemplazada no se despacha ni
  entrega su respuesta (el cierre de sesión queda exceptuado, R1); `/admin/familias/nueva` se remonta por identidad. Una
  prueba que afirmaba el defecto anterior se actualizó.
- Verificación independiente (odd-verify, Sonnet High), frontend `52d7cddc`: **FAIL**. B1 el cierre propio conservaba la
  ruta para la cuenta siguiente; B2 «Ingresar con otra cuenta» informaba una sesión vencida; B3 un `/auth/me` tardío
  rechazaba una escritura de la sesión nueva. Observación: la descarga pendiente se despachaba.
- Un lote de corrección: RED en B1 (pestaña receptora), B3 y descarga. Tras cierre explícito los guards no arrastran ruta
  ni aviso de vencimiento; una verificación de sesión superada no tiene efectos; la descarga se comprueba antes de salir.
- Recheck limitado, frontend `f1bb6de5e4b313aba04b89ea53b89a4eef331307`, backend sin cambios: **PASS**. Autor: suite
  2031/2031, lint y build 0.
- No bloqueante preexistente, sin corregir: un `401 NO_AUTENTICADO` tardío de una verificación anterior cierra la sesión
  nueva (la base se comporta igual).
- No verificado: E2E contra backend real, build de producción, móvil. Una petición ya despachada puede completarse en el
  servidor. Evidencia: `~/banfield-patin-evidencias/u21-bis-p1/` y `u21-bis-p1-verificacion/`. Riesgo: ítem 2.

### L28 — P1: RDD, commit y cierre (2026-12-03)

Consentimiento específico `granted`; riesgo alto, ítem 2; lentes risk, resilience y reliability; aprobado sin corrección y
reconocido (`review-41fc6667dba52304`, autoridad consumida). Commit local `5aab8bc`, árbol
`e182a0a3033bb2f109020b2f1baa5371be35e052`, frontend `f1bb6de5e4b313aba04b89ea53b89a4eef331307`, backend `6be9c72c` sin
cambios. Sin push, PR ni merge.

Avisos no bloqueantes, sin corregir: un error tardío (incluido `401 NO_AUTENTICADO`) de la sesión anterior conserva su
manejo normal y puede cerrar la nueva (R4-001, R3-002, preexistente); falta la prueba de una descarga ya despachada
(R3-001); `SESION_FINALIZADA` no distingue «no se envió» de «el servidor pudo aplicarlo» (R4-002, sugerencia).

P1 cerrada. T4 no autorizada. Riesgo: ítem 2.

### L29 — Autorización de T4 (2026-12-03)

Propuesta presentada:

```text
1. Entorno E2E descartable con datos sintéticos, sin tocar demo ni producción.
2. E2E de C4 y P1.
3. Móvil y accesibilidad.
4. Suites completas y preparación de la demo.
5. Decidir cómo partir la rama en PRs; el push sigue siendo decisión tuya.
¿Autorizás iniciar T4 con ese orden?
```

Respuesta del usuario: «si autorizo». Se mantiene: sin push, PR ni merge; sin tocar demo, producción, Supabase ni
contenedores ajenos. Supuesto: los hallazgos que exijan cambiar código de producto se informan antes de corregirlos.

Ejecutor E2E existente: `.github/scripts/frontend-e2e.sh` (PostgreSQL descartable, backend, Vite, Playwright). No aplica
los permisos de C4 ni enciende su bandera. Pronóstico: menos de 400 líneas autoradas; estrategia `ask-on-risk`.

### L30 — T4-1 y T4-2: E2E reales (2026-12-03)

- El ejecutor aplica los permisos `c4` y `c4-t2` y enciende C4 solo en su base descartable (`E2E_RESPONSABILIDADES`).
- Nuevo `frontend/e2e/responsabilidades.real.spec.ts` (shard 2, 5 escenarios): alta a 320 px, aislamiento y
  confirmación; observación, corrección y rechazo; respuesta perdida con reenvío de la misma clave y retiro; cierre en
  otra pestaña (familia y alta administrativa a medio escribir).
- Corrida sin `E2E_SHARD`: 266 pasan, 5 fallan, 3 omitidos, 4 sin ejecutar (modo no equivalente a CI; README corregido).
- Por shards con las variables de CI: shard 1 146/146; shard 2 129 pasan y 1 falla; shard 3 7/7. Los 5 nuevos pasan.
- Falla abierta, sin corregir: `vinculos-vinculacion.real.spec.ts:99` (volver atrás con una vinculación en vuelo
  muestra el selector abierto y no el botón «Vincular deportistas»). Se reproduce en `75f7bb5`, cuyo frontend es
  idéntico al de `origin/main` (`e1fad07`). No se consultó el estado de CI remoto.
- Frontend: lint 0, typecheck 0, 2031/2031 pruebas, build 0.
- Evidencias: `banfield-patin-evidencias/u21-bis-t4/`.

### L31 — T4-3 y T4-4: verificación integral y preparación (2026-12-03)

- Suites: frontend lint 0, typecheck 0, 2031/2031, build 0; backend `mvnw verify` 1568 pruebas, 0 fallos, 0 omitidas.
- Móvil y teclado (sonda no commiteada; familia 320×568; administración 320, 390 y 1280): sin desborde horizontal,
  sin controles sin nombre ni objetivos menores de 44 px en las pantallas recorridas.
- Abierto: la barra inferior fija del portal familiar tapa, total o parcialmente, controles enfocados por teclado a
  320×568 (inicio, lista, alta y «Cerrar sesión»). Requiere cambio de producto; no se corrigió.
- No verificado: lector de pantalla, dispositivo físico, compilación de producción desplegada, CI remoto.
- RDD de `59d128f` y `242ed69`: `review-8b523bcb0438801a` (riesgo y confiabilidad), aprobada y confirmada. Aviso no
  bloqueante R3-001: el último E2E de P1 vuelve a cargar el documento antes de comprobar el campo vacío, así que no
  demuestra que el borrador no quede en memoria (eso lo cubren las pruebas unitarias de P1).
- Rango `bffc6bc..242ed69` ofrecido por el hook: revisión omitida por el usuario.
- No se ejecutó verificador independiente en T4.

Preparación de una demostración (no se tocó ningún entorno): migraciones hasta V25; roles separados incluido
`banfield_resolucion_admin`; permisos en orden `c1`, `c2a`, `c2b`, `c3a`, `c3a1`, `c3b`, `c4`, `c4-t2`; encender
`AUTOSERVICIO_RESPONSABILIDADES_HABILITADO` y `BANFIELD_RESPONSABLES_ALTA_HABILITADA`; datos sintéticos.

Propuesta de PRs en cadena (decisión y publicación del usuario): 1) `e3ae59f` `2ea7ce6` `75f7bb5`; 2) `3a3ca70`;
3) `c5059fe`; 4) `989a761`; 5) `bffc6bc` `9bfbd05`; 6) `5aab8bc` `5d5a741`; 7) `59d128f` `242ed69` y este registro.
Los tramos 1, 3, 4 y 5 superan las 400 líneas y necesitarían excepción de tamaño o división.

### L32 — Autorización para completar T4 (2026-12-03)

```text
Autorizo completar T4 con las siguientes correcciones:

1. Corregir la barra inferior del portal familiar que tapa controles enfocados a 320×568. Verificar navegación por teclado y adaptación móvil, sin rediseñar la interfaz.
2. Corregir el E2E correspondiente a R3-001. Demostrar que el borrador de una cuenta no permanece accesible para otra sin recargar la página.
3. Ejecutar la verificación independiente obligatoria del cambio en el script de CI.
4. Ejecutar las pruebas afectadas y cumplir los gates de RDD correspondientes.
5. Realizar los commits locales y cerrar T4 si se cumplen los criterios de aceptación.

El fallo preexistente vinculos-vinculacion:99 debe quedar documentado con su evidencia de reproducción en la base. No modificarlo en este lote ni ocultarlo.

No repetir suites completas que no estén afectadas, salvo exigencia obligatoria. No incorporar mejoras opcionales ni reabrir T3.

Autorizo la secuencia completa sin confirmaciones intermedias, salvo bloqueantes reales o consentimiento obligatorio de RDD.

Al finalizar, actualizar ODD y Engram, presentar el estado definitivo de C4 y recuperar la propuesta de los siete PR encadenados con sus dependencias y tamaños.

No hacer push, PR, merge ni desplegar la demo todavía.
```

### L33 — Cierre de T4 (2026-12-03)

Correcciones (`b3a79da`):

- Barra inferior: `scroll-padding-bottom` por debajo de `md` mientras existe la navegación fija (`data-bottom-nav`).
  E2E nuevo a 320×568 con Tab y Shift+Tab en inicio, lista, alta con errores, detalle y lista con datos, sin desborde
  horizontal; a 1280 no se reserva nada. RED: 6 controles tapados. GREEN: ninguno.
- R3-001: el caso administrativo entra con una segunda cuenta ADMIN (creada por SQL solo en la base descartable) en
  el mismo documento y llega al formulario por los enlaces de la aplicación; el caso familiar prepara un alta y la
  cuenta siguiente tampoco recarga. Mutación en copia temporal (borrador retenido en memoria): el caso administrativo
  falla mostrando el texto de la otra cuenta.
- Afectados: E2E de portal, ficha, responsables, mis datos, solicitudes, C4 y P1 62/62, y `adultos-familia` 4/4 con el
  enrolamiento por API de CI (la primera corrida falló solo por orden de enrolamiento). Lint 0, typecheck 0, unitarias
  afectadas 447/447, build 0. No se repitieron las suites completas.

Verificación independiente del script de CI (Sonnet High, base `5d5a741`, `82ba226`): PASS sin bloqueantes. Matriz de
banderas, valores inválidos que fallan antes de levantar nada, permisos en el catálogo real (6 entradas nuevas, sin
`GRANT OPTION` ni `PUBLIC`), shard 3 7/7, enmascarado y limpieza. Comprobación del padre: reparto 146+131+7=284.
No instalado `_shared/verify-method.md`; se usó un encargo explícito. Observaciones no bloqueantes, no corregidas:
con `E2E_SHARD` definido y C4 apagado los specs C4 no se omiten; los permisos C4 se aplican con C3 aunque C4 esté
apagado; sin shard y con C4 apagado también se omiten los casos P1; la verificación de artefactos no conoce el secreto
TOTP de la segunda ADMIN; `docker rm` sin `-v` deja volúmenes (anterior). No medidos: fuentes y tiempos del runner real.

RDD: `f4f7ec4..82ba226` riesgo medio bajo presupuesto, sin revisión exigida. El hook ofreció el acumulado
`bffc6bc..82ba226` y el usuario eligió omitirlo.

Fallo preexistente, documentado y sin modificar: `vinculos-vinculacion.real.spec.ts:99` («suppresses double submission
while pending and keeps its lock after SPA navigation away and back»): tras volver atrás con la vinculación en vuelo,
`toBeDisabled` no encuentra el botón «Vincular deportistas» porque el selector sigue abierto. Reproducción en la base
`75f7bb5` (frontend idéntico a `origin/main` `e1fad07`): 14 pasan y 1 falla, igual que en el árbol de la rama; además
2 de 2 corridas por shards. Evidencia: `banfield-patin-evidencias/u21-bis-t4/one-75f7bb5.log` y
`one-75f7bb5-context.md`. CI remoto sin consultar: si allí también falla, bloqueará el control E2E de los PR.

Estado definitivo de C4: T1–T4 y P1 cerradas en local. Sin push, PR, merge ni despliegue; banderas apagadas por
defecto. No verificado: lector de pantalla, dispositivo físico, build desplegado y CI remoto.

PR en cadena (líneas agregadas más eliminadas: producción / pruebas / documentación = total), cada uno sobre el anterior:

1. `e3ae59f` `2ea7ce6` `75f7bb5`, backend C4 con V24 y V25: 1268/1470/921 = 3659.
2. `3a3ca70`, nombres autorizados (depende de 1): 113/156/0 = 269.
3. `c5059fe`, aislamiento de sesión sin verificar: 300/491/0 = 791.
4. `989a761`, portal familiar (depende de 2 y 3): 748/1624/0 = 2372.
5. `bffc6bc` `9bfbd05`, bandeja administrativa (depende de 1 a 4): 421/945/1578 = 2944.
6. `5aab8bc` `5d5a741`, aislamiento entre pestañas (depende de 3; sus pruebas usan 4): 101/278/66 = 445.
7. `59d128f` a `HEAD`, E2E, ejecutor de CI y barra móvil (depende de 4 a 6): 17/334/93 = 444, más este registro.

Los siete superan o rondan las 400 líneas salvo el 2. La separación se verificó por revisión de T3; CI por PR no
se ejecutó. Elegir la estrategia de cadena y publicar queda para el usuario.

### L34 — Publicación: PR 1 abierto y bloqueado por la auditoría (2026-12-03)

Autorización del usuario (resumen): consultar `origin/main` y su CI, investigar `vinculos-vinculacion:99`, verificar
protección, tamaño y checks, comprobar los siete PR sin reescribir historial, preparar ramas locales que reproduzcan
`4a42148` y, si el primer PR es viable y cumple los gates, push y apertura contra `main`. Sin merge, activación ni
despliegue; sin desactivar controles ni debilitar pruebas.

- `origin/main` = `e1fad07`, CI en verde. Protección: PR obligatorio sin aprobaciones, `enforce_admins`, no estricta,
  cinco checks (`Suite normal`, `Suite db (PostgreSQL 17)`, `Verificación (tipos, lint, pruebas y build)`,
  `Auditoría de dependencias`, `E2E reales (backend + PostgreSQL descartable)`). Sin check de tamaño; existe la etiqueta
  `size:exception`, ya usada en #64.
- `vinculos-vinculacion:99` pasa en la CI remota de `main` y en los dos shards 2 de #65. En local pasa (15/15) si la
  prueba espera el listado de familias antes de volver atrás: carrera de tiempos de la prueba. No se modificó.
- Ramas locales `feat/u21-bis-c4-pr1-backend` … `pr7-e2e-movil` en `75f7bb5`, `3a3ca70`, `c5059fe`, `989a761`,
  `9bfbd05`, `5d5a741`, `4a42148`; la cadena de merges simulada da el árbol de `4a42148` (`b0da65dd`).
- Local por corte: backend `75f7bb5` 1566 y DB 1202, `3a3ca70` 1568 y DB 1210; frontend `c5059fe` 1837/1837,
  `989a761` 1946/1946, `5d5a741` y `4a42148` 2031/2031; `9bfbd05` falló 1 prueba en 2 de 3 corridas completas (pruebas
  distintas, en archivos sin cambios) y pasó 2014/2014 en la tercera. E2E por corte intermedio no ejecutados.
- PR #65 (corte 1, `size:exception`): en verde las suites backend, la verificación frontend y los E2E; en rojo
  `Auditoría de dependencias`: `GHSA-ghv9-86vm-4v8m` (cross-spawn 7.0.6) y `GHSA-37g9-w4hg-h9qr` (ws 8.22.2), sólo
  desarrollo. El lockfile es el de `main` y toda la cadena: bloquea cualquier PR.
- Propuesta no publicada: PR independiente que sólo actualiza el lockfile (cross-spawn 7.1.2, ws 8.23.1). En copia
  temporal de `origin/main`: auditoría limpia, lint, typecheck y build 0; 1803/1804 y luego 1804/1804 (intermitencia
  de foco en `deportista-documentos.test.tsx`). Después, integrar `main` en cada rama con un merge, sin reescribir.
- Vence además el 2026-12-17 la excepción de `picomatch`, que la auditoría ya informa sin uso.

### L35 — Corrección de dependencias integrada y PR 1 listo (2026-12-03)

Autorización del usuario (resumen): PR independiente contra `main` que actualice únicamente
`frontend/package-lock.json`, integrarlo con merge commit si todo pasa, traer `main` a la rama del PR #65 sin reescribir
historial y verificar su CI. Sin integrar #65, sin tocar C4, sin corregir avisos no bloqueantes, desactivar controles ni
activar banderas.

- Revisión RDD previa del acumulado `bffc6bcd..f63baf1` (consentida): `review-3cd9cc52998d7f88`, aprobada y reconocida,
  sin bloqueantes. Avisos para seguimiento: legibilidad R2-001…008; E2E de C4 que no se saltea con `E2E_SHARD` y la
  bandera apagada (R3-001/R4-003); sin prueba del rechazo de una descarga ya enviada (R3-002); `401` tardío preexistente
  (R3-003/R4-001); `SESION_FINALIZADA` no distingue antes y después del envío (R4-002).
- `f6804fc`: cross-spawn 7.0.6→7.1.2 y ws 8.22.2→8.23.1, 6 líneas; descartadas dos marcas `devOptional` colaterales.
  Resuelve `GHSA-ghv9-86vm-4v8m`, `GHSA-37g9-w4hg-h9qr` y `GHSA-m6qr-m48x-3xhh` (publicado durante la corrección).
  Auditoría 0 vulnerabilidades, evaluador 65/65, lint/typecheck/build 0, frontend 1804/1804, verificación
  independiente PASS, RDD `review-f806495b482776aa` aprobada y reconocida sin hallazgos.
- PR #66: 16/16 checks en verde; integrado con merge commit `fbf1122`. CI de `main` en `fbf1122`: backend y frontend en
  verde.
- PR #65: `main` integrado con `4b5e266` (árbol = `75f7bb5` + lockfile; assess: medio, `under_budget`, sin revisión
  pendiente). 16/16 checks en verde, `CLEAN`, sin comentarios de revisión. Listo para integrar; no integrado.
- La integración secuencial simulada de los cortes 1–7 sobre `main` da el árbol de `4a42148` más el lockfile.
- Pendiente: integrar #65 (decisión del usuario); traer `main` a cada rama antes de publicar el siguiente corte; la
  excepción de auditoría `GHSA-fc5q-39xc-vjpf` ya no se usa y vence el 2026-12-17.

### L36 — Publicación secuencial: cortes 1 a 6 integrados, corte 7 bloqueado (2026-12-04)

Autorización del usuario (resumen): integrar #65 y publicar los cortes 2 a 7 de a uno, trayendo `main` con merge,
integrando con merge commit sólo con checks en verde, `CLEAN` y sin bloqueantes, y verificando la CI de `main` antes de
seguir; sin reescribir historial, desactivar controles, debilitar pruebas, activar banderas, desplegar ni iniciar C5.

| Corte | PR | Cabeza | Merge en `main` | CI posterior de `main` (backend, frontend) |
|---|---|---|---|---|
| 1 | #65 | `4b5e266` | `8c1a833` | verde (47256845463, 47256845651) |
| 2 | #67 | `feb3ee0` | `1d420fa` | verde (47266872168, 47266872136) |
| 3 | #68 | `8f7200d` | `4c96889` | verde (47384771676, 47384771761) |
| 4 | #69 | `3260295` | `5427257` | verde (47393559344, 47393559331) |
| 5 | #70 | `26db0ba` | `74759a9` | verde (47402240246, 47402240301) |
| 6 | #71 | `8fdf4db` | `9ec9d89` | verde (47410531531, 47410531525) |
| 7 | #72 | `48bb679` | no integrado | bloqueado |

- En cada corte el diff contra `main` coincidió con el del tramo revisado; assess del merge: medio, `under_budget`.
- #67: `vinculos-vinculacion:99` falló en una de las dos corridas del mismo commit; se relanzaron una vez los jobs
  fallidos (run 47259938437), sin modificar la prueba, y pasaron. La intermitencia también ocurre en CI remota.
- Suite DB en CI del corte 2: 1208 pruebas (corrige el 1210 anotado en L34).
- Hook RDD sobre `9bfbd05..b59fb1d`: omitido por el usuario.
- `main` = `9ec9d89`, árbol idéntico a `5d5a741` más la corrección de dependencias.
- #72 bloqueado: `teclado en un teléfono de 320×568` falla en las dos corridas del shard 2 (runs 47414570374 y
  47414559233; 130 pasan, 1 falla): `expect(vistos.size).toBeGreaterThan(2)` recibe 2 en el recorrido posterior a
  enviar el formulario vacío. En local había pasado.
- Causa: `react-hook-form` 7.92.0 enfoca el primer campo inválido dos veces (la segunda con `setTimeout`). Si ocurre a
  mitad del recorrido, el foco vuelve atrás y el recorrido se corta. Reproducido en copia temporal retrasando ese
  segundo enfoque 25 ms: 4 elementos en lugar de 9, volviendo al mismo control. El valor exacto 2 de CI no se reprodujo.
- Propuesta no aplicada (`propuesta-teclado.diff`, sólo la especificación): esperar el foco en `Deportista` y una tarea
  del navegador antes del recorrido; no cambia aserciones. En copia temporal: 14/14 con CPU limitada, lint y typecheck 0.
- Falta en `main`: E2E de C4, opción `E2E_RESPONSABILIDADES` del ejecutor, corrección de la barra inferior móvil
  (`b3a79da`) y la documentación de T4.

### L37 — Cierre de la integración de C4 (2026-12-04)

Autorización del usuario (resumen): aplicar la corrección propuesta en `responsabilidades.real.spec.ts` como commit nuevo
en #72, preservando las aserciones; verificarla, cumplir RDD, publicar, integrar con merge commit si los 16 checks están
en verde, `CLEAN` y sin bloqueantes, verificar `main` y registrar el cierre. Sin mejoras, banderas, demo ni C5.

- `2a4e97a`: 3 líneas añadidas sólo en la especificación (esperar el foco en `Deportista` y una tarea del navegador);
  ninguna aserción cambiada. Lint y typecheck 0; E2E de autenticación y C4 14/14 en tres corridas. Con una sonda en copia
  temporal, también con CPU limitada ×20, los dos `focus()` programáticos terminan antes del recorrido y no hay otro
  durante él. RDD: assess medio, `under_budget`, sin revisión pendiente. Riesgo: ninguno de la lista.
- #72: 16/16 checks en verde y `CLEAN`, sin reintentos; integrado con merge commit `6934323`. La revisión automática del
  PR corresponde a la cabeza anterior `48bb679`, sin hallazgos.
- CI de `main` en `6934323`: backend 47428487727 y frontend 47428487738 en verde.
- `main` = candidato `4a42148` + corrección de dependencias (#66, `fbf1122`) + las 3 líneas de `2a4e97a`; los commits
  revisados son ancestros de `main`; V24 y V25 presentes; `AUTOSERVICIO_RESPONSABILIDADES_HABILITADO` sigue en `false`.
- **U21-bis/C4 integrada en `main`.** No activada ni desplegada; C5 no iniciada.
- Las entradas L34–L37 de esta bitácora están sólo en la rama local `feat/u21-bis-c4-responsabilidades`; publicarlas
  requiere un PR documental aparte.
- Pendientes: excepción de auditoría `GHSA-fc5q-39xc-vjpf` sin uso, vence el 2026-12-17; intermitencias de
  `vinculos-vinculacion:99` y de algunas pruebas unitarias de foco y paginación; avisos RDD no bloqueantes (L35); antes
  de habilitar C4, medir V24/V25, validar el orden de permisos en el destino y confirmar límites y políticas con el club.
