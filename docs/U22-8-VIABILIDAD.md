# U22-8 · T8-1 — Viabilidad de la automatización de los formularios federativos

Evaluación del 2026-12-12. **No implementa la solución productiva**. La arquitectura fue **aprobada** el 2026-12-12 (§10).
Antecedentes reutilizados: [spike de la Fase 2](../odd/tasks/automatizacion-federacion-spike.md), [auditoría](auditoria-federacion-spike.md),
[`U22-EMPADRONAMIENTO.md`](U22-EMPADRONAMIENTO.md) §5, §6 y §9, y [`tools/federacion-spike/`](../tools/federacion-spike/README.md).

## 1. Conclusión

1. **El envío desatendido desde el servidor no es viable de forma legítima.** El formulario exige una cuenta de Google (tiene archivos) y
   Google declara que puede rechazar inicios de sesión en navegadores controlados por automatización. No somos dueños de los formularios,
   así que no hay API ni script que pueda enviar por nosotros.
2. **Sí es viable preparar todo desde el sistema desplegado** y ejecutar la carga en el navegador de cualquier ADMIN, con su propia
   sesión. No depende de una computadora en particular; sí requiere **una computadora de escritorio** para la carga automática.
3. **Recomendación:** preparación asistida (sin automatizar Google) como base, y una **extensión propia** que complete y adjunte, sin
   avanzar al envío, detrás de una prueba en una **copia** de los formularios. ADMIN siempre pulsa «Enviar».
4. **«Exactamente un envío» no se puede garantizar** (§4). El sistema debe impedir reintentos y tratar el resultado dudoso como tal.

## 2. Alternativas

| Alternativa | Campos | Archivos | Sesión de Google | Sin mi computadora | Veredicto |
| --- | --- | --- | --- | --- | --- |
| A. Playwright en el servidor | Sí (sintético) | Sí (sintético) | El servidor tendría que guardar cookies de la cuenta | Sí | **Descartada**: inicio de sesión bloqueado, secreto de alto valor en el servidor y riesgo de eludir controles |
| B. Playwright en una PC (perfil persistente) | Sí (sintético) | Sí (sintético) | Login bloqueado en el navegador controlado (spike V6) | No | Descartada |
| B'. Playwright conectado por su extensión | Lectura verificada (spike V9) | No probado | Usa la sesión real | No | Solo herramienta de desarrollo: privilegios amplios y aprobación manual |
| **C. Extensión propia (MV3)** | Sí (sintético) | Sí, incluso en un iframe de otro origen (sintético) | La del navegador de ADMIN; no la leemos ni guardamos | Sí, en cualquier PC con la extensión | **Recomendada, condicionada a la prueba G1** |
| D. Enlace precompletado | Solo el club (1 de 28) | No | La de ADMIN | Sí | Descartada como transporte: las reglas de privacidad excluyen datos personales en URLs |
| **E. Preparación asistida** (copiar valores, descargar archivos, abrir el formulario sin parámetros) | Manual | Manual | La de ADMIN | Sí, también móvil | **Base y respaldo** |
| F. Forms API / Apps Script | — | — | — | — | No disponible: la API REST solo lee respuestas; un script necesita permisos sobre el formulario ajeno |

## 3. Evidencia

### 3.1 Obtenida ahora (local y sintética)

Banco en [`tools/federacion-spike/viabilidad/`](../tools/federacion-spike/viabilidad/README.md): 7 escenarios, 7/7 en tres corridas.
Las 80 pruebas previas del spike siguen en verde.

| Aspecto | Resultado |
| --- | --- |
| Recorrido condicional completo (6 secciones, 28 campos, 9 archivos) | Completado en ~1,2 s y **sin enviar** |
| Ramas cortas (sin certificado, sin WADA, mayor de edad) | Los saltos se respetan; no se escriben datos de padres |
| Archivos en un iframe de otro origen | Playwright y la extensión los adjuntan |
| Cambio de formulario (pregunta nueva) | Se detiene antes de escribir (reutiliza `normalizar` y `comparar`) |
| Sesión vencida | Se detiene; no intenta iniciar sesión |
| Dato obligatorio ausente | Se detiene |
| Confirmación de ADMIN | Atada a la huella del paquete preparado (no detecta ediciones hechas luego en pantalla: por eso envía ADMIN mirando el formulario); un segundo envío del mismo trámite se rechaza |
| Respuesta perdida al enviar | Queda `INCIERTO` y no se reintenta; **pero el servidor recibió 2 envíos** (§4) |

### 3.2 De la Fase 2 (formularios reales, vigente)

Esquema de `AG_Padron_2026` (28 preguntas, 9 de archivo, 5 secciones) y `AG_AptosFisicos2026` (8 y 1); ambos exigen sesión; los
formularios son de la Asociación Gaucha; Google guarda **borradores** al editar; hay una casilla obligatoria de correo; la precarga de
radios con salto no quedó demostrada.

### 3.3 Fuentes oficiales

- La API de Forms expone solo `get` y `list` de respuestas: [forms.responses](https://developers.google.com/forms/api/reference/rest/v1/forms.responses).
- Google puede rechazar navegadores «controlados mediante automatización de software»: [ayuda de cuentas](https://support.google.com/accounts/answer/7675428).
- Las preguntas de archivo exigen cuenta y los archivos quedan en el Drive del dueño del formulario: [ayuda de Forms](https://support.google.com/docs/answer/7322334).
- Los términos prohíben acceder por medios automatizados **en contra de las instrucciones legibles por máquina**: [condiciones](https://policies.google.com/terms).
- Apps Script puede enviar respuestas a un formulario que se pueda abrir; la documentación consultada no dice que admita archivos:
  [FormResponse](https://developers.google.com/apps-script/reference/forms/form-response).

### 3.4 No demostrado

Que el selector de archivos real de Google (Picker) acepte la carga por extensión o por Playwright; la detección de cambios desde un
script de contenido (el esquema vive en el mundo de la página); los borradores; la pantalla de confirmación; el límite o las defensas
de Google. El banco sintético **imita** esas piezas: no las prueba.

## 4. Duplicados y resultados inciertos

Con un solo clic y la respuesta perdida, Chromium **reenvió solo** el POST porque la conexión era reutilizada (2 recibidos; con conexión
nueva, 1). Es el navegador, no nuestro código, y Google Forms no ofrece clave de idempotencia. Por lo tanto:

- Un solo trámite de envío activo por deportista, temporada y formulario (índice único en la base).
- Desde que ADMIN pudo pulsar «Enviar», el estado es `INCIERTO` hasta que **ADMIN** lo confirme (pantalla de confirmación, correo de
  respuesta o consulta a la federación). Nunca reintento automático.
- Solo la confirmación de ADMIN registra `PRESENTADO`. `EMPADRONADO` sigue siendo un acto posterior y separado.
- Un duplicado en la federación es posible igualmente; debe poder anotarse y avisarse.

## 5. Arquitectura recomendada

```text
Sistema desplegado                                   Navegador de ADMIN (escritorio)
  Perfil por año y formulario (datos, no código)       App web ──paquete de un solo uso──▶ Extensión
  Resolvedor → paquete de presentación                                                     │ compara el esquema
  Archivos por las rutas privadas y auditadas  ◀──────────────── descarga ────────────────┤ completa y adjunta
  envío_federativo (estados, sin duplicados)                                               ▼
  ADMIN confirma → PRESENTADO                                              Google Forms: ADMIN revisa y pulsa «Enviar»
```

- **Estados del envío:** `PREPARADO → EN_ENVIO → CONFIRMADO` o `INCIERTO` (lo resuelve ADMIN); `ANULADO` antes de enviar.
- **Extensión:** permisos solo para los dos formularios y el selector de Google; datos en memoria, nada en su almacenamiento; no lee
  cookies; no contiene ninguna acción de avance ni de envío; sin datos en URLs, registros ni capturas.
- **Cambios del formulario:** contrato versionado y huella; ante una diferencia incompatible no se escribe nada y queda la vía manual.
- **Privacidad:** adjuntar **ya es transmitir** (el archivo sale hacia el Drive de la federación) y editar crea borradores en la cuenta.
  Por eso la revisión de ADMIN ocurre **antes** de completar, no solo antes de enviar.
- **Autenticación:** la persona inicia sesión en Google a mano. No se guarda sesión, contraseña ni token en ningún lado. CAPTCHA y
  verificación en dos pasos los resuelve la persona.

## 6. Qué falta en nuestros datos

| Pregunta | Situación |
| --- | --- |
| Función, deporte | Constantes a configurar («Atleta», «Velocidad») |
| Tipo de licencia, club | Mapa de rótulos por formulario y año (las listas de clubes difieren) |
| Madre y padre | El vínculo ya distingue `MADRE`, `PADRE` y `TUTOR_LEGAL` |
| Progenitor único (repetir el adulto) | La excepción de §5 del diseño **no está implementada** |
| Solo tutor legal | Sin regla: decisión pendiente |
| Matrícula del médico | El formulario exige número; ya se avisa si no lo es |
| Teléfono | Normalizar a solo números con código de área |
| WADA, correo institucional, CUIL, nacionalidad | Ya existen |

## 7. Plan

| Tarea | Contenido | Criterio de salida |
| --- | --- | --- |
| **T8-2** Backend de preparación | Perfiles 2026/2027, resolvedor, paquete con faltantes y avisos, excepción de progenitor único, lectura ADMIN auditada. Sin Google | Paquete correcto para todas las ramas, con pruebas de base real |
| **T8-3** Pantalla y envío asistido | Revisión, copiar valores, descargar archivos con nombres normalizados, abrir el formulario sin parámetros, estados del envío y registro de `PRESENTADO` | Utilizable de punta a punta **sin extensión**; duplicados e inciertos cubiertos |
| **G1** Prueba en copia (requiere autorización) | Copia de los dos formularios propiedad del club, datos y archivos sintéticos: completar, adjuntar en el selector real, secciones, borradores, confirmación | 5 de 5 corridas; si falla, el proyecto termina en T8-3 |
| **T8-4** Extensión | Completar, adjuntar y comparar esquema; distribución restringida | Nunca avanza al envío; detiene ante cambios |
| **T8-5** Validación y operación | Revisión de seguridad, E2E sintético, ensayo autorizado sobre el formulario oficial sin enviar, guía de cambios e inciertos | Riesgos residuales aceptados por escrito |

Todo con banderas apagadas y sin despliegue hasta nueva autorización.

## 8. Decisiones que se necesitan

1. Aprobar esta arquitectura (E como base, C condicionada a G1).
2. Para G1: crear copias de los formularios en una cuenta del club (el original es de la Asociación Gaucha).
3. Regla para un menor con **solo tutor legal**.
4. Conviene consultar a la Asociación Gaucha si admite una vía propia de carga (planilla, correo o integración): evitaría automatizar
   un formulario ajeno. No se envió nada ni se contactó a nadie.

## 9. Riesgos aceptados si se avanza

El formulario puede cambiar o cerrarse en cualquier momento; la extensión depende del marcado de Google y necesitará mantenimiento; el
alta por temporada de 2027 puede usar identificadores nuevos; la automatización ahorra tipeo, no responsabilidad: la revisión y el envío
siguen siendo humanos.

## 10. Decisiones aprobadas (2026-12-12)

- La preparación asistida es la funcionalidad base, independiente de la extensión; la extensión propia queda condicionada a **G1**.
- ADMIN revisa datos y documentos **antes de cualquier transmisión** al proveedor externo, y realiza y confirma él mismo el envío.
- `PRESENTADO` se registra únicamente con confirmación suficiente. Un resultado incierto se conserva como tal, bloquea reintentos y
  exige resolución administrativa. No se promete «exactamente un envío».
- Responsables de menores: solo vínculos reales. Repetir al progenitor único en los campos externos queda condicionado a que la
  federación lo acepte. Con **solo tutor legal** no se inventan parentescos ni se completan los campos de madre o padre: el caso se
  señala para resolución administrativa. La discrepancia del correo institucional compartido queda documentada.
- **G1**: formularios sintéticos y datos ficticios; una copia real de Google Forms debe estar bajo control autorizado, fuera del entorno
  operativo de la federación, sin cuentas, sesiones ni documentación real sin autorización específica. Debe demostrar carga de
  archivos, navegación condicional, detección de cambios, revisión humana y comportamiento ante fallos. Su resultado se presenta antes
  de iniciar T8-4.

## 11. Resultado de G1 (2026-12-12)

**Alcance ejecutado:** solo el banco local con formularios sintéticos y datos ficticios (`tools/federacion-spike/viabilidad/`): 7 de 7 escenarios.

| Demostración pedida | Banco sintético | Google Forms real |
| --- | --- | --- |
| Carga de archivos | Sí: 9 archivos en un selector alojado en otro origen | **No demostrado** |
| Navegación condicional | Sí: menor con certificado y WADA (6 secciones) y mayor sin ellos | **No demostrado** |
| Detección de cambios | Sí: ante formulario cambiado o sesión vencida se detiene sin escribir | **No demostrado** |
| Revisión humana | Sí: no envía sin confirmación explícita; la extensión no avanza ni envía | **No demostrado** |
| Comportamiento ante fallos | Sí: respuesta perdida queda incierta y no se reintenta | **No demostrado** |

**Conclusión:** G1 **no está superada**. El banco prueba que la lógica de control funciona contra un formulario que escribimos nosotros; no prueba el selector de archivos, el inicio de sesión, los borradores ni las defensas contra automatización de Google.

**Para completarla hace falta:** dos copias de los formularios bajo control del club (no del entorno de la federación) y la autorización para usar una cuenta de prueba en ellas. El criterio sigue siendo 5 de 5 corridas.

**T8-4 no se inicia** hasta que se decida con este resultado. La preparación asistida (T8-2 y T8-3) funciona sin extensión.

Preparación de las copias y casos de prueba: `tools/federacion-spike/g1/README.md`.

## 12. G1 sobre copias reales de Google Forms

**2026-12-13, extensión experimental 0.0.2, copias de prueba propias, datos ficticios.** Reportado por quien ejecutó la prueba.

| Demostrado en Google Forms real | Pendiente |
| --- | --- |
| Precarga de la primera página del padrón (21 preguntas reconocidas con su tipo) | Resto de las páginas y el formulario de apto |
| Carga automática de PDF: DNI frente y dorso, mediante el campo de archivo del selector | Las otras 8 cargas |
| El adjunto llegó al selector activo aun habiendo marcos ocultos de cargas anteriores (versión 0.0.2) | Saltos condicionales, fallos y 5 de 5 corridas |

El primer intento de carga falló por un permiso mal acotado de la extensión (corregido). El rechazo posterior del PDF fue la configuración de la copia: la pregunta admitía solo imágenes.

Esto valida **técnicamente** que la carga automática es posible hoy. G1 sigue **sin superarse** hasta completar el plan de `tools/federacion-spike/g1/README.md`, y no anticipa el comportamiento de los formularios de 2027.

**Estado: G1 sigue abierta. T8-4 no está autorizada**; requiere completar las pruebas funcionales y de estabilidad y una decisión expresa posterior.

## 13. Cierre de G1 (2026-12-13)

**G1 fue aprobada por decisión del usuario** como viabilidad técnica. Autoriza T8-4.

**Confirmado por quien ejecutó las pruebas, en copias propias con datos ficticios:** la extensión 0.0.3 funciona en los dos formularios de prueba, con precarga de datos y carga de archivos.

**Criterios del plan sin evidencia registrada** (no se repiten, por decisión del usuario; no se dan por cumplidos):

| Criterio | Estado |
| --- | --- |
| 5 de 5 corridas completas de P1 y A1 | Sin registro |
| Recorridos P2 a P5 y A2 | Sin registro |
| Fallos N1 a N4, sin sesión (F1) y respuesta perdida (F2) en Google real | Sin registro |
| Revisión hacia atrás (R1) y borradores (R2) | Sin registro |
| Detección de cambios (C1) en Google real | Sin registro; cubierta solo por pruebas locales |

La compatibilidad con los formularios oficiales de 2027 se validará cuando existan.

## 14. T8-4: extensión integrada (2026-12-13)

| Entrega | Contenido |
| --- | --- |
| T8-4a | Entrega de datos y documentos desde el backend, revalidada y auditada (`docs/TEMPORADAS.md`) |
| T8-4b | Extensión de Chrome (`extension/README.md`: instalación, uso y límites) |
| T8-4c | Botón «Completar en Google Forms» en el panel, con la preparación asistida como alternativa |

**Probado de punta a punta** con backend y base reales, la extensión cargada en Chromium y Google simulado: los documentos llegan idénticos a los aprobados y el envío queda incierto al pulsar «Enviar».

**Sin probar en Google real:** los clics automáticos en «Siguiente» y «Agregar archivo», que el nombre `banfield-xxxxxxxx` se vea en el adjunto (si no, la extensión se detiene) y «Enviar» por teclado.

**Límites:** el aviso de «Enviar» necesita abierta la pestaña del panel; desde otra computadora no se sabe si ya se envió, por eso el panel pide confirmarlo antes de completar. Activar en producción requiere la bandera de empadronamiento y `autorizar-runtime-u22-8.sql`; no se activó ni desplegó nada.

## 15. T8-5: prueba integrada en entorno local

- Entorno descartable para probar la extensión desde el panel real contra las copias `TEST_`: `tools/entorno-prueba/`.
- Las copias generadas en G1 y los perfiles 2026 coinciden en preguntas y tipos (37/37 y 9/9).
- La extensión no puede enviar el formulario; además anula Enter y Ctrl/⌘+Enter con «Enviar» a la vista.
- Pendiente de la prueba del responsable en Google real: navegación automática, apertura del selector, reconocimiento de
  adjuntos, correspondencia documental y confirmación del envío.
- Los formularios de 2027 son requisito previo a producción (`extension/README.md`).
- Primera prueba real (2026-12-13): los desplegables no se elegían. En Google, una lista cerrada ya tiene todas sus
  opciones con caja y el clic sobre el `listbox` no hace nada. La versión 1.0.2 abre desde la opción marcada, comprueba
  `aria-expanded`, elige en el menú abierto y confirma la selección. Pendiente de confirmar en Google real.

## 16. Cierre de T8-5 y U22-8 (2026-12-13)

**Evidencia real**, reportada por el responsable con la extensión 1.0.2, desde el panel administrativo y sobre la copia
`TEST_AG_Padron_2026`: la extensión funciona, el formulario se completó y Google mostró la confirmación «PRUEBA registrada.
No se envió nada a ninguna federación».

**No reportado individualmente** (no se da por cumplido; no se piden pruebas nuevas por ahora):

| Comprobación en Google real con la extensión integrada | Cubierta por |
| --- | --- |
| Formulario de apto físico (`TEST_AG_AptosFisicos2026`) | E2E y recorrido local con Google simulado |
| Correspondencia de cada adjunto con su pregunta | Pruebas locales y recorrido local |
| Apertura automática del selector y avance automático, sin intervención manual | Pruebas locales |
| Estado «incierto» en el panel después de «Enviar» | E2E real con Google simulado |
| Enter en un campo de la última página | Pruebas locales |

**Validaciones pendientes antes de producción (formularios oficiales 2027):** publicarlos; cargar los perfiles 2027
(identificador, título, preguntas, tipos y opciones); probarlos sobre copias `TEST_` incluidos desplegables, adjuntos, ambos
trámites y las comprobaciones de la tabla; aprobación registrada. No hay compatibilidad acreditada con 2027.

U22-8 queda cerrada como funcionalidad sobre copias 2026, con las banderas apagadas y sin despliegue.

