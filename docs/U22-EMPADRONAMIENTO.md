# U22 — Empadronamiento federativo

Diseño aprobado el 2026-12-10 (U22-0) y actualizado ese mismo día con las **reglas definitivas** del responsable del proyecto, que
prevalecen sobre la primera versión. Reúne el alcance de la Fase 5 del [roadmap](ROADMAP.md), RF-06, RF-12, RF-14, D4 y F11. La
referencia funcional es el formulario `AG_Padron_2026` relevado en el [spike de la Fase 2](../odd/tasks/automatizacion-federacion-spike.md)
(secciones 3 y 5). Bitácora: [`odd/tasks/u22-empadronamiento.md`](../odd/tasks/u22-empadronamiento.md).

No se inventan requisitos federativos: lo que no está confirmado figura en la sección 11 como pendiente.

## 1. Temporadas y requisitos

- Los formularios y requisitos federativos de **2027 son los mismos que los de 2026**; cambian los aranceles (sección 8).
- Los requisitos se configuran **por temporada**, igual que la vigencia del apto (`ReglaVigenciaApto`): una temporada sin regla
  confirmada usa la última conocida de forma provisional y lo informa con un aviso.
- Los identificadores `entry.*` del formulario no forman parte de la lógica de negocio; viven solo en el adaptador de automatización
  (sección 9).

## 2. Alcance: quién se empadrona

| Concepto | Qué es | Dónde vive |
|---|---|---|
| **Padrón interno** | Los deportistas que el club tiene en una temporada, compitan o no | `deportista_temporada` (existente, Fase 1) |
| **Empadronamiento federativo** | El trámite ante la Asociación Gaucha de un deportista **que compite**, por temporada | `empadronamiento` + `empadronamiento_historial` |
| **Licencia** | La licencia competitiva que define el entrenador y registra ADMIN | `licencia` + `licencia_historial` (U22-3) |

- **Solo se empadronan los deportistas que compiten.** Los recreativos están en el padrón interno pero no participan del circuito de
  empadronamiento.
- El alcance comprende **exclusivamente deportistas**: no incluye entrenadores, técnicos, jueces ni delegados (opciones de `FUNCION`
  del formulario distintas de «Atleta»).
- Un deportista **compite** en una temporada cuando tiene una licencia Federativa o Nacional vigente registrada para ella (U22-3).

## 3. Estados y transiciones

Solo **ADMIN** ejecuta transiciones federativas (O5 aprobada, opción A). FAMILIA solo consulta (sección 7). Cada entidad conserva su
propio historial por temporada (O4 aprobada, opción A).

### 3.1 Empadronamiento (implementado en U22-1)

```text
(sin trámite) --abrir--> PENDIENTE
PENDIENTE --marcar listo [checklist completo]--> LISTO_PARA_PRESENTAR
LISTO_PARA_PRESENTAR --volver a pendiente--> PENDIENTE
LISTO_PARA_PRESENTAR --registrar presentación [checklist completo]--> PRESENTADO
PRESENTADO --registrar confirmación federativa--> EMPADRONADO
PRESENTADO --registrar observación federativa [motivo obligatorio]--> OBSERVADO
OBSERVADO --retomar--> PENDIENTE
```

- **Presentado no es empadronado.** `PRESENTADO` registra el envío (manual o automatizado); `EMPADRONADO` registra la confirmación
  federativa. Son hechos distintos con fecha y actor propios.
- `EMPADRONADO` es **terminal** en su temporada: ningún recálculo ni cambio posterior lo borra ni lo revierte.
- Abrir un trámite exige deportista activo de la escuela con fila en el padrón interno de esa temporada. U22-3 agrega la condición de
  licencia competitiva vigente (`409 LICENCIA_COMPETITIVA_REQUERIDA`), así ningún recreativo entra al circuito.
- **No se presenta un trámite sin el pago completo confirmado** de su licencia vigente: el checklist lo exige (sección 4), y tanto
  marcar listo como registrar la presentación lo vuelven a evaluar.
- Toda transición guarda en el historial: estado anterior, estado nuevo, usuario, fecha y hora, y observación (opcional salvo en
  `OBSERVADO`). La auditoría general registra la operación pero no reemplaza el historial (D4).

### 3.2 Licencia (implementado en U22-3)

- **Tipos operativos:** solo **Federativa** y **Nacional**. `REGIONAL` y `PROMOCIONAL` (V1) se conservan en la base únicamente por
  compatibilidad: no se ofrecen y V32 rechaza altas de esos tipos. «Solo Seguro» no se agrega.
- El entrenador determina la licencia y **ADMIN la registra**. Estados (solo ADMIN, con historial propio `licencia_historial`):
  `PENDIENTE` → `SOLICITADA` → `APROBADA`, y `SOLICITADA` ↔ `OBSERVADA` (motivo obligatorio). `VENCIDA` existe en V1 y ninguna
  transición la alcanza: no hay regla aprobada sobre el vencimiento de una licencia.
- **Una sola licencia vigente** por deportista y temporada (`situacion = VIGENTE`), garantizada por un índice único parcial y por el
  servicio, que bloquea las filas y usa CAS por versión.
- **Licencia competitiva vigente:** la Federativa o Nacional vigente registrada por ADMIN. No exige aprobación federativa ni pago, así
  no hay dependencia circular: la licencia habilita **abrir** el trámite (409 `LICENCIA_COMPETITIVA_REQUERIDA` sin ella, también en
  la base) y el pago completo se exige para **presentarlo** (checklist, U22-2).
- **Cambio de Federativa a Nacional durante la temporada:** es la única transición de tipo aprobada. La Nacional nace
  `PENDIENTE_REEMPLAZO` y la Federativa **sigue vigente**. El cambio se hace efectivo solo con la Nacional `APROBADA` y su **pago
  completo** registrado (U22-7a; V34 lo exige también en la base); entonces, en una transacción, la Federativa pasa a
  `REEMPLAZADA` y se conserva con sus pagos y su historial, y la Nacional pasa a `VIGENTE`. Un trigger diferido impide confirmar un
  reemplazo sin vigente. La nueva exige su **importe completo**, no la diferencia (U22-7a).
- **Cancelación del cambio (U22-3b):** solo ADMIN, solo una solicitud pendiente (estado `PENDIENTE`, no presentada a la federación)
  y sin pago confirmado, con motivo obligatorio y confirmación explícita. La solicitud queda `CANCELADA` y se conserva con su
  historial; la Federativa sigue vigente y el cambio puede volver a pedirse. Sin devoluciones ni cancelación de licencias aprobadas.
  V34 (U22-7a) impide además en la base cancelar una solicitud con pago registrado.

### 3.3 Apto físico (presentación, U22-4)

El apto se carga y se revisa como en U21. U22-4 usa la tabla `apto_fisico` de V1 solo para la **presentación** ante el formulario
`AG_AptosFisicos2026`, que exige que el atleta ya esté empadronado (spike, 3.5).

Implementado en U22-4 (V38, `TEMPORADAS.md` §10.2):

```text
(sin presentación) --abrir [activo, EMPADRONADO, apto CUMPLIDO]--> PENDIENTE
PENDIENTE --marcar listo [revalida; fija documento y foto del apto]--> LISTO_PARA_PRESENTAR
LISTO_PARA_PRESENTAR --volver a pendiente--> PENDIENTE
LISTO_PARA_PRESENTAR --registrar presentación [revalida; mismo documento]--> PRESENTADO (terminal)
```

- **Aprobación médica ≠ presentación federativa:** la primera es el documento `APTO_FISICO` revisado por ADMIN (U21); la segunda,
  esta entidad. Los estados médicos de V1 en `apto_fisico` dejan de admitirse.
- Una presentación registrada se conserva con su documento y la foto de sus datos aunque el apto venza o se reemplace después.
- Sin automatización del formulario (U22-8) ni pantallas (U22-5).

## 4. Checklist federativo (RF-12, U22-2)

Se calcula en cada lectura, por deportista y temporada, con la regla de esa temporada. Amplía el checklist parcial de U20 sin romper
su contrato.

| Requisito | Regla |
|---|---|
| Datos personales (RF-06) | Apellidos, nombres, DNI, CUIL, fecha de nacimiento, nacionalidad, domicilio, localidad, partido, código postal y teléfono |
| DNI del deportista | Frente y dorso vigentes y `APROBADO` |
| Apto físico | Vigente y `CUMPLIDO` para la temporada, **antes del empadronamiento** |
| Licencia | Federativa o Nacional vigente, registrada por ADMIN |
| Pago de la licencia | **Pago completo confirmado** de la licencia vigente |
| Solicitud de licencia | Obligatoria para Federativa y Nacional, conforme al formulario |
| Certificado WADA | Ver abajo |
| Responsables (menores) | Sección 5 |
| Correo federativo | Sección 6 |

- **WADA:** aplica a deportistas competitivos (Federativa o Nacional, sin distinción) mayores de 16 años **durante la temporada**: se exige a quien tenga 17 años o más en algún momento de la
  temporada, es decir, también a quien los cumple durante ella. No se agrega ninguna regla sobre el momento exacto en que pasa a ser
  exigible. Se guarda la **fecha de emisión** y se respeta la **vigencia real** del certificado (su fecha de vencimiento): vencido, no
  cumple y debe renovarse. No se asume una duración fija ni una renovación anual.
- **Reutilización:** los datos y documentos de temporadas anteriores se reutilizan mientras sigan siendo válidos (por ejemplo, el DNI
  vigente aprobado o un WADA no vencido). El apto es anual.
- **Matrícula del médico:** se conserva tal como se cargó. Si no es solo numérica, el checklist y la vista de presentación avisan a ADMIN
  (el formulario la valida como número); no se normaliza ni se reescribe.
- **Recálculo:** el checklist se recalcula ante cualquier cambio relevante (datos, documentos, apto, licencia, pago, responsables). No
  escribe estados por sí mismo: un `LISTO_PARA_PRESENTAR` cuyo checklist dejó de estar completo se informa como desactualizado y la
  presentación vuelve a exigir el checklist completo. Los estados confirmados (`PRESENTADO`, `EMPADRONADO`) y su historial nunca se borran.

- **Implementación (U22-2):** `ChecklistFederativoService` es el puerto de U22-1 y la lectura ADMIN
  (`TEMPORADAS.md` §10.1). La solicitud de licencia y el WADA se revisan como el DNI (aprobar u observar); al aprobar un WADA, ADMIN
  registra su fecha de emisión y de vencimiento (`DOCUMENTOS.md`). La excepción de progenitor único no cambia el checklist (alcanza un
  responsable verificado): solo afecta cómo se completa el formulario externo (U22-8). La solicitud de licencia, como el DNI, no es
  por temporada: se reutiliza mientras siga vigente.
- **Decisiones posteriores (2026-12-10):** la vigencia del apto de **2027 queda confirmada**, idéntica a 2026 (ajuste focalizado de
  `ReglaVigenciaApto`; las temporadas posteriores siguen provisionales y el checklist lo avisa con `REGLA_VIGENCIA_APTO_PROVISIONAL`).
  `OTRO_RESPONSABLE` **no satisface por sí solo** el requisito de menores (`OTRO_RESPONSABLE_NO_ALCANZA`). Se exige **deportista
  activo** (`DEPORTISTA_ACTIVO`) además de la licencia competitiva vigente, y el `estado_deportivo` **no** agrega restricciones sin una
  regla aprobada. El correo federativo es el **institucional configurable** (sección 6, `CORREO_FEDERATIVO`). La regla del WADA
  implementada (17 años cumplidos al 31/12 de la temporada y vigencia real del certificado) queda **aprobada**.

## 5. Responsables de menores

- Un deportista es menor «hasta los 17 años», como dice la sección «Menores de Edad» del formulario.
- Requisito: **al menos un responsable confirmado y `VERIFICADO`**. «Confirmado» es una vigencia abierta de `tutor_deportista`
  confirmada por ADMIN (U21-bis/C4); «verificado» es exclusivamente `tutor.verificacion = VERIFICADO` (`SEGURIDAD.md`). La identidad
  verificada **no** acredita representación legal y un DNI aprobado no verifica la identidad.
- **Discrepancia del formulario — progenitor único:** el formulario exige madre y padre. Cuando hay un solo adulto responsable, el
  procedimiento actual del club repite los datos del adulto disponible en los campos obligatorios del formulario externo. Se modela como
  una **excepción explícita** que ADMIN registra en el trámite (con su observación e historial), sujeta a validación administrativa y a la
  aceptación federativa. **No** se generan identidades, adultos, vínculos ni responsabilidades ficticias en la base de datos: la
  repetición ocurre solo al completar el formulario externo.

## 6. Correo federativo

- El club usa un **correo institucional** para el formulario, separado del correo de autenticación familiar (`usuario.email`) y del
  contacto del tutor. Se configura con `FEDERACION_CORREO_INSTITUCIONAL` (`banfield.federacion.correo-institucional`), un valor
  para la escuela del despliegue; el valor real va en el entorno, no en el repositorio público. Sin configurar, el requisito
  `CORREO_FEDERATIVO` no se cumple. El valor no aparece en ninguna respuesta.
- **Discrepancia del formulario — correo compartido:** el formulario pide «uno por persona». Usar el correo institucional para todos se
  muestra como aviso (`CORREO_INSTITUCIONAL_COMPARTIDO`) en el checklist y la vista de presentación, y queda sujeto a la aceptación
  federativa.
- `deportista.email_federativo` (V1) se conserva sin cambios por compatibilidad; el formulario no lo usa.

### 6.1 Verificación previa a producción (obligatoria)

El correo es configuración del servidor por decisión aprobada (2026-12-23): no hay pantalla para cargarlo. Sin él, ningún
trámite completa el checklist, así que se comprueba **antes** de encender `EMPADRONAMIENTO_HABILITADO`:

1. El responsable del club confirma por escrito la casilla institucional, quién la administra y que la federación acepta
   repetirla en todos los deportistas (ver «correo compartido»).
2. Enviar un mensaje de prueba a la casilla y comprobar que llega y se puede responder. Un formato válido no prueba que exista.
3. Definir `FEDERACION_CORREO_INSTITUCIONAL` en las variables del entorno del backend. Nunca en el repositorio, en una captura ni
   en un registro.
4. Desplegar. Un formato inválido impide el arranque: el backend termina con
   `banfield.federacion.correo-institucional no es un correo válido`, sin mostrar el valor.
5. Como ADMIN, abrir el checklist de un deportista y comprobar que `CORREO_FEDERATIVO` ya no figura con
   `CORREO_INSTITUCIONAL_NO_CONFIGURADO` y muestra el aviso `CORREO_INSTITUCIONAL_COMPARTIDO`. El checklist nunca muestra el
   correo: que sea el correcto se comprueba en el paso siguiente.
6. En la preparación asistida del formulario (U22-8), sobre una copia de prueba, comprobar que el correo cargado es el confirmado
   en el paso 1.

Si la casilla cambia, se repiten todos los pasos. La configuración es una sola para todas las temporadas.

## 7. Portal familiar (U22-6)

La familia consulta, para sus deportistas con vínculo `ACTIVO`: el estado del trámite, los requisitos pendientes y su **situación de
pago** (licencia, importe y si está pagada). No ve información de otras familias (mismo alcance y `404` uniforme que la ficha), no ve
observaciones internas de ADMIN que no le correspondan y **no** ejecuta transiciones federativas, **no** carga comprobantes ni confirma
pagos.

- **Implementación (U22-6):** `GET /api/familia/deportistas/{deportistaId}/temporadas/{temporadaId}/empadronamiento`, solo lectura. El
  alcance es el de la familia (vínculo `ACTIVO`, familia activa, temporada **visible**, misma regla que `GET …/temporadas/{id}`) y toda
  causa de rechazo es el mismo `404 DEPORTISTA_TEMPORADA_NO_ENCONTRADA`. Con la bandera de empadronamiento apagada responde `200` con
  `habilitado: false` y ningún otro dato (después del `404` uniforme: un deportista ajeno nunca se distingue) y la pantalla no muestra la
  sección. Con la bandera encendida devuelve una **lista cerrada**: el estado del trámite (`SIN_INICIAR` cuando el club todavía no lo abrió,
  más los del club) con sus fechas de presentación y confirmación; el checklist federativo reducido a **código y estado** de cada
  requisito (`CUMPLIDO`, `FALTA`, `VENCIDO`, `OBSERVADO`, `EN_REVISION`, `NO_APLICA`); y las licencias de la temporada con `tipo`, `estado`,
  `situacion`, el **importe congelado al registrarla** y si está pagada con su fecha.
- **Qué no viaja nunca:** la observación del trámite ni de la licencia, el historial, los ids internos, el comprobante de pago ni quién lo
  registró, el detalle y los avisos del checklist (campos faltantes, configuración del correo institucional, motivos de observación), la
  versión y cualquier total del club (recaudado, transferido, pendiente de cobro). El portal tampoco suma las licencias de la familia:
  cada importe se muestra tal como se registró, y la solicitud de cambio a Nacional figura aparte con su propio importe.
- **Sin acciones:** la familia no transiciona, no gestiona licencias, no carga comprobantes ni confirma pagos. Los únicos accesos son
  enlaces a circuitos que ya existen: documentos del DNI, apto físico, datos de contacto y pedido de corrección de datos.
- **Consultas:** una por sentencia fija (alcance, trámite, checklist de un solo deportista y una sola temporada, y licencias con el pago
  unido): ninguna por fila. Corre en una transacción de solo lectura `REPEATABLE_READ`. No audita lecturas ni escribe.

## 8. Aranceles y pagos (U22-7)

**U22-7a implementado** (V34): aranceles por temporada y tipo, importe congelado en la licencia y pago único con comprobante
obligatorio (decisión del responsable, 2026-12-10). V35 suma la carga del comprobante por ADMIN por el circuito documental
existente (`POST /api/admin/deportistas/{id}/comprobantes-pago`); la familia no ve los comprobantes. El detalle de rutas y reglas
está en [`TEMPORADAS.md`](TEMPORADAS.md) §11 y §12 y en [`DOCUMENTOS.md`](DOCUMENTOS.md) («Comprobante de pago de licencia»).

- **Aranceles** configurables por temporada y tipo de licencia (Federativa y Nacional). El importe de cada licencia se **congela** al
  asignarla: un cambio posterior de tarifa no modifica importes históricos.
- **Un único pago completo por licencia.** No hay pagos parciales, cuotas ni financiación. El pago completo es obligatorio antes del
  empadronamiento.
- El **club recauda** el dinero de las licencias. **Exclusivamente ADMIN** registra los pagos y carga los comprobantes (pipeline
  documental existente). Las familias no cargan comprobantes ni confirman pagos; solo consultan su situación.
- Al cambiar de Federativa a Nacional, la licencia nueva lleva su propio importe completo y su propio pago; la anterior conserva los suyos.
- **Pagos del club a la federación (U22-7b, simplificada el 2026-12-11; V39):** una marca de transferencia vigente por licencia
  pagada, con fecha, importe (el histórico de la licencia), ADMIN responsable y nota opcional. Una marca errónea se anula con
  motivo y se registra otra; el historial se conserva. **Sin** comprobantes de transferencia (el club los guarda en Drive), sin
  integración con Drive, sin transferencias agrupadas ni conciliación. No es requisito del checklist. Detalle en
  [`TEMPORADAS.md`](TEMPORADAS.md) §13.
- Consultas de totales por temporada (recaudado, pendiente de cobro y pendiente de transferir) y detalle por licencia; auditoría de
  cada operación.
- **Fuera de alcance:** pasarelas de pago y contabilidad completa.

**Cierre de U22-7a** (2026-12-10, V36):

- **Deportista inactivo:** no admite comprobantes nuevos (`409 DEPORTISTA_INACTIVO`); los ya cargados, los pagos y su historial se
  conservan. El pago de una licencia vigente puede registrarse con un comprobante cargado antes de la desactivación (la regla
  restringe solo las cargas).
- **Consistencia comprobante–pago:** el registro del pago bloquea la licencia y luego el comprobante (`FOR SHARE`, en el servicio y en el
  trigger de V36) hasta confirmar: ningún cambio de estado o de vigencia del comprobante se intercala entre su validación y el pago.
- **Comprobante rechazado o invalidado — política:** hoy no existe un mecanismo para rechazarlo. La revisión documental no admite el
  tipo y un comprobante no se reemplaza, así que queda `CARGADO` y vigente. No se construye un circuito nuevo. Si en el futuro un
  comprobante deja de estar vigente o pasa a un estado distinto de `CARGADO`/`APROBADO`, **no satisface el requisito económico** del
  checklist (U22-2). El pago y su historial se conservan, sin eliminaciones ni devoluciones automáticas.
- **Deportista ya empadronado:** si después de `EMPADRONADO` un requisito deja de cumplirse (por ejemplo, el comprobante), se
  conserva la confirmación federativa y su historial, y el checklist señala la incidencia administrativa (U22-2).

## 9. Automatización del formulario externo (U22-8)

Objetivo: completar automáticamente el formulario federativo con los datos y documentos del sistema, **sujeto a la validación de
viabilidad técnica**.

- **Primero un spike independiente** que evalúe Playwright y alternativas (enlace precompletado, asistencia manual) sin imponer
  tecnología. Reutiliza los hallazgos de la Fase 2.
- ADMIN revisa los datos y **confirma explícitamente** cada envío; un envío se registra una sola vez (sin duplicados) y queda como
  `PRESENTADO`, nunca como `EMPADRONADO`.
- Contempla errores, cambios del formulario (esquema distinto al esperado) y recuperación manual.
- Protege credenciales y documentación personal; no elude CAPTCHA, autenticación ni restricciones del proveedor.
- **Sin envíos reales durante las pruebas** y sin pruebas contra el formulario real con datos personales sin autorización expresa.

Estado (2026-12-13): implementado con una extensión de Chrome y probado sobre una copia 2026. La compatibilidad con los
formularios oficiales de 2027 es requisito previo a producción (`docs/U22-8-VIABILIDAD.md`, §16).

## 10. Retención

Documentos, pagos e historial se conservan con acceso restringido. La política definitiva de conservación y depuración sigue siendo un
**requisito previo a producción**. No se incorporan eliminaciones automáticas sin aprobación.

## 11. Pendientes

| Pendiente | Bloquea |
|---|---|
| Política de retención y depuración | Producción |
| Confirmar la vigencia del apto de temporadas posteriores a 2027 | Esas temporadas (hasta entonces, provisional y avisada) |
| Publicar, perfilar y probar sobre copias los formularios oficiales de 2027 (`docs/U22-8-VIABILIDAD.md`, §16) | Producción de la automatización |
| Comprobaciones en Google real aún no acreditadas (misma sección) | Producción de la automatización |
| Decidir si las lecturas de datos de empadronamiento, licencias y transferencias deben auditarse | Decisión del responsable; hoy, como los demás listados, no se auditan |
| Verificar el correo federativo configurado en el servidor (§6.1) | Producción: sin él ningún checklist se completa |
| Pase con lector de pantalla (axe no lo reemplaza) | Recomendado antes de producción |

Resueltos por las reglas definitivas: la fecha de referencia del WADA (la temporada), su vigencia (la real del certificado), el tipo
`REGIONAL` (se conserva, no se ofrece) y quién registra pagos y comprobantes (solo ADMIN). Resueltos el 2026-12-10 (§4): la
vigencia del apto de 2027, `OTRO_RESPONSABLE` (no alcanza por sí solo), el correo institucional (§6), el `estado_deportivo` (no
condiciona sin una regla aprobada) y la regla del WADA.

## 12. Plan de unidades

| Unidad | Contenido | Depende de |
|---|---|---|
| U22-0 | Este diseño | — |
| U22-1 | Empadronamiento e historial (backend): apertura, transiciones ADMIN, historial, lectura, auditoría y bandera. Marcar listo y presentar consultan un puerto de requisitos que, hasta U22-2, **rechaza** | U22-0 |
| U22-3 | Licencias (backend): Federativa y Nacional, registro por ADMIN, estados e historial, cambio Federativa → Nacional conservando la anterior; apertura del trámite solo con licencia competitiva | U22-1 |
| U22-7 | Aranceles y pagos (backend): 7a aranceles por temporada y tipo con importe congelado, pago único completo por licencia con comprobante (ADMIN); 7b (implementado, simplificado) marca de transferencia a la federación por licencia pagada y totales por temporada | U22-3 |
| U22-2 | Checklist federativo (backend, implementado): reglas por temporada, revisión de solicitud y WADA con emisión y vigencia real, pago completo, responsables; conecta el puerto de U22-1; correo institucional configurable y `OTRO_RESPONSABLE` resueltos (§4, §6) | U22-1, U22-3, U22-7a |
| U22-4 | Presentación del apto físico (backend, implementado) | U22-1, U22-2 |
| U22-5 | Panel administrativo | U22-1 a U22-4, U22-7 |
| U22-6 | Portal familiar (lectura, incluida la situación de pago) | U22-2, U22-7a |
| U22-8 | Automatización del formulario externo (spike primero; implementación solo si es viable) | U22-2, U22-5 |
| U22-9 | Validación integral y cierre | Todas |

**Estado (2026-12-14): U22-0 a U22-9 integradas en `main`, con las banderas apagadas y sin despliegue.** Lo pendiente para producción está en §11 y §13.3.

U22-3 y U22-7a se hacen antes que U22-2 porque el checklist necesita la licencia y su pago. Todas las unidades quedan con banderas
apagadas y sin despliegue.

## 13. Despliegue y operación

Consolidado en U22-9. **Nada de esto se ejecutó contra un entorno real**: no hay despliegue ni banderas activas.

### 13.1 Orden

1. Respaldo de la base.
2. Preparar los roles (`backend/ops/postgresql/preparar-migracion.sql`) y los permisos previos (`autorizar-runtime-c*.sql`),
   como indica `docs/SEGURIDAD.md`.
3. Aplicar las migraciones V31 a V40 con el rol de migración. Las migraciones se detienen si encuentran datos que no saben
   convertir: V31 (`empadronamiento` con filas), V32 y V34 (`licencia` con filas) y V38 (`apto_fisico` con filas). V37 agrega
   una restricción sobre el vencimiento de los documentos. Ensayar sobre una copia antes.
4. Como `banfield_schema_owner`, aplicar en este orden `autorizar-runtime-u22-1.sql`, `-u22-3.sql`, `-u22-4.sql`,
   `-u22-7a.sql`, `-u22-7b.sql` y `-u22-8.sql`. **Hacen falta los seis aunque las banderas estén apagadas**; sin `u22-8`
   fallan las transiciones manuales de empadronamiento y de apto.
5. Configurar las variables, desplegar con las banderas apagadas y verificar.

### 13.2 Variables

| Variable | Por defecto | Uso |
|---|---|---|
| `EMPADRONAMIENTO_HABILITADO` | `false` | Escrituras de U22 (apagada: `503`) y vista familiar (apagada: `habilitado: false`) |
| `DOCUMENTOS_CARGA_HABILITADA` | `false` | Carga de documentos y comprobantes |
| `DOCUMENTOS_STORAGE_HABILITADO` | `false` | Almacenamiento privado (cargas y descargas) |
| `FEDERACION_CORREO_INSTITUCIONAL` | vacío | Vacío, el checklist no se completa. Verificación obligatoria: §6.1 |
| `FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID`, `FEDERACION_FORMULARIO_APTO_ID` | vacío | Formularios asistidos. Hoy solo admiten las copias de prueba 2026 |
| `BANFIELD_EMPADRONAMIENTO_LOCKTIMEOUT` | `PT3S` | Espera máxima de un bloqueo; vencida, `409 CONFLICTO_CONCURRENCIA` |
| `SUPABASE_URL`, `SUPABASE_BUCKET_DOCUMENTOS`, `SUPABASE_SERVICE_ROLE_KEY` | vacío | Almacenamiento privado; la clave es un secreto del backend |
| `DOCUMENTOS_STORAGE_TIMEOUT_CONEXION`, `DOCUMENTOS_STORAGE_TIMEOUT_RESPUESTA` | `PT3S`, `PT15S` | Plazos del almacenamiento |
| `BANFIELD_DOCUMENTOS_CARGA_SCANNERHOST`, `BANFIELD_DOCUMENTOS_CARGA_SCANNERPUERTO` | `127.0.0.1`, `3310` | Antivirus (clamd) |
| `BANFIELD_DOCUMENTOS_DESCARGA_CONCURRENCIA` | `2` | Descargas simultáneas |

La extensión de Chrome se construye para el origen del panel (`extension/README.md`) y se instala en el equipo de quien
presenta.

### 13.3 Limitaciones conocidas

- **Con la bandera de U22 apagada** siguen funcionando el circuito documental (carga y revisión de la solicitud de licencia y
  del WADA) y, para ADMIN, el paquete federativo y su ZIP, que quedan auditados.
- **La revisión de documentos**, incluida la aprobación del WADA, se audita sin dirección IP ni agente de usuario.
- **La búsqueda del panel** (que puede ser un DNI) viaja en la consulta de la API.
- **«Detener» en la extensión** impide iniciar acciones nuevas; no cancela un archivo que Google ya esté cargando.
- **Un desplegable que tarda más de unos 3 segundos en abrirse**, o sin ninguna opción marcada, puede quedar abierto; el
  valor no cambia y la pregunta se informa como pendiente.
- **Sin compatibilidad acreditada con los formularios 2027**, y con las comprobaciones reales pendientes de
  `docs/U22-8-VIABILIDAD.md`, §16.
- **Retención y depuración** de documentos, pagos e historial: sin política definida (§10).

### 13.4 Qué está probado y cómo

| Evidencia | Alcance |
|---|---|
| Real (reportada por el responsable) | Extensión 1.0.2 sobre la copia `TEST_AG_Padron_2026` de Google Forms, desde el panel: formulario completo y confirmación de Google. Kit G1 0.0.3 en ambas copias, con carga de archivos |
| Simulada | Formularios y selector de Google en las pruebas de la extensión y en los E2E; almacenamiento y antivirus con dobles |
| Automatizada contra backend y PostgreSQL descartable | Suites `db` y E2E, incluidas las reglas de accesibilidad de axe (WCAG 2.1 A/AA) en las pantallas de U22 |

La extensión 1.0.3 (cierre de desplegables, «Detener» y «Completar» posterior) se probó solo sobre páginas simuladas.
