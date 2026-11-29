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

## Tasks
- [x] T1 · S1/S6/S7 · en línea; lectura ADMIN paginada/detalle/coincidencias, OpenAPI y controles de privacidad. Riesgo 2 (lectura administrativa con datos declarados). `db627c9`; RDD reconocida (L4).
- [x] T2 · S2–S7 · en línea; resolución por estado y versión, dominio de vínculos existente, persistencia y permisos aditivos, retiro de datos y auditoría. Riesgo 1, 2, 4 (persistencia, alcance, efectos concurrentes). Commit que contiene L5; RDD pendiente.
- [ ] T3 · S7 · verificación independiente y cierre; contratos, concurrencia PostgreSQL real y suites completas del candidato final; RDD por unidad. No publicación.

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
