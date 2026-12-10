# U22 — Empadronamiento federativo

Diseño aprobado el 2026-12-10 (U22-0). Reúne el alcance de la Fase 5 del [roadmap](ROADMAP.md), RF-06, RF-12, RF-14, D4, F11 y
las decisiones funcionales del responsable del proyecto. La referencia funcional es el formulario `AG_Padron_2026` relevado en el
[spike de la Fase 2](../odd/tasks/automatizacion-federacion-spike.md) (secciones 3 y 5). Bitácora: [`odd/tasks/u22-empadronamiento.md`](../odd/tasks/u22-empadronamiento.md).

No se inventan requisitos federativos: lo que no está confirmado figura en la sección 11 como pendiente.

## 1. Temporadas y requisitos

- El responsable del proyecto confirma que los formularios y los requisitos federativos de **2027 son los mismos que los de 2026**.
  Cambian los valores de las licencias y de otros aranceles (sección 8).
- Los requisitos se configuran **por temporada**, igual que la vigencia del apto (`ReglaVigenciaApto`): una temporada sin regla
  confirmada usa la última conocida de forma provisional y lo informa con un aviso. Confirmar 2027 es agregar su regla, no cambiar código
  de negocio.
- Los identificadores `entry.*` del formulario no forman parte de la lógica de negocio; viven solo en el adaptador de automatización
  (sección 9).

## 2. Tres conceptos que no se mezclan

| Concepto | Qué es | Dónde vive |
|---|---|---|
| **Padrón interno** | Los deportistas que el club tiene en una temporada, compitan o no | `deportista_temporada` (existente, Fase 1) |
| **Empadronamiento federativo** | El trámite ante la Asociación Gaucha para una persona y temporada: preparación, presentación y confirmación | `empadronamiento` + `empadronamiento_historial` |
| **Licencia o seguro** | El tipo de cobertura federativa que define el entrenador y registra ADMIN | `licencia` + `licencia_historial` |

- **Empadronamiento competitivo:** deportistas que compiten, con licencia Federativa, Promocional o Nacional.
- **Aseguramiento:** deportistas que entrenan y no compiten, con **Solo Seguro**. También necesitan apto físico.
- **Verificación de «Solo Seguro»:** en el esquema relevado de `AG_Padron_2026`, «Solo Seguro» es una opción de la pregunta
  obligatoria `TIPO LICENCIA` del **mismo formulario** de padrón (spike, 3.1, ítem 2). No hay un formulario aparte. La verificación es
  sobre el esquema de 2026 leído en modo lectura, sin enviar respuestas.
- La modalidad (competitiva o aseguramiento) se **deriva** del tipo de licencia registrado; no se guarda dos veces.

## 3. Estados y transiciones

Solo **ADMIN** ejecuta transiciones federativas (O5 aprobada, opción A). FAMILIA solo consulta (sección 7). Cada entidad conserva su
propio historial por temporada (O4 aprobada, opción A: una tabla de historial por entidad, con claves foráneas reales y sin borrado).

### 3.1 Empadronamiento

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
- Abrir un trámite exige deportista activo de la escuela con fila en el padrón interno de esa temporada.
- Toda transición guarda en el historial: estado anterior, estado nuevo, usuario, fecha y hora, y observación (opcional salvo en
  `OBSERVADO`). La auditoría general registra la operación pero no reemplaza el historial (D4).
- Concurrencia: revisión optimista por versión (`409 EDICION_DESACTUALIZADA`) y un solo trámite por deportista y temporada.

### 3.2 Licencia o seguro

Estados de V1: `PENDIENTE`, `SOLICITADA`, `APROBADA`, `OBSERVADA`, `VENCIDA`, solo por ADMIN y con historial propio
(`licencia_historial`). Tipos: **Federativa, Promocional, Nacional y Solo Seguro** (se agrega `SOLO_SEGURO`; `REGIONAL` sigue en
el esquema de V1, ver sección 11). El entrenador determina el tipo y ADMIN lo registra. Detalle en U22-3.

### 3.3 Apto físico (presentación)

El apto se carga y se revisa como en U21. U22-4 usa la tabla `apto_fisico` de V1 solo para la **presentación** ante el formulario
`AG_AptosFisicos2026`, que exige que el atleta ya esté empadronado (spike, 3.5).

## 4. Checklist federativo (RF-12)

Se calcula en cada lectura, por deportista y temporada, con la regla de esa temporada. Amplía el checklist parcial de U20 sin romper
su contrato.

| Requisito | Regla |
|---|---|
| Datos personales (RF-06) | Apellidos, nombres, DNI, CUIL, fecha de nacimiento, nacionalidad, domicilio, localidad, partido, código postal y teléfono |
| DNI del deportista | Frente y dorso vigentes y `APROBADO` |
| Apto físico | Vigente y `CUMPLIDO` para la temporada. **Obligatorio antes del empadronamiento competitivo** y también para Solo Seguro |
| Certificado WADA | Obligatorio desde los **17 años cumplidos** («mayores de 16»), con su **fecha de emisión** y aprobado |
| Solicitud de licencia | Obligatoria para Federativa, Promocional y Nacional, conforme al formulario |
| Licencia o seguro | Tipo registrado por ADMIN |
| Responsables (menores) | Sección 5 |
| Correo federativo | Sección 6 |

- **Documentación permanente:** se reutiliza un documento aprobado mientras siga siendo válido (por ejemplo, el DNI vigente aprobado
  de una temporada anterior). No se pide una carga nueva por temporada salvo que el documento sea anual (apto) o haya sido reemplazado.
- **Matrícula del médico:** se conserva tal como se cargó. Si no es solo numérica, el checklist y la vista de presentación avisan a ADMIN
  (el formulario la valida como número); no se normaliza ni se reescribe.
- **Recálculo:** el checklist se recalcula ante cualquier cambio relevante (datos, documentos, apto, licencia, responsables). No escribe
  estados por sí mismo: un `LISTO_PARA_PRESENTAR` cuyo checklist dejó de estar completo se informa como desactualizado y la presentación
  vuelve a exigir el checklist completo. Los estados confirmados (`PRESENTADO`, `EMPADRONADO`) y su historial nunca se borran.

## 5. Responsables de menores

- Un deportista es menor «hasta los 17 años», como dice la sección «Menores de Edad» del formulario.
- Requisito: **al menos un responsable confirmado y `VERIFICADO`**. «Confirmado» es una vigencia abierta de `tutor_deportista`
  confirmada por ADMIN (U21-bis/C4); «verificado» es exclusivamente `tutor.verificacion = VERIFICADO` (`SEGURIDAD.md`). Son dos
  garantías distintas: la identidad verificada **no** acredita representación legal y un DNI aprobado no verifica la identidad.
- **Responsable único (excepción de presentación):** el formulario exige madre y padre. Cuando hay un solo adulto responsable, el
  procedimiento actual del club repite los datos del adulto disponible en los campos obligatorios del formulario externo. Se modela como
  una **excepción explícita** que ADMIN registra en el trámite (con su observación e historial), sujeta a validación administrativa y a la
  aceptación federativa. **No** se duplican adultos, vínculos ni responsabilidades en la base de datos: la repetición ocurre solo al
  completar el formulario externo.

## 6. Correo federativo

- El club usa un **correo institucional** para el formulario. Es configurable por escuela y está separado del correo de autenticación
  familiar (`usuario.email`) y del contacto del tutor. El valor real se configura en el entorno o en la base, no en el repositorio.
- El formulario pide «uno por persona». Usar el correo institucional para todos es una **discrepancia conocida** con esa indicación: se
  muestra como aviso en la vista de presentación y queda sujeta a la aceptación federativa.
- `deportista.email_federativo` (V1) se conserva sin cambios; su uso queda pendiente (sección 11).

## 7. Portal familiar

La familia consulta, para sus deportistas con vínculo `ACTIVO`: el estado del trámite, los requisitos pendientes y la situación de sus
propios pagos y comprobantes. No ve información de otras familias (mismo alcance y `404` uniforme que la ficha), no ve observaciones
internas de ADMIN que no le correspondan y **no** ejecuta transiciones federativas.

## 8. Gestión económica (unidad independiente)

- Aranceles configurables por temporada y tipo de licencia.
- Importe asignado a cada deportista, **congelado** al asignarlo: un cambio posterior de tarifa no modifica importes históricos.
- Pagos completos y parciales de las familias, registrados por ADMIN, con comprobantes adjuntos (pipeline documental existente).
- Pagos del club a la federación.
- Saldos pendientes y totales; auditoría de cada operación.
- **Fuera de alcance:** pasarelas de pago y contabilidad completa. Una deuda **no bloquea** el empadronamiento sin una regla aprobada.

## 9. Automatización del formulario externo

Objetivo: completar el formulario externo con los datos y documentos del sistema.

- **Primero un spike independiente** que evalúe Playwright y alternativas (enlace precompletado, asistencia manual) sin imponer
  tecnología. Reutiliza los hallazgos de la Fase 2.
- ADMIN revisa los datos y **confirma explícitamente** cada envío; un envío se registra una sola vez (sin duplicados) y queda como
  `PRESENTADO`, nunca como `EMPADRONADO`.
- Contempla errores, cambios del formulario (esquema distinto al esperado) y recuperación manual.
- Protege credenciales y documentación personal; no elude CAPTCHA, autenticación ni restricciones del proveedor.
- **Sin pruebas contra el formulario real con datos personales ni envíos efectivos sin autorización expresa.**

## 10. Retención

Documentos e historial se conservan con acceso restringido. La política definitiva de conservación y depuración sigue siendo un
**requisito previo a producción**. No se incorporan eliminaciones automáticas sin aprobación.

## 11. Pendientes (no bloquean U22-1)

| Pendiente | Bloquea |
|---|---|
| Fecha de referencia para calcular la edad (WADA y condición de menor) | U22-2 |
| Vigencia del certificado WADA | U22-2 |
| Si `OTRO_RESPONSABLE` cuenta como responsable para menores (MADRE, PADRE y TUTOR_LEGAL sí) | U22-2 |
| Si `REGIONAL` (presente en V1 y en el formulario) se sigue ofreciendo | U22-3 |
| Uso de `deportista.email_federativo` frente al correo institucional | U22-2 |
| Quién registra pagos y comprobantes de las familias (este diseño asume ADMIN; la familia solo consulta) | U22-7 |
| Política de retención y depuración | Producción |

## 12. Plan de unidades

| Unidad | Contenido | Depende de |
|---|---|---|
| U22-0 | Este diseño | — |
| U22-1 | Empadronamiento e historial (backend): apertura, transiciones ADMIN, historial, lectura, auditoría y bandera. Marcar listo y presentar consultan un puerto de requisitos que, hasta U22-2, **rechaza** (no hay checklist que lo habilite) | U22-0 |
| U22-3 | Licencias y seguros (backend): `SOLO_SEGURO`, tipo y número, transiciones e historial propio | U22-1 |
| U22-2 | Checklist federativo (backend): reglas por temporada, WADA con fecha de emisión, responsables, excepción de responsable único, correo institucional; conecta el puerto de U22-1 | U22-1, U22-3 |
| U22-4 | Presentación del apto físico | U22-1, U22-2 |
| U22-5 | Panel administrativo | U22-1 a U22-4 |
| U22-6 | Portal familiar (lectura) | U22-2, U22-7 para pagos |
| U22-7 | Aranceles, pagos y comprobantes (subdividida en aranceles e importes, pagos y comprobantes, pagos a la federación y saldos) | U22-3 |
| U22-8 | Automatización del formulario externo (spike primero; implementación solo si es viable) | U22-2, U22-5 |
| U22-9 | Validación integral y cierre | Todas |

U22-3 se hace antes que U22-2 porque el checklist necesita el tipo de licencia. Todas las unidades quedan con banderas apagadas y sin
despliegue.
