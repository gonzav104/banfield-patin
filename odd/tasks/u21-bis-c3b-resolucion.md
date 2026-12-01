# U21-bis · C3-B — Resolución administrativa de solicitudes
Rama `feat/u21-bis-c3-solicitudes`; base `c218a1e` sobre `91112f7`; entrega local sin publicación. Maven offline y PostgreSQL real. Estrategia al publicar: consultar por riesgo; tamaño previsto >400 líneas de autoría.

## Specs
- S1 · «Bandeja administrativa de solicitudes.» «Consulta de detalle.» «Coincidencias de deportistas exclusivamente para ADMIN dentro de su escuela.» «ADMIN, MFA, CSRF y aislamiento por escuela.» «Contratos OpenAPI correspondientes.» §4.9: filtros por estado/familia/tipo, orden por antigüedad y contador de pendientes; el único tipo implementado es alta de deportista.
- S2 · D6: «El primer vínculo autorizado queda principal.» «Un nuevo vínculo no reemplaza un principal activo.» «Si no existe principal activo, el nuevo vínculo autorizado queda principal.» «Si la familia ya tiene un vínculo activo, no modificarlo ni promoverlo automáticamente.» «No reactivar vínculos inactivos implícitamente.» «La reactivación corresponde al procedimiento administrativo vigente.» «No vincular deportistas inactivos.» «No modificar vínculos de otras familias.»
- S3 · D8: «Vincular únicamente al deportista activo de la misma escuela cuyo DNI normalizado coincida con el declarado en la solicitud.» «No permitir seleccionar arbitrariamente otra ficha.» «Verificar nuevamente la coincidencia, el estado activo y el alcance autorizado dentro de la transacción de resolución.» «No sobrescribir los datos personales del deportista existente.» «Mantener íntegramente D6 y las invariantes vigentes de vínculos principales.» «Para crear y vincular, reutilizar las validaciones del alta vigente.» «DNI, nombre y apellido obligatorios. Los demás campos permanecen opcionales conforme al contrato vigente.» «Si existe una coincidencia que impide crear o vincular, devolver un conflicto administrativo controlado, sin conceder acceso ni cerrar indebidamente la solicitud.»
- S4 · D9: «Apruebo los siguientes códigos tanto para observar como para rechazar:» `DATOS_INCOMPLETOS`, `NO_PUDIMOS_VERIFICAR`, `CONTACTE_AL_CLUB`. «Observar exige un detalle orientado a la corrección de los datos de la propia solicitud.» «Rechazar devuelve únicamente el código de motivo a la familia.» «Tener una longitud acotada y validación del lado del servidor.» «Referirse exclusivamente a la información de la solicitud.» «No revelar la existencia de un DNI registrado, datos de otras familias, vínculos ajenos ni información administrativa reservada.» «No reproducir automáticamente información de coincidencias ni excepciones internas.» «Documentá esta restricción para C3-C y reconocé que la validación técnica de texto libre no garantiza por sí sola su neutralidad semántica.» «Incluí pruebas para códigos desconocidos, detalles obligatorios, límites de longitud y ausencia de exposición automática de información reservada.»
- S5 · «Control optimista de estado y versión.» «Resolución atómica de solicitud, deportista, vínculo y auditoría.» «Orden de bloqueos compatible con los servicios existentes.» «Prevención de duplicados ante resoluciones concurrentes.» «Conflictos administrativos controlados.» «Rollback integral ante errores.» «Retiro del detalle personal redundante de solicitudes aprobadas conforme a D2.» «Preservación de trazabilidad e idempotencia conforme a D7.1 y D7.2.»
- S6 · «No registrar valores personales innecesarios.» «Mantener la imposibilidad de consultar deportistas o solicitudes ajenas desde la API familiar.» «Mantener la bandera deshabilitada por defecto.» «No introducir responsabilidades ni correcciones de identidad correspondientes a C4 y C5.» Sin reescrituras, migraciones históricas, Supabase ni cambios a otros worktrees.
- S7 · «Aplicá ODD con pruebas primero.» Matriz: creación y vínculo nuevo/existente; principal y vínculos propios activos/inactivos; observación/rechazo; concurrencia ADMIN–ADMIN y con corrección/cancelación, DNI entre familias/ADMIN; alcance escuela, MFA/CSRF, rollback, retiro del detalle, reenvío y no acceso indebido a ficha/documentos. «Utilizá PostgreSQL real y verificación independiente en los aspectos críticos de seguridad y concurrencia.» «No repitas las suites de la línea base ya acreditadas. Ejecutá las suites completas sobre el candidato final de C3-B.» «Aplicá ODD, verificación independiente y RDD conforme a la configuración vigente, respetando los consentimientos y reconocimientos específicos.»

- S8 · R1-001: «Rol dedicado exclusivamente a la resolución administrativa de solicitudes.» «Impedir que el rol común obtenga esos privilegios mediante membresías directas, indirectas, herencia o SET ROLE.» «Verificar que no existan caminos equivalentes mediante escrituras directas u otras funciones accesibles al rol común.» «Garantizar que JPA y JDBC participan en la misma transacción y conexión física.» «No utilizar una segunda transacción ni REQUIRES_NEW para cerrar la solicitud o registrar su auditoría.» «Registrar obligatoriamente un único evento de resolución, sin copiar datos personales declarados ni texto libre.» «Si falla la auditoría, revertir toda la operación, incluyendo deportista, vínculo, estado y retiro del detalle.» «No utilizar el rol común como fallback.» Backend autenticado como frontera; sin prueba criptográfica en PostgreSQL. Nueva revisión íntegra desde `db627c9`, consentimiento específico.

## Tasks
- [x] T1 · S1/S6/S7 · en línea; lectura ADMIN paginada/detalle/coincidencias, OpenAPI y controles de privacidad. Riesgo 2 (lectura administrativa con datos declarados). `db627c9`; RDD reconocida (L4).
- [x] T2 · S2–S7 · en línea; resolución por estado y versión, dominio de vínculos existente, persistencia y permisos aditivos, retiro de datos y auditoría. Riesgo 1, 2, 4 (persistencia, alcance, efectos concurrentes). `8eabbea` intacto; revisión inicial liberada sin aprobación (L7), reemplazada por RDD íntegra reconocida (L11).
- [x] T2.1 · S1–S8 · corrección integral R1-001, en línea con verificación independiente de PostgreSQL; riesgo 1, 2, 4, 5. `7786894`; R1-001 del linaje original cerrado con la revisión íntegra reconocida (L11).
- [x] T2.2 · S7/S8 · en línea; corrección RDD acotada R3-001/R4-001 y verificación independiente. Riesgo 2 (concesiones incompletas del login de resolución). `dcd5b5b`, aprobado y reconocido (L11).
- [x] T3 · S7/S8 · verificación independiente y cierre; contratos, concurrencia PostgreSQL real y suites completas sobre `dcd5b5b`, RDD reconocida (L11). Este commit registra solo evidencia ODD. No publicación.

## Log
### L1 — aprobación D8/D9

```text
Apruebo expresamente el contrato de resolución administrativa propuesto y registrado en Engram #1708.

## D8 — Creación y vinculación
- Vincular únicamente al deportista activo de la misma escuela cuyo DNI normalizado coincida con el declarado en la solicitud.
- No permitir seleccionar arbitrariamente otra ficha.
- Verificar nuevamente la coincidencia, el estado activo y el alcance autorizado dentro de la transacción de resolución.
- No sobrescribir los datos personales del deportista existente.
- Mantener íntegramente D6 y las invariantes vigentes de vínculos principales.
- Para crear y vincular, reutilizar las validaciones del alta vigente.
- DNI, nombre y apellido obligatorios. Los demás campos permanecen opcionales conforme al contrato vigente.
- Si existe una coincidencia que impide crear o vincular, devolver un conflicto administrativo controlado, sin conceder acceso ni cerrar indebidamente la solicitud.

## D9 — Catálogo cerrado de motivos
Apruebo los siguientes códigos tanto para observar como para rechazar:

- DATOS_INCOMPLETOS
- NO_PUDIMOS_VERIFICAR
- CONTACTE_AL_CLUB

Observar exige un detalle orientado a la corrección de los datos de la propia solicitud.

Rechazar devuelve únicamente el código de motivo a la familia.

El detalle de una observación debe:

- Tener una longitud acotada y validación del lado del servidor.
- Referirse exclusivamente a la información de la solicitud.
- No revelar la existencia de un DNI registrado, datos de otras familias, vínculos ajenos ni información administrativa reservada.
- No reproducir automáticamente información de coincidencias ni excepciones internas.

Documentá esta restricción para C3-C y reconocé que la validación técnica de texto libre no garantiza por sí sola su neutralidad semántica.

Incluí pruebas para códigos desconocidos, detalles obligatorios, límites de longitud y ausencia de exposición automática de información reservada.

## Autorización
Registrá D8 y D9 en ODD y Engram.

Autorizo continuar con la implementación completa de C3-B conforme al plan y las decisiones D1–D9.

Mantené las verificaciones, restricciones y condiciones previamente establecidas.

No repitas las suites de la línea base ya acreditadas. Ejecutá las suites completas sobre el candidato final de C3-B.

Aplicá ODD, verificación independiente y RDD conforme a la configuración vigente, respetando los consentimientos y reconocimientos específicos.

No inicies C3-C, C4, C5 ni U22.

No hagas push, PR ni merge.

Respondé íntegramente en español.
```

### L2 — línea base y ruta
- Se conserva evidencia de C3-A/A.1: 1555/1555 normal, 1155/1155 PostgreSQL 17.11, tres reconocimientos RDD. Candidato técnico `9dd9886` y cierre pasivo `c218a1e`; los avisos R3-001/R4-002 no reabren revisión. Engram #1694, #1696, #1698, #1706 y #1708.
- D8/D9 cierran #1708. Ruta secuencial: T1 y T2 comparten contrato, paquete y pruebas; análisis delegado al `odd-explorer` y verificación independiente por riesgo. Sin escritores paralelos.
- C3-C debe advertir al ADMIN antes de escribir que el detalle solo puede referirse a la propia solicitud y no puede mencionar otras familias, coincidencias, vínculos ni datos reservados. No prellenarlo con datos administrativos ni errores internos. La validación de forma y longitud no puede certificar neutralidad semántica.

### L3 — lectura ADMIN implementada (T1)
- RED en PostgreSQL 17.11: bandeja y detalle devolvieron 404 en vez de 200; con bandera apagada las rutas no existían (404 en vez de 503). ADMIN con MFA pendiente y FAMILIA, denegados por la cadena vigente.
- GREEN: PostgreSQL 18/18, OpenAPI e inventarios 15/15. El verificador independiente `gpt-6.2-sol`, `medium` repitió los focales con los mismos resultados; cotejo de la copia OpenAPI completa realizado, bytes de producción y de pruebas PostgreSQL coincidentes. No se amplió el inventario exclusivo de rutas familiares.
- Se mantiene el 404 uniforme entre escuelas y ausencia de coincidencias en API familiar. Bandeja sin datos declarados del deportista; incluye referencia/ID familiar solo para ADMIN. El detalle usa coincidencia exacta de su escuela sin efecto de escritura. Riesgo 2. Falta revisión RDD con consentimiento del candidato y falta T2–T3; no se ejecuta la integral hasta el candidato final.

### L4 — T1 reconocida e inicio de T2
- Cuatro lentes RDD aprobaron `db627c9`; linaje `review-240127cf4dac9152`, reconocimiento exacto `authority=burned`, revisión `sha256:7d100e4f3746bb44150af4c32ccd1081d862610601616ebcfaf3639632a16083`. R2-001 y R3-001 informativos; no reabren la revisión.
- T2 en línea: bloquear familia antes de solicitud para compartir el orden de C3-A y no cruzar un FK de vínculo con una corrección familiar; luego, usar el bloqueo de deportista y el mismo servicio de vinculación para aplicar D6. V23.3 aditiva y función privilegiada de alcance acotado; V23, V23.1 y V23.2 permanecen intactas.

### L5 — resolución ADMIN implementada (T2), integrales acreditadas
- RED en PostgreSQL real: resolución 404 en vez de 200 y 400 en los casos de creación y validación de motivo. GREEN PostgreSQL 38/38 más sonda independiente reteniendo el deportista 1/1; OpenAPI e inventarios/migraciones 30/30. En la primera integral normal faltaba incorporar únicamente el POST C3-B en dos inventarios cerrados; guard corregido y verificado 12/12, sin ampliar permisos.
- Candidato definitivo: normal 1556/1556 y PostgreSQL 17.11 1170/1170, sin fallas, errores u omisiones. Verificación independiente `gpt-6.2-sol` `medium`. Manifiesto `sha256:db7d43f3c2b648accb225a1aa79f9b4c2dd7515a9775d46f2fdf1817f5ddb234`; después de ese snapshot solo se agregó este registro ODD.
- Incluye sonda durable de FK: una vinculación ordinaria sostiene al deportista, C3-B espera y el INSERT ordinario atraviesa KEY SHARE de familia; al liberar, C3-B conserva ese vínculo sin alterar la autorización. También se acreditaron las carreras dobles, edición/cancelación, unicidad DNI entre familias, permisos mínimos V23.3, atomicidad de auditoría y vínculo, y replay protegido sin detalle.
- Un solo candidato T2 para efectos, persistencia, seguridad, pruebas y contrato: la unidad excede la guía de 400 líneas; separarlos dejaría una resolución incompleta. RDD T2 queda pendiente de consentimiento específico. T3 no se cierra antes del reconocimiento o la resolución nativa.

### L6 — R1-001: implementación autorizada, bloqueada por presupuesto RDD
- RDD de `8eabbea`, linaje `review-39c5f9e5de6e8ced`: cuatro lentes capturados; corrección requerida por `R1-001`, sin aprobación ni reconocimiento (Engram #1717). El estado nativo aún pide un plan de hasta 200 líneas; no se capturó.
- El usuario aprobó #1719 y fijó el backend autenticado como frontera de confianza: PostgreSQL acredita conexión y privilegios, no la identidad humana. Rol dedicado, sin herencia, membresía ni fallback desde runtime común y sin prueba criptográfica por petición. Una sola conexión/tx JPA y JDBC; auditoría de resolución única obligatoria en BD. D1–D9 sin cambios.
- Estimación independiente `odd-explorer` (`gpt-6-luna`, `medium`): 250–400 líneas de autoría, no un diff medido. Impacto: configuración/selección de datasource antes de la transacción, migración aditiva y grants mínimos, auditoría que revierte integralmente y cobertura PostgreSQL real de privilegios, identidad de conexión, rollback y configuración ausente/incorrecta. Auditar sin separar privilegios no alcanza.
- Ruta propuesta: conservar la autoridad pendiente y el historial; con autorización exacta de mantenedor, usar solo la liberación auditada soportada por el proveedor. No tratarla como aprobación. Si se libera, revisar la resolución completa y su corrección como un solo candidato desde el último límite reconocido (`db627c9`), con nuevo consentimiento, regresión integral y referencia a R1-001. No dividir artificialmente ni desactivar RDD.
- Sin código, migraciones, roles reales, pruebas ni cambios nativos en este turno. Solo esta nota ODD, sin commit; bandera apagada, no publicar ni iniciar C3-C.

### L7 — liberación auditada e inicio de R1-001
- El usuario, como mantenedor, autorizó específicamente liberar `review-39c5f9e5de6e8ced`; no aprobó `8eabbea` ni R1-001. Último límite reconocido `db627c9`, árbol `e1a62c7369a30a6a01058520446c9932c5bf2f16`, recibo de cuatro lentes y autoridad consumida.
- Gentle AI 5.1.0: autoridad `correction_required`, revisión `sha256:40e24d9d8494c358d4d890e542a004576d25421b58832ff241b63621467b2c4f`, techo 200. Liberación por `operator_disposition`, registro `gentle-ai.review-reclaim-record/v1` en estado `committed`. Cuarentena oficial `review-39c5f9e5de6e8ced-2646041457`, cuatro capturas y hallazgos conservados; huellas del registro y estado: `96442ee6d07358e1d26cc838e49b2fd618b5ade6af06e73b5066860e1a6649c0` y `711b63521d827a010d219f4f108c5d72abbed20be9861752e0bf19690122786d`. RDD sigue activo. R1-001 abierto.
- Se inicia T2.1 con pruebas primero; se conserva `8eabbea`. No se concede acceso por rol compartido, no se cambia infraestructura real, no se reescriben migraciones históricas ni se habilita la bandera. No hay publicación.

### L8 — corrección técnica de R1-001 y verificación
- RED real: la prueba de migración esperaba denegación `42501` y el rol común resolvía. V23.4 aditiva y script de concesiones actualizado aíslan el login ADMIN; el control de rol excluye membresías y propietarios (PostgreSQL 17: `pg_shdepend`, dependencia de tipo `o`). El trigger impide un estado resuelto con otro login aun ante permisos directos erróneos y escribe un único evento atómico sin texto libre ni datos declarados.
- Spring selecciona el pool dedicado antes de solicitar la transacción; JPA y JdbcClient usan el mismo datasource y la prueba comprueba rol, PID y transacción. Se preserva el decorador de fuente de datos y la configuración Hikari de conexión común. El camino queda cerrado si falta la clave, es incorrecta, faltan las concesiones de resolución o la identidad no es de privilegio mínimo; ningún intento con el rol común.
- GREEN focal: PostgreSQL 55/55 y OpenAPI, documentación e inventarios 36/36. Ambas integrales verificadas independientemente en el mismo snapshot: normal 1556/1556, PostgreSQL 17.11 1174/1174, sin fallas, errores ni omitidas. Manifiesto `sha256:8e098c44737534175de38d2e3606ef263a2633eee703aa49ae442a6756cc8733`. Solo documentación de evidencia/despliegue se ajustó después del snapshot.
- Falta nueva revisión íntegra desde `db627c9`; `8eabbea` y sus hallazgos en cuarentena no cuentan como aprobados. No reconocer R1-001 hasta una aprobación válida. Mantener la bandera apagada; antes de producción, validar el pooler y la identidad de sesión con la credencial dedicada, rotación y rollback sin restaurar el acceso anterior. Sin Supabase, publicación ni C3-C.

### L9 — revisión íntegra y corrección acotada R3-001/R4-001
- Con `granted` específico para `7786894` desde `db627c9`, el linaje `review-7fb526a3b73d2fd9` admitió cuatro lentes y abrió un plan de hasta 200 líneas solo para `R3-001` y `R4-001`. No hubo aprobación ni nuevo hallazgo R1-001; el original se mantiene abierto hasta la aprobación y el reconocimiento del candidato corregido.
- En PostgreSQL real se retira de forma aislada el SELECT sobre `familia_deportista` o `solicitud_deportista`, sin retirar EXECUTE. La respuesta de resolución debe ser 503 `CONEXION_RESOLUCION_NO_DISPONIBLE`, sin cambios de solicitud, deportista, vínculo ni auditoría. No cambia ninguna concesión operativa, regla de negocio ni frontera de autorización.

### L10 — corrección de respuesta y candidato técnico final
- Prueba primero: el intento inicial no alcanzó PostgreSQL porque faltaba el socket local de Docker Desktop; se inició el motor y se verificó PostgreSQL 17.11. Dos casos RED válidos, cada uno con SQLSTATE `42501`: 503 esperado, 500 observado.
- El flujo dedicado traduce a 503 solo la denegación SQL de privilegios antes del manejador genérico, sin cambiar permisos ni efectuar un segundo intento. Los demás errores conservan el manejo anterior; la excepción cancela la misma transacción.
- GREEN focal del autor: 57/57 PostgreSQL 17.11, sin fallas, errores ni omisiones. Las dos pruebas comprueban respuesta, estado y versión intactos, detalle preservado, ausencia de alta/vínculo y de auditoría de resolución.
- Commit técnico `dcd5b5bff67546ddde0e10c93ecdfc955d842192`, árbol `c75cfa1d517d68e70739c3f57a93fee6e4a8f44a`: 48 líneas en dos archivos (45 altas y 3 bajas). `7786894` y `8eabbea` permanecen intactos. Faltan integrales independientes, validación dirigida y reconocimiento.

### L11 — verificación independiente y cierre local reconocido
- `odd-verify` (`gpt-6.2-sol`, `medium`), instantánea exacta `dcd5b5bff67546ddde0e10c93ecdfc955d842192`: Maven `-o verify` normal 1556/1556; `-o -Pdb-tests verify` sobre PostgreSQL 17.11, 1176/1176; ambas salida 0, sin fallas, errores ni omisiones. XML y resumen Maven coinciden. Manifiesto de las copias: `sha256:7340c8f5c371a6536166d21346e59aeeb4f14efb97f0ab8b93c00627c29ac48e`. Los primeros intentos en sandbox fallaron al adjuntar Mockito y al abrir el socket Docker, respectivamente; reejecución con permiso local resolvió ambas restricciones sin cambios al repositorio.
- Verificación independiente S1–S8: controles ADMIN/MFA/CSRF/escuela, D6/D8/D9, privacidad familiar, carrera de resolución y de alta, corrección/cancelación concurriendo, idempotencia, permisos efectivos y falta de acceso desde el rol común (incluyendo vías directas y cambio de rol). Misma identidad de conexión, PID y transacción para JPA/JDBC; un evento de resolución, retiro de detalle en aprobación, rollback integral ante fallo de auditoría. Los dos nuevos casos comprueban 503 sin efectos. No se repitieron las suites de la base.
- Revisión íntegra desde `db627c9`: 26 archivos y 1290 líneas modificadas (suma de altas y bajas) (1267 altas, 23 bajas). La diferencia acumulada desde `8eabbea` es de 603 líneas en 15 archivos; el plan posterior sobre `7786894` cambió solo 48 líneas en dos archivos. Los cuatro lentes del linaje `review-7fb526a3b73d2fd9` revisaron `7786894`; la validación dirigida aprobó `dcd5b5b` para los hallazgos R3-001 y R4-001.
- Recibo `gentle-ai.review-acknowledged/v1`: `action=acknowledged`, `authority=burned`, revisión consumida `sha256:87547d3749b94d5ada71ae58592f1f971ec38eb97b3995a8a3f686e168e0ffe4`, objetivo reconocido `sha256:688e4c31141ec8a4b5b8a4896d4ae9e2655adb373268161ef84b597e6b97ea3a`. Cierra R1-001 del linaje original `review-39c5f9e5de6e8ced` (acceso del rol común); ese linaje y `8eabbea` jamás se aprobaron.
- Avisos no bloqueantes del nuevo linaje: su propio R1-001 informa que el INSERT acotado por columnas para auditorías de alta/vinculación no restringe los valores de acción/recurso, sin evidencia de una ruta HTTP que lo use para eludir la resolución; R2-001 pide precisar qué permisos se verifican al abrir la transacción y cuáles se detectan al operar. Son seguimientos separados, no reabren el recibo ni amplían C3-B.
- Producción: bandera deshabilitada; validar identidad del login con el pooler real, credenciales seguras y rotación, orden de despliegue y rollback sin restaurar permisos al rol común. Se mantienen restricciones C0–C2 y decisiones D1–D9, incluida retención de datos personales y validación del club de los parámetros iniciales. No se modificó Supabase ni se publicó; C3-C no iniciado.
