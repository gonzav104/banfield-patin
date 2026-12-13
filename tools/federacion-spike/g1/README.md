# G1: copias de prueba en Google Forms (U22-8)

> **Estado al 2026-12-13: G1 aprobada como viabilidad técnica** (criterios sin registro en `docs/U22-8-VIABILIDAD.md` §13). Todo lo de este directorio es experimental: la extensión productiva está en `extension/`.

Recrea `TEST_AG_Padron_2026` y `TEST_AG_AptosFisicos2026` para probar la presentación contra Google Forms reales, con datos ficticios. **No son formularios oficiales ni están vinculados a ninguna federación.**

## Qué demuestra y qué no

| Demuestra (técnico) | No demuestra |
| --- | --- |
| Selector de archivos real, saltos entre secciones, obligatorios, validaciones, inicio de sesión, borradores y confirmación de Google | Que los formularios oficiales de 2027 sean iguales: preguntas, opciones, saltos o ajustes pueden cambiar |
| Que la estructura 2026 acreditada se puede completar con los datos que prepara el sistema | Que la federación acepte el envío asistido, un progenitor único o el correo institucional compartido |
| | La extensión sobre Google Forms: el banco actual solo corre en `127.0.0.1` |

Para 2027 habrá que recuperar el esquema nuevo, comparar, cargar un perfil 2027 y repetir las pruebas.

## Fuente y lo que no está acreditado

El script sale de `fixtures/*.esquema.json` (`node g1/generar-script.mjs`): orden, tipos, obligatoriedad, validaciones y saltos.

Diferencias intencionales con el original: se quitan correos y enlaces de las ayudas, «Asociación Gaucha» pasa a «Club no listado (PRUEBA)» y la descripción y la confirmación dicen que es una prueba.

**No acreditado** (valores elegidos solo para la prueba, no copiados del original):

- tipos de archivo, cantidad y tamaño máximos de cada carga (salvo «Un solo archivo (imagen o PDF)», que dicen las ayudas de los DNI);
- texto de confirmación, barra de progreso, límite de respuestas y demás ajustes generales.

Podés contrastar tus comprobantes con las copias. Si encontrás una diferencia, pasá solo la **estructura** (pregunta, tipo, opción); los comprobantes no van al repositorio ni al chat.

## 1. Cuentas

- **Propietaria:** una cuenta controlada por el club, sin relación con la federación. Los archivos subidos quedan en su Drive.
- **De prueba:** una cuenta nueva, sin datos ni documentos personales, solo para responder.

Las cargas de archivos exigen iniciar sesión. En cuentas de organización, una política de prevención de pérdida de datos puede impedirlas.

## 2. Ejecutar el script (cuenta propietaria)

1. Entrá a <https://script.google.com> → **Nuevo proyecto**.
2. Reemplazá el contenido de `Código.gs` por el de `CrearFormulariosDePrueba.gs` y guardá.
3. Elegí la función `crearFormulariosDePrueba` → **Ejecutar**.
4. Autorizá el acceso. Google avisa que la app no está verificada porque es tu propio script: **Configuración avanzada → Ir al proyecto**. Revisá que solo pida permisos de Formularios.
5. En el **Registro de ejecución** aparecen los dos enlaces de edición. Los formularios quedan **sin publicar**.

Si se ejecuta de nuevo, se detiene para no duplicar. Para rehacerlos, borrá los formularios y la propiedad `G1_FORMULARIOS` (Configuración del proyecto → Propiedades de la secuencia de comandos).

## 3. Convertir los marcadores en carga de archivos

Apps Script no puede crear este tipo de pregunta. El script dejó una pregunta de texto corto en cada lugar, con su título, ayuda y obligatoriedad.

Para cada fila: abrí la pregunta → en el desplegable de tipo elegí **Carga de archivos** → aceptá el aviso de Drive. Si el editor no permite cambiar el tipo, agregá una pregunta de carga inmediatamente después, copiá título, ayuda y obligatoriedad y borrá el marcador.

En todas: **Permitir solo tipos específicos** (PDF e Imagen), **1 archivo**, **10 MB**.

### TEST_AG_Padron_2026 (9 cargas)

| Sección | Título | Va después de | Obligatoria |
| --- | --- | --- | --- |
| Primera página | CERTIFICADO DE SOLICITUD DE LICENCIA - FEDERACION DE PATIN RIOPLATENSE | TIPO LICENCIA | **No** |
| Primera página | FOTO FRENTE DEL DNI | CUIL | Sí |
| Primera página | FOTO DORSO DNI | FOTO FRENTE DEL DNI | Sí |
| Certificado Medico | CERTIFICADO MEDICO | NUMERO DE MATRICULA DEL MEDICO | Sí |
| Subir certificado WADA | CERTIFICADO WADA | FECHA EMISION CERTIFICADO WADA | Sí |
| Datos Padres | Foto frente DNI de la Madre | Número de DNI de la Madre | Sí |
| Datos Padres | Foto dorso DNI de la Madre | Foto frente DNI de la Madre | Sí |
| Datos Padres | Foto frente DNI del Padre | Número de DNI del Padre | Sí |
| Datos Padres | Foto dorso DNI del Padre | Foto frente DNI del Padre | Sí |

### TEST_AG_AptosFisicos2026 (1 carga)

| Sección | Título | Va en | Obligatoria |
| --- | --- | --- | --- |
| Registrado en el padrón | CERTIFICADO MEDICO | Primera pregunta de la sección | Sí |

### Verificar

Ejecutá `verificarFormularios`. Antes de convertir informa 9 y 1 diferencias; al terminar, ambos deben decir **sin diferencias**. La función no puede leer si una carga es obligatoria: revisalo a mano con las tablas.

## 4. Publicar solo para la cuenta de prueba

En cada formulario: **Publicar** → en quién puede responder, **Administrar** → agregá la cuenta de prueba como **Responder** y dejá el acceso general **restringido** (no «cualquier persona con el enlace»). Los nombres de los botones pueden variar según la versión de Google.

Comprobá con la cuenta de prueba que abre, y sin sesión (ventana privada) que no.

## 5. Documentos sintéticos

```bash
node g1/generar-documentos.mjs ~/g1-documentos
```

Crea nueve PDF marcados «DOCUMENTO SINTETICO DE PRUEBA», fuera del repositorio. No uses otros archivos.

## 6. Datos ficticios

| Campo | Valor |
| --- | --- |
| Apellidos / Nombres | Prueba / Atleta Uno |
| DNI / CUIL | 00000001 / 20000000019 |
| Nacimiento | Mayor: 01/01/2000 · Menor: 01/01/2016 |
| Domicilio / Localidad / Partido / CP | Calle Ficticia 123 / Localidad Prueba / Partido Prueba / 0000 |
| Correo / Teléfono | atleta.prueba@example.com / 0000000000 |
| Médico / Matrícula | Profesional Ficticio / 00000 |
| Fecha de certificados | 15/01/2026 |
| Madre · Padre | Prueba Madre, 00000002 · Prueba Padre, 00000003 |

Club: «Club Social y Deportivo Banfield San Pedro». Función: Atleta. Deporte: Velocidad.

> Si usás la pantalla de presentación asistida para copiar datos, **no pulses «Abrir el formulario oficial»**: abre el formulario real de la federación. Abrí el enlace de tu copia.

## 7. Casos

| # | Caso | Pasos | Resultado esperado |
| --- | --- | --- | --- |
| P1 | Menor con todo | Certificado Sí, WADA Sí, menor Sí | 6 páginas, 9 archivos, confirmación de prueba |
| P2 | Mayor sin certificado ni WADA | No, No, menor No | No muestra certificado ni padres; 3 archivos |
| P3 | Solo seguro | Como P2, sin la solicitud de licencia | Avanza sin ese archivo; 2 archivos |
| P4 | Certificado sin WADA | Sí, No, menor No | Muestra certificado, no la subida WADA |
| P5 | WADA sin certificado | No, Sí, menor No | Muestra WADA, no el certificado |
| A1 | Atleta empadronado | «Atleta empadronado?» Sí | Muestra la sección; 1 archivo |
| A2 | No empadronado | No | Permite enviar sin la sección |
| N1 | Obligatorio vacío | Omitir un DNI o su foto | No avanza y señala la pregunta |
| N2 | Validaciones | DNI con letras; correo sin «@» | Rechaza ambos |
| N3 | Archivo inválido | Un `.txt`; dos archivos en una pregunta | Google los rechaza |
| N4 | Un solo progenitor | Menor, completando solo la madre | El formulario no deja enviar: registrar como límite |
| R1 | Revisión humana | Completar todo y volver atrás antes de enviar | Los valores y adjuntos siguen; nada se envió |
| R2 | Borrador | Cerrar la pestaña a mitad y volver a abrir | Registrar qué se conserva (no suponerlo) |
| C1 | Cambio de estructura | Renombrar una pregunta y ejecutar `verificarFormularios` | Informa la diferencia; deshacer después |
| F1 | Sin sesión | Abrir el enlace en ventana privada | Pide iniciar sesión; no se puede responder |
| F2 | Resultado incierto | Cortar la red al enviar | Antes de reintentar, mirar **Respuestas**; anotar si llegó. En el sistema corresponde «No sé si se envió» |

**Criterio:** P1 y A1 completos en 5 de 5 corridas, y los demás casos con el resultado esperado.

## 8. Qué registrar

Para cada corrida: número de caso, fecha, navegador, resultado y observaciones. Sin capturas que muestren correos o cuentas.

Con esto G1 cubre carga de archivos, navegación condicional, revisión humana y fallos **hechos a mano**. La detección de cambios y el comportamiento **de una automatización** sobre Google (completar, adjuntar y detenerse antes de enviar) requieren adaptar el banco a la copia, y eso necesita tu autorización aparte.

## 9. Limpieza

Despublicá los formularios, borrá las respuestas y la carpeta de archivos subidos en el Drive propietario, y quitá el acceso de la cuenta de prueba.

## 10. Prototipo experimental de la extensión

Completa la página visible y entrega los PDF sintéticos al selector. **No inicia sesión, no avanza, no envía.** No es la solución productiva (T8-4 sigue sin iniciar).

**Límite importante:** la estructura de Google que usa no está documentada. En copias reales solo se confirmaron la precarga de la primera página y la carga del DNI frente y dorso (versión 0.0.2); el resto se probó contra páginas locales que la imitan.

Las corridas de estabilidad se hacen con la **0.0.3**, que además impide adjuntar fuera de un formulario `TEST_`.

### Construir (en WSL, fuera del repositorio)

```bash
cd tools/federacion-spike
node g1/extension/construir.mjs /mnt/c/Users/<usuario>/g1-extension "<enlace TEST padrón>" "<enlace TEST apto>"
```

Los enlaces son los de **respuesta** (`https://docs.google.com/forms/d/e/…/viewform`), que da **Publicar → Copiar enlace**; no sirven los de edición ni `forms.gle`. El enlace oficial conocido se rechaza. La extensión solo tiene acceso a esas dos copias y a las páginas del selector de archivos de Google (`docs.google.com/picker…`, `drive.google.com/picker…`).

### Instalar

1. Un perfil de Chrome nuevo con **solo** la cuenta de prueba (con varias cuentas, Google cambia las direcciones y la extensión no actúa).
2. `chrome://extensions` → **Modo de desarrollador** → **Cargar descomprimida** → `C:\Users\<usuario>\g1-extension`.
3. Iniciá sesión a mano y abrí la copia.

### Usar

- En cada página: elegí el caso → **Completar esta página**. Revisá y pulsá «Siguiente» vos.
- Para cada archivo: pulsá **Agregar archivo** en la pregunta → con el selector abierto, abrí la extensión → **Adjuntar en el selector abierto**.
- No pulses «Enviar» salvo que quieras probar la confirmación de la copia.
- Si algo falla, **Diagnosticar página** (también con el selector abierto) y copiá el resultado: contiene solo estructura (títulos, tipos, marcos, botones del selector y direcciones sin parámetros), sin valores escritos. Los textos de los botones del selector podrían incluir un nombre de cuenta o de archivo: **revisalo antes de pegarlo**.
- Tras reconstruir la extensión: **recargarla** en `chrome://extensions` y **recargar la página** del formulario. El resultado muestra `"version"` para confirmarlo.

Si Google no permite entregar el archivo al selector, ese es el resultado de G1: no se intentan rodeos.

Pruebas locales: `PLAYWRIGHT_DIR=…/node_modules/playwright node --test g1/extension/*.test.mjs`. `marcos.test.mjs` carga la extensión en Chromium con páginas falsas en las direcciones de Google.

## 11. Plan de ejecución restante

**Antes:** las 10 preguntas de archivo admiten **PDF e imagen**. En cada respuesta nueva, si Google recupera un borrador, usá «Borrar formulario».

### Correspondencia de documentos

| Pregunta | Archivo que debe quedar |
| --- | --- |
| CERTIFICADO DE SOLICITUD DE LICENCIA… | `PRUEBA-solicitud-licencia` |
| FOTO FRENTE DEL DNI · FOTO DORSO DNI | `PRUEBA-dni-deportista-frente` · `…-dorso` |
| CERTIFICADO MEDICO (ambos formularios) | `PRUEBA-certificado-medico` |
| CERTIFICADO WADA | `PRUEBA-certificado-wada` |
| Foto frente · dorso DNI de la Madre | `PRUEBA-dni-madre-frente` · `…-dorso` |
| Foto frente · dorso DNI del Padre | `PRUEBA-dni-padre-frente` · `…-dorso` |

Google puede agregar el nombre de la cuenta al final; importa el comienzo.

### Recorrido esperado por caso

| Caso | Páginas, en orden | Archivos |
| --- | --- | --- |
| P1 menor con todo | 1 → Certificado Medico → Certificado WADA → Subir WADA → Menores → Datos Padres | 9 |
| P2 mayor sin certificado ni WADA | 1 → Certificado WADA → Menores | 3 |
| P3 solo seguro (sin solicitud) | 1 → Certificado WADA → Menores | 2 |
| P4 certificado sin WADA | 1 → Certificado Medico → Certificado WADA → Menores | 4 |
| P5 WADA sin certificado | 1 → Certificado WADA → Subir WADA → Menores | 4 |
| A1 empadronado | 1 → Registrado en el padrón | 1 |
| A2 no empadronado | 1 | 0 |

### Orden

1. P1 y A1 una vez. Si algo falla, detenerse y diagnosticar.
2. P2 a P5 y A2 una vez cada uno.
3. Fallos: N1, N2, N3, N4, C1 (con **Completar esta página**: no debe escribir nada), R1, R2, F1 y F2.
4. P1 y A1 hasta completar **5 corridas seguidas** de cada uno. Un fallo reinicia la cuenta.

### Qué es una corrida completa

Completar cada página con la extensión, adjuntar todos sus archivos, revisar con «Atrás», **enviar a mano** en la copia y comprobar en **Respuestas** (cuenta propietaria) que cada pregunta tiene su documento: abrirlo y leer el nombre escrito dentro. Avanzar y enviar son siempre acciones de la persona.

### Registro

| # | Fecha | Caso | Páginas correctas | Archivos correctos | Confirmación | Observaciones |
| --- | --- | --- | --- | --- | --- | --- |

