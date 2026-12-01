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
- [x] T1 · d90dc74 · S2 S3 S4 S6 S7 · inline · V23, concesiones mínimas y prueba real de migración/proyección/retención. Riesgo 1, 2.
- [x] T2 · 749c3f9 + 06315c5 · S1 S2 S3 S4 S6 S7 · inline · API familiar y contratos, con pruebas de privacidad y concurrencia. Riesgo 2, 4.
- [x] T3 · 06315c5, reconocimiento nativo · S5 S7 · inline y verificador independiente al cierre · Integración funcional y RDD; dejar explícitas las condiciones de B.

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

### L4 — reconocimiento de V23 y RED de la API
- `d90dc74` fue aprobado en cuatro lentes y reconocido por Gentle AI: `review-5b8b215ab3cef9b6`, autoridad consumida. Hallazgos no bloqueantes guardados en Engram #1685 antes del reconocimiento: alcance del rol de lectura, orden de concesiones y replay de 200/OBSERVADA.
- RED de la API, con V23 instalado: el POST real respondía 404 en vez de 201. Se implementó el contrato familiar sin incorporar resolución administrativa. El rol runtime invoca una función acotada para corregir/cancelar; el CRUD nunca opera sobre deportistas, vínculos ni documentos.
- El ensayo de carga documental usa el motor de preautorización activo y un almacén simulado sin interacciones. Los controles OpenAPI distinguen el único DELETE lógico permitido; se mantienen las guardas contra borrado y PATCH en las demás rutas.

### L5 — contrato y sondas independientes de C3-A
- Pruebas HTTP sobre PG17: 404 uniforme, ausencia de SQL sobre deportistas, cuota e idempotencia, reenvío 200/OBSERVADA, cancelación y DNI corregido, permisos de función y bandera apagada. Las carreras esperan dos bloqueos observados antes de liberar la fila de la familia. Se verificó ficha denegada y carga denegada con el motor activo, sin interacción con el almacén.
- El verificador independiente reprodujo dos situaciones adicionales: misma clave y DNI en escuelas distintas mientras la familia ajena mantiene un lock, y carrera de cancelación contra corrección sobre una revisión. Las sondas se ejecutaron en PG17 y se incorporaron al test HTTP.
- Controles corregidos antes de congelar el candidato: versión de PUT publicada como decimal de cadena, sin ejemplos, y nuevo consumidor explícito del `lock_timeout` vigente de vínculos. No se alteró el timeout ni ningún consumidor previo.
- C3-B no se inició: aún requiere autorización propia y verificación de la semántica vigente de vínculo principal. V4 ya exige a lo sumo un vínculo activo principal y actor/fecha al activar.
- Candidato final: suite normal 1554/1554 y lote PG17 26/26 (15 casos de C3-A con sondas y 11 de V5). El intento integral PG del verificador ejecutó 1144 casos: 1142 correctos y dos errores de conexión en V5 antes de las aserciones; sus fuentes son idénticas a la base. El lote focalizado incluyó y pasó V5. No se declara verde la corrida integral.
- Riesgos 2 y 4: autorización por escuela/familia y concurrencia de actualización, cuota y clave. Verificación independiente sin bloqueantes funcionales reproducidos tras incorporar las sondas y los ajustes. RDD del corte API pendiente de consentimiento; C3-B y C3-C no implementados.

### L6 — corrección de compatibilidad y cierre local
- RDD de `749c3f9`: R1-001, R3-001 y R4-001 señalaron el mismo bloqueo, el checksum cambiado de V23. El usuario autorizó restaurarla y agregar V23.1. RED verificó el hash distinto y la función instalada prematuramente. `06315c5` preservó el archivo original y trasladó la función sin cambios en 155 líneas, dentro del presupuesto de 200.
- GREEN: 8/8 estáticas y 16/16 PostgreSQL 17.11. Flyway validó V22 → V23.1, y V23 original con datos → V23.1. También se comprobaron concesiones y API. La suite normal previa fue 1554/1554; la integral PostgreSQL previa registró dos rechazos de conexión en V5, no declarados verdes; el lote focalizado anterior pasó V5 (11/11).
- El proveedor recuperó el linaje `review-672704f5d5c3041c` mediante el sucesor `review-3bdba2cd8ebd3e69`, con los mismos cuatro lentes. Aprobación reconocida: `gentle-ai.review-acknowledged/v1`, autoridad consumida. Engram #1690 conserva los tres hallazgos no bloqueantes: crecimiento de claves idempotentes para el mismo DNI abierto, claridad del resumen de rutas y cobertura de `Location` en replay. No reabren la revisión.
- C3-A cerrado localmente, bandera apagada; sin publicación. Antes de C3-B: autorización propia y cotejo del contrato vigente de vínculo principal. Antes de producción: confirmar cuota de 5 con el club y acordar retención, respaldos, vigencia idempotente y mitigación de acumulación de claves. No se modificaron migraciones históricas ni Supabase.

### L7 — D6 y D7 aprobadas; preparación de C3-A.1
El usuario acreditó 1147/1147 en PostgreSQL sobre `722000d` (Engram #1694). Los rechazos de conexión anteriores no se reprodujeron en esa corrida y su causa no está demostrada.

**D6 — Vínculos (aprobada; no autoriza comenzar C3-B):**
- «El primer vínculo autorizado de un deportista nuevo queda principal.»
- «Un vínculo nuevo no reemplaza a un principal activo.»
- «Si no existe principal activo, un vínculo nuevo autorizado queda principal.»
- «Si la familia solicitante ya tiene un vínculo activo, la resolución no lo modifica ni lo promueve automáticamente.»
- «No modificar vínculos de otras familias.»
- «No vincular deportistas inactivos.»
- «No reactivar vínculos propios inactivos implícitamente al resolver una solicitud.»
- «La reactivación queda reservada al flujo administrativo vigente, con sus autorizaciones, controles y auditoría.»
- «Una vez reactivado expresamente mediante ese flujo, ADMIN podrá resolver la solicitud sin duplicar ni volver a modificar el vínculo.»

**D7 — Protección de claves idempotentes (parámetros iniciales aprobados):**
- «Límite persistente configurable de 100 claves protegidas por escuela y familia.»
- «Horizonte configurable de protección idempotente de 30 días.»
- «Los reenvíos con claves existentes y vigentes deben seguir funcionando aunque se haya alcanzado el límite.»
- «Una clave nueva que exceda el límite debe recibir un 429 controlado.»
- «No eliminar claves todavía protegidas para liberar espacio.»
- «El control debe ser transaccional y resistente a concurrencia.»
- «No modificar solicitudes ni consumir cuota adicional mediante reenvíos.»
- «No introducir filtraciones entre familias o escuelas.»
- «No registrar valores personales innecesarios.»

«Estos parámetros son iniciales y deberán validarse antes de producción.» «El horizonte de protección idempotente no constituye una política de retención de los datos personales declarados en solicitudes.» C3-A.1 está condicionada a resolver cualquier decisión adicional de negocio; no se inicia C3-B.

### L8 — contrato técnico propuesto para C3-A.1; pendiente de aprobación
- Mantener la identidad de cada clave por escuela y cuenta; el límite cuenta todas las cuentas de la misma escuela y familia. Bajo el bloqueo de la fila de familia, tomar un único instante del reloj de PostgreSQL. Resolver primero el reenvío protegido: conserva estado HTTP, cuerpo y `Location` cuando corresponda; una huella distinta sigue devolviendo 409. No renueva el vencimiento.
- Para admitir una clave nueva, retirar únicamente filas idempotentes vencidas del mismo ámbito, con privilegio acotado, y comprobar el cupo físico antes de la inserción. Si las protegidas alcanzan el límite, devolver 429 sin liberar claves vigentes; la cuota de solicitudes abiertas sigue siendo independiente. Una baja de configuración no quita protección a las existentes. Sin tarea periódica, las filas de familias sin nuevos envíos pueden permanecer, pero no acumular nuevas filas; un exceso previo no permite crecer. No borrar sobres, datos declarados ni auditoría.
- Propuesta de migración aditiva: `V23.2`, verificada en Flyway 12.4.0 entre V23.1 y V24. Guardar vencimiento por clave con índice por escuela, familia y vencimiento; sin cambiar V23 ni V23.1. No llevar huellas ni valores declarados a logs. No se encontró una tarea programada de purga de esta tabla y no se necesita una para el límite por familia.
- Decisión de negocio pendiente: si una clave vencida se procesa como un envío nuevo según D4 y el estado actual, puede devolver 200 por el DNI propio aún abierto o crear una solicitud nueva si cambió el DNI o la anterior terminó, siempre sujeto a los cupos. También se propone contar las claves preexistentes desde su creación original, sin reiniciar el plazo durante la migración. No aplicar ninguna de estas reglas hasta aprobación.

### L9 — D7.1 y D7.2 aprobadas
El usuario autorizó exclusivamente C3-A.1 y aceptó que un reintento vencido pueda crear una solicitud nueva. Las claves preexistentes cuentan su plazo desde la creación original. Las reglas y el alcance de C3-A.1 están en `odd/tasks/u21-bis-c3a-1-idempotencia.md`. Requisito para C3-C: «el frontend no debe reenviar automáticamente operaciones fuera del horizonte de protección idempotente». No se implementa frontend en esta entrega.
