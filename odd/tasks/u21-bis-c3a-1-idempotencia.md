# U21-BIS · C3-A.1 — Protección y límite físico de claves
Rama `feat/u21-bis-c3-solicitudes`, base de esta corrección `722000d`. Entrega local, RDD por candidato; Maven offline y PostgreSQL real. Sin C3-B o C3-C.

## Specs
- S1 · D7/D7.1: «Límite persistente configurable de 100 claves protegidas por escuela y familia.» «Una clave vigente conserva la protección idempotente durante el horizonte configurado, incluso cuando se haya alcanzado el límite de claves.» «Una huella diferente para una clave vigente devuelve 409.» «Los reenvíos no extienden el vencimiento.» «Una clave nueva que exceda el límite debe recibir un 429 controlado.»
- S2 · D7.1: «Una clave vencida se trata como un envío nuevo.» «Si el DNI enviado tiene una solicitud propia abierta, devuelve 200 con su ID y estado vigente, sin modificarla.» «Si la solicitud anterior terminó o fue corregida a otro DNI, se permite crear una nueva solicitud con respuesta 201, siempre que se cumplan las autorizaciones, validaciones y cuotas vigentes.» «Acepto expresamente que un reintento vencido pueda generar una nueva solicitud.» «No conservar registros adicionales de UUID vencidos únicamente para distinguirlos de claves nunca utilizadas.»
- S3 · D7.2: «Los 30 días de las claves preexistentes se cuentan desde su creación original, sin reiniciar el plazo al migrar.» «Utilizá V23.2 como migración aditiva, previa confirmación de su disponibilidad.» «Calculá y verificá el vencimiento mediante una referencia temporal confiable del servidor.» «Ejecutá la limpieza acotada de claves vencidas bajo el bloqueo transaccional de la escuela y familia correspondiente.» «Comprobá el cupo físico antes de insertar una clave nueva.» «Mantené los parámetros iniciales configurables de 100 claves y 30 días.»
- S4 · D7.2: «No elimines claves protegidas para liberar capacidad.» «Si existen registros preexistentes por encima del límite, o se reduce el límite configurado, preservá las claves vigentes y rechazá nuevas inserciones hasta recuperar capacidad.» «No introduzcas tareas periódicas ni infraestructura adicional de mantenimiento.» «La limpieza no debe eliminar solicitudes, datos personales declarados ni auditorías.»
- S5 · D7 y D1–D4 vigentes: «No modificar solicitudes ni consumir cuota adicional mediante reenvíos.» «No introducir filtraciones entre familias o escuelas.» «No registrar valores personales innecesarios.» «Concurrencia entre limpieza, inserción y reenvío.» «Comportamiento en el instante exacto del vencimiento.» «Ausencia de consultas a deportistas durante el envío familiar.» Rollback, cuota, bandera y compatibilidad del contrato.
- S6 · «Registrá como requisito para C3-C que el frontend no debe reenviar automáticamente operaciones fuera del horizonte de protección idempotente. No implementes frontend todavía.» «Ejecutá las suites completas de backend normal y PostgreSQL sobre el candidato final.» Verificación independiente, consentimiento y reconocimiento RDD.

## Tasks
- [x] T1 · S1–S5 · inline · V23.2 aditiva, protección, limpieza, límite y pruebas (`cf3b5aa`); corrección de fecha y rollback (`9dd9886`). Riesgo 1, 2, 4; evidencia en L2–L6.
- [x] T2 · S6 · inline y verificador independiente · suites completas (L6), aprobación dirigida y reconocimiento RDD (L7). Sin autorización de publicación.

## Log
### L1 — autorización

```text
Apruebo expresamente la semántica propuesta para las claves idempotentes vencidas y el tratamiento de las claves preexistentes.

## D7.1 — Semántica de vencimiento

- Una clave vigente conserva la protección idempotente durante el horizonte configurado, incluso cuando se haya alcanzado el límite de claves.
- Una huella diferente para una clave vigente devuelve 409.
- Los reenvíos no extienden el vencimiento.
- Una clave vencida se trata como un envío nuevo.
- Si el DNI enviado tiene una solicitud propia abierta, devuelve 200 con su ID y estado vigente, sin modificarla.
- Si la solicitud anterior terminó o fue corregida a otro DNI, se permite crear una nueva solicitud con respuesta 201, siempre que se cumplan las autorizaciones, validaciones y cuotas vigentes.
- Acepto expresamente que un reintento vencido pueda generar una nueva solicitud.
- No conservar registros adicionales de UUID vencidos únicamente para distinguirlos de claves nunca utilizadas.

Registrá como requisito para C3-C que el frontend no debe reenviar automáticamente operaciones fuera del horizonte de protección idempotente. No implementes frontend todavía.

## D7.2 — Persistencia y limpieza

- Los 30 días de las claves preexistentes se cuentan desde su creación original, sin reiniciar el plazo al migrar.
- Utilizá V23.2 como migración aditiva, previa confirmación de su disponibilidad.
- Calculá y verificá el vencimiento mediante una referencia temporal confiable del servidor.
- Ejecutá la limpieza acotada de claves vencidas bajo el bloqueo transaccional de la escuela y familia correspondiente.
- Comprobá el cupo físico antes de insertar una clave nueva.
- Mantené los parámetros iniciales configurables de 100 claves y 30 días.
- No elimines claves protegidas para liberar capacidad.
- Si existen registros preexistentes por encima del límite, o se reduce el límite configurado, preservá las claves vigentes y rechazá nuevas inserciones hasta recuperar capacidad.
- No introduzcas tareas periódicas ni infraestructura adicional de mantenimiento.
- La limpieza no debe eliminar solicitudes, datos personales declarados ni auditorías.

## Autorización

Autorizo implementar exclusivamente C3-A.1 conforme a D7, D7.1 y D7.2.

Aplicá ODD con pruebas primero, verificación independiente y las asignaciones exactas de modelos definidas en AGENTS.md.

Además de las pruebas previamente requeridas, verificá:

- Migración de claves preexistentes vigentes y vencidas.
- Familias que superen el límite antes de migrar.
- Reducción posterior del límite configurable.
- Comportamiento en el instante exacto del vencimiento.
- Concurrencia entre limpieza, inserción y reenvío.
- Reintentos vencidos de solicitudes abiertas, corregidas y terminales.
- Ausencia de acumulación de nuevas filas por encima del límite.
- Preservación de las respuestas protegidas.
- Aislamiento entre escuelas y familias.
- Ausencia de consultas a deportistas durante el envío familiar.

Ejecutá las suites completas de backend normal y PostgreSQL sobre el candidato final.

Aplicá el flujo RDD vigente con consentimiento específico y reconocimiento correspondiente.

Registrá las decisiones en ODD y Engram.

No reescribas los commits aprobados, no modifiques migraciones históricas, Supabase ni los otros worktrees.

No hagas push, PR ni merge.

No inicies C3-B, C3-C, C4, C5 ni U22.

Al finalizar, informá los commits, resultados de pruebas, revisiones, contrato definitivo y riesgos residuales.

Respondé íntegramente en español.
```

### L2 — evidencia funcional focal
- Flyway 12.4.0: V23.2 confirmada disponible entre V23.1 y V24. La integral acreditada de C3-A en `722000d` se mantiene en 1147/1147; no se atribuye una causa a los rechazos anteriores.
- RED PostgreSQL real: el escenario de límite devolvió 200 cuando se esperaba 429; Flyway no pudo encontrar 23.2 en la prueba con registros preexistentes.
- GREEN PostgreSQL 17.11: 22/22 (migración, concesiones y frontera temporal, API, concurrencia, rollback, privacidad y bandera). Focal normal de rutas, migraciones estáticas y OpenAPI: 23/23.
- T2 en verificación independiente: revisar privilegios, persistencia y carrera, y ejecutar ambas suites integrales sobre el candidato exacto. RDD se inicia solo después de congelar el candidato y no hereda consentimientos.

### L3 — verificación independiente y regresión
- `odd-verify` (`gpt-6.2-sol`, `medium`) verificó S1–S6 en su alcance: normal 1555/1555 y PostgreSQL 17.11 1153/1153, sin fallas, errores ni omitidas, sobre la primera copia de la fuente final. El intento normal en sandbox se detuvo al auto-adjuntar Mockito; fuera del sandbox pasó con los mismos archivos.
- Sonda adicional: una clave vence después de observar el envío bloqueado realmente en PostgreSQL; una vez liberado, el envío devuelve 200 con el ID y versión previos y sin `Location`, no modifica la otra familia y no genera nueva auditoría. PostgreSQL: 1/1; el primer intento no llegó a las aserciones por `Could not connect to Ryuk`; el reintento serial con loopback IPv4 pasó, sin demostrar la causa del rechazo. Se incorpora la sonda como regresión y se validará el candidato final con ella.
- Riesgo de despliegue: mantener la bandera apagada durante V23.2 → concesiones → reemplazo de todos los escritores. El escritor anterior omite `vence_en`.

### L4 — candidato local listo para RDD
- Con la sonda de L3 en la suite, ejecutadas ambas integrales sobre la misma copia exacta de la implementación y las pruebas: backend normal 1555/1555 y PostgreSQL 17.11 1154/1154, sin fallas, errores ni omitidas (V5 11/11; C3-A.1 23/23). Manifiesto de la copia `sha256:d05e1e72130d9454e5baa96548270cf5ed4d973d8dddd0558f52cdc794ff0fef`. El readback del orquestador cotejó las huellas del overlay y repitió la sonda: 1/1.
- Revisión pendiente del commit que contiene este registro; base de la revisión `722000d`. No se reutiliza consentimiento de C3-A, no hay autorización de publicación ni para iniciar C3-B/C.
- No hay eliminación automática de datos declarados: antes de producción validar límite y horizonte de claves, confirmar el límite de solicitudes abiertas y resolver la política de retención. El requisito de no reenviar automáticamente claves vencidas queda pendiente de C3-C.

### L5 — corrección acotada autorizada
- El usuario respondió «autorizo» a una corrección en un commit nuevo, sin tocar V23 ni V23.1. Cuatro lentes RDD admitidos para `cf3b5aa`, sin aprobar ni reconocer. Linaje `review-ad8a176d7a2096df`, hallazgos R1-001 y R4-001; límite nativo de 200 líneas.
- R1-001: el valor por defecto del escritor anterior usa su misma referencia de creación más 720 horas. Puede recuperarse el binario, pero la bandera queda apagada porque el escritor anterior no implementa D7.
- R4-001: una función de alcance acotado captura el reloj PostgreSQL una sola vez después del bloqueo y usa ese instante para leer el replay, depurar y fechar la nueva clave. No admite un corte externo ni depura al reproducir una clave protegida.

### L6 — pruebas de la corrección
- RED en PostgreSQL real: el INSERT legado falló por NOT NULL y la preparación de replay/limpieza con un único instante no existía. GREEN: migración, permisos, API y bandera 24/24. La sonda del reloj simula un instante un microsegundo anterior, el vencimiento exacto y un retroceso; comprueba que no se realiza la tercera lectura.
- Verificación independiente (`gpt-6.2-sol`, `medium`): backend normal 1555/1555 y PostgreSQL 17.11 1155/1155 (V5 11/11, C3-A.1 24/24), ninguna falla, error ni omisión; manifiesto `sha256:62fffc344ee501f76fbff1a7958a3366a24f1db84bf642fafbed2a60fa4ed451`. V23 y V23.1 sin cambios respecto de `cf3b5aa`.
- RDD: reanudar el linaje existente con la continuación del proveedor; no dar por aprobada la corrección hasta el reconocimiento nativo.

### L7 — cierre local de C3-A.1
- Candidato de fuente `9dd9886`; el linaje `review-ad8a176d7a2096df` admitió cuatro lentes en la revisión original, dos correcciones acotadas del plan y una validación dirigida. Candidato corregido `sha256:c0146e6ad6286ef26105d35abb5410aa623ce47a0376635ae738df249018c9a9`, aprobado y reconocido (`gentle-ai.review-acknowledged/v1`, autoridad consumida, revisión `sha256:a1bf7ab0e3cad64eb22bae827c82f22a5e4235194db9ae7edcbea093f5c61cc9`). R3-001 y R4-002 son avisos informativos que no reabren la revisión.
- Mantener la bandera apagada durante el despliegue y si se revierte al binario anterior. Validar cupo y horizonte antes de producción y no confundir esta limpieza con la retención de datos personales. C3-C conserva la prohibición de reenvío automático fuera del horizonte.
- C3-A.1 cerrada localmente. C3-B y C3-C no se iniciaron; no se autorizaron publicación ni despliegue.
