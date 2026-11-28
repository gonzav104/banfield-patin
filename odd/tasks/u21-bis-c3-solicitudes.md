# U21-BIS · C3-A — Solicitudes familiares de deportistas
Rama `feat/u21-bis-c3-solicitudes` sobre `91112f7`. Entrega local sin publicación. Maven / PostgreSQL real; pruebas primero.
Solo C3-A. C3-B/C, C4/C5/U22, Supabase y migraciones históricas quedan fuera.

## Specs
- S1 · D1: «Valor inicial configurable de 5 solicitudes abiertas por familia.» «Contabilizar PENDIENTE y OBSERVADA.» «Los estados terminales no consumen plazas.» «Los reintentos idempotentes no consumen plazas adicionales.» «Control transaccional e independiente del límite de C2.» «Confirmación del valor con el club obligatoria antes de producción.»
- S2 · D2: «Separar datos personales declarados de metadatos operativos y de auditoría.» «Conservar los datos necesarios mientras la solicitud permanezca abierta.» «En una aprobación, retirar los datos personales redundantes una vez trasladados los necesarios, preservando la atomicidad, trazabilidad e idempotencia.» «Diseñar la persistencia para permitir la eliminación posterior de datos personales de solicitudes terminales.» «No inventar plazos de retención ni implementar una purga automática todavía.» «La política definitiva de retención, incluyendo solicitudes rechazadas y canceladas, respaldos y vigencia de la protección idempotente, es una condición obligatoria antes de producción.» «No registrar valores personales en logs ni en auditorías que no los requieran.»
- S3 · D3: «Permitir solicitudes independientes.» «No consultar deportistas ni solicitudes de otras familias durante el envío familiar.» «Calcular coincidencias exclusivamente al consultar desde ADMIN, dentro de su alcance autorizado.» «No actualizar automáticamente otras solicitudes al crear un deportista.» «Ante creación concurrente, impedir duplicados mediante controles transaccionales y restricciones de unicidad.» «La operación que pierde la carrera recibe un conflicto administrativo controlado y conserva su solicitud abierta.» «Nunca crear vínculos automáticamente.» La resolución administrativa queda para C3-B.
- S4 · D4: «Alta nueva: 201.» «Misma clave y mismo contenido: reproducción del resultado idempotente conforme al contrato.» «Misma clave con contenido diferente: 409.» «Nueva clave para un DNI con solicitud abierta en la propia familia: 200 con el ID y estado vigente de la solicitud existente.» «No modificar datos, versión ni cuota por ese reenvío.» «Las correcciones se realizan explícitamente mediante PUT con versión.» «Resolver la idempotencia y la existencia de una solicitud propia antes de rechazar por cuota.» «Documentar la interacción entre idempotencia, corrección de DNI, estados terminales y eliminación del detalle personal.»
- S5 · D5, condiciona C3-B: «Vincular no modifica automáticamente los datos personales del deportista.» «No modificar responsabilidades ni vínculos previos.» «No designar automáticamente un vínculo principal fuera del contrato vigente.» «Recuperar y verificar las invariantes existentes sobre vínculos principales antes de implementar C3-B.» «Las responsabilidades y correcciones de identidad permanecen fuera de C3.»
- S6 · «Migración V23 aditiva.» «Modelo de persistencia de solicitudes.» «Datos tipados, estados y transiciones.» «Restricciones de integridad y concesiones mínimas.» «Configuración de cuota y bandera deshabilitada por defecto.» «API familiar de creación, consulta, corrección y cancelación lógica.» «Control optimista de versiones.» «Idempotencia y cuota transaccional.» «Aislamiento estricto por escuela y familia.» «Contrato OpenAPI.» Verificar FK, cascada, eliminación y unicidad en PostgreSQL antes de consolidar.
- S7 · Pruebas: «Migración V22 a V23.» «Concesiones mínimas.» «Estados y transiciones.» «Aislamiento entre familias y escuelas.» «Respuestas 404 uniformes.» «Ausencia de consultas a deportistas durante el envío.» «DNI existente e inexistente con comportamiento familiar equivalente.» «Idempotencia concurrente.» «Cuota concurrente.» «Solicitudes abiertas duplicadas.» «Corrección concurrente.» «Corrección de DNI y restricciones de unicidad.» «Protección con bandera deshabilitada.» «Ausencia de acceso a fichas y documentación sin vínculo autorizado.»

## Tasks
- [ ] T1 · S2 S3 S4 S6 S7 · inline · V23, concesiones mínimas y prueba real de migración/proyección/retención. Riesgo 1, 2.
- [ ] T2 · S1 S2 S3 S4 S6 S7 · inline · API familiar y contratos, con pruebas de privacidad y concurrencia. Riesgo 2, 4.
- [ ] T3 · S5 S7 · inline y verificador independiente al cierre · Integración funcional y RDD; dejar explícitas las condiciones de B.

## Log
### L1 — autorización del usuario (texto original)

> Apruebo el plan técnico de U21-bis/C3 registrado en Engram #1677, con las siguientes decisiones y condiciones.
>
> ## Decisiones de negocio aprobadas
>
> D1 — Límite de solicitudes:
> - Valor inicial configurable de 5 solicitudes abiertas por familia.
> - Contabilizar PENDIENTE y OBSERVADA.
> - Los estados terminales no consumen plazas.
> - Los reintentos idempotentes no consumen plazas adicionales.
> - Control transaccional e independiente del límite de C2.
> - Confirmación del valor con el club obligatoria antes de producción.
>
> D2 — Retención:
> - Separar datos personales declarados de metadatos operativos y de auditoría.
> - Conservar los datos necesarios mientras la solicitud permanezca abierta.
> - En una aprobación, retirar los datos personales redundantes una vez trasladados los necesarios, preservando la atomicidad, trazabilidad e idempotencia.
> - Diseñar la persistencia para permitir la eliminación posterior de datos personales de solicitudes terminales.
> - No inventar plazos de retención ni implementar una purga automática todavía.
> - La política definitiva de retención, incluyendo solicitudes rechazadas y canceladas, respaldos y vigencia de la protección idempotente, es una condición obligatoria antes de producción.
> - No registrar valores personales en logs ni en auditorías que no los requieran.
>
> D3 — Mismo DNI en distintas familias:
> - Permitir solicitudes independientes.
> - No consultar deportistas ni solicitudes de otras familias durante el envío familiar.
> - Calcular coincidencias exclusivamente al consultar desde ADMIN, dentro de su alcance autorizado.
> - No actualizar automáticamente otras solicitudes al crear un deportista.
> - Ante creación concurrente, impedir duplicados mediante controles transaccionales y restricciones de unicidad.
> - La operación que pierde la carrera recibe un conflicto administrativo controlado y conserva su solicitud abierta.
> - Nunca crear vínculos automáticamente.
>
> D4 — Idempotencia y reenvíos:
> - Alta nueva: 201.
> - Misma clave y mismo contenido: reproducción del resultado idempotente conforme al contrato.
> - Misma clave con contenido diferente: 409.
> - Nueva clave para un DNI con solicitud abierta en la propia familia: 200 con el ID y estado vigente de la solicitud existente.
> - No modificar datos, versión ni cuota por ese reenvío.
> - Las correcciones se realizan explícitamente mediante PUT con versión.
> - Resolver la idempotencia y la existencia de una solicitud propia antes de rechazar por cuota.
> - Documentar la interacción entre idempotencia, corrección de DNI, estados terminales y eliminación del detalle personal.
>
> D5 — Deportistas existentes:
> - Vincular no modifica automáticamente los datos personales del deportista.
> - No modificar responsabilidades ni vínculos previos.
> - No designar automáticamente un vínculo principal fuera del contrato vigente.
> - Recuperar y verificar las invariantes existentes sobre vínculos principales antes de implementar C3-B.
> - Las responsabilidades y correcciones de identidad permanecen fuera de C3.
>
> Registrá estas decisiones como aprobadas en ODD y Engram.
>
> ## Documentación de C2
>
> En el worktree independiente ~/worktrees/banfield-u21bis-c2-docs:
>
> - Verificá que los cambios se limiten a §4.5.9 y la nota ODD correspondiente.
> - Ejecutá los controles documentales aplicables.
> - Aplicá el flujo Gentle AI/RDD vigente para cambios exclusivamente documentales.
> - Generá el commit documental independiente.
> - No hagas push ni abras PR todavía.
>
> ## Implementación autorizada: exclusivamente C3-A
>
> Trabajá en:
>
> ~/worktrees/banfield-u21bis-c3
>
> Rama: feat/u21-bis-c3-solicitudes.
>
> Base esperada: 91112f7.
>
> Implementá C3-A conforme al plan aprobado:
>
> - Migración V23 aditiva.
> - Modelo de persistencia de solicitudes.
> - Datos tipados, estados y transiciones.
> - Restricciones de integridad y concesiones mínimas.
> - Configuración de cuota y bandera deshabilitada por defecto.
> - API familiar de creación, consulta, corrección y cancelación lógica.
> - Control optimista de versiones.
> - Idempotencia y cuota transaccional.
> - Aislamiento estricto por escuela y familia.
> - Contrato OpenAPI.
>
> Antes de consolidar la solución de FK compuesta con actualización en cascada, verificá su comportamiento real en PostgreSQL, incluyendo transiciones, eliminación del detalle y restricciones de unicidad. Si presenta problemas materiales, informá las alternativas sin alterar las reglas de negocio.
>
> ## Verificación obligatoria
>
> Utilizá ODD con pruebas primero, conforme a las instrucciones vigentes.
>
> Incluí pruebas para:
>
> - Migración V22 a V23.
> - Concesiones mínimas.
> - Estados y transiciones.
> - Aislamiento entre familias y escuelas.
> - Respuestas 404 uniformes.
> - Ausencia de consultas a deportistas durante el envío.
> - DNI existente e inexistente con comportamiento familiar equivalente.
> - Idempotencia concurrente.
> - Cuota concurrente.
> - Solicitudes abiertas duplicadas.
> - Corrección concurrente.
> - Corrección de DNI y restricciones de unicidad.
> - Protección con bandera deshabilitada.
> - Ausencia de acceso a fichas y documentación sin vínculo autorizado.
>
> Ejecutá las verificaciones independientes y las revisiones RDD exigidas por el riesgo y la configuración vigente. No eludas las solicitudes de consentimiento ni los reconocimientos correspondientes.
>
> Respetá exactamente las asignaciones de modelos y reasoning effort de los workers ODD definidos en AGENTS.md.
>
> ## Restricciones
>
> - No implementar C3-B ni C3-C.
> - No iniciar C4, C5 ni U22.
> - No modificar Supabase ni migraciones históricas.
> - No alterar el checkout principal.
> - No usar stash, rebase, force push ni bypass.
> - No hacer push, abrir PR ni realizar merges.
> - No introducir reglas de negocio adicionales sin autorización.
> - Si detectás un bloqueo de diseño o una incompatibilidad material, detenete e informalo.
>
> Al finalizar, presentá los commits locales, alcance implementado, resultados de pruebas, evidencia de revisiones, riesgos pendientes y condiciones necesarias para comenzar C3-B.
>
> Persistí los resultados en Engram y respondé íntegramente en español.

### L2 — RED y GREEN de persistencia
- RED en PostgreSQL 17.11: V22 se aplicó con datos sintéticos; Flyway no encontró V23.
- GREEN: migración V22→V23, proyección de OBSERVADA/PENDIENTE/CANCELADA, unicidad de abiertas y corrección de DNI, retiro del detalle terminal con resultado idempotente preservado y permisos efectivos de runtime. No se consolidó la FK hasta observar su comportamiento en PostgreSQL.
- La aprobación y sus efectos, la API familiar y su configuración están fuera de esta prueba de persistencia. C3-B sigue explícitamente fuera de esta entrega.

### L3 — verificación de persistencia
- Verificador independiente (odd-verify, modelo y esfuerzo asignados): comparación V1–V22 byte a byte, sin bloqueos materiales en T1. Propuso sondas de separación por escuela, estado inalterado tras rechazo y privilegios efectivos; incorporadas al test ejecutado por el padre.
- PostgreSQL 17.11: 5/5 en `V23SolicitudesFamiliaresDbTest`; control estático `V2MigracionEstaticaTest`: 7/7. La suite independiente no pudo usar sockets locales ni leer documentación fuera de su copia; se ejecutó la suite real en el worktree completo.
- El corte de persistencia queda sujeto a RDD. Cuota, bandera, API, OpenAPI y pruebas HTTP/concurrencia quedan en T2/T3.
[INFO] Tests run: 1552, Failures: 0, Errors: 0, Skipped: 0
