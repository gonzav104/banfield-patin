# Extensión «Banfield — formularios federativos»

Completa el formulario de la federación con los datos y documentos que ADMIN revisó en el panel. **No envía**: la persona
revisa y pulsa «Enviar».

## Instalar (en cada computadora de un ADMIN)

Requisitos: Google Chrome 116 o posterior y Node 20 o posterior para construirla.

1. Construí la extensión para la dirección exacta del panel:

   ```bash
   cd extension
   node construir.mjs ~/banfield-extension https://DIRECCION-DEL-PANEL
   ```

   Solo se admite HTTPS (o `http://localhost` y `http://127.0.0.1` para pruebas). La carpeta se puede copiar a otras
   computadoras: no contiene datos, credenciales ni sesiones. En Windows con WSL, usá un destino bajo `/mnt/c/`.
2. En Chrome, abrí `chrome://extensions`, activá «Modo de desarrollador», elegí «Cargar descomprimida» y esa carpeta.
3. Recargá el panel.

No está publicada en Chrome Web Store.

## Actualizar

1. Obtené la versión nueva del repositorio y volvé a construir **en la misma carpeta**.
2. En `chrome://extensions`, pulsá «Recargar» en la extensión y verificá el número de versión.
3. Recargá el panel y cerrá las pestañas del formulario abiertas antes de actualizar: volvé a abrirlas desde el panel.

Actualizá todas las computadoras. Para desinstalar: «Quitar» en `chrome://extensions` y borrá la carpeta.

## Usar

1. En el panel, abrí la presentación federativa del deportista, revisá y pulsá «Habilitar el envío».
2. Pulsá «Completar en Google Forms». Se abre el formulario en una pestaña nueva. **No cierres la pestaña del panel**: los
   documentos se piden ahí, uno por uno.
3. Iniciá sesión en Google si el formulario lo pide (la extensión no interviene).
4. En el aviso «Banfield», pulsá «Completar formulario». «Detener» impide iniciar nuevas acciones (clics, escrituras,
   pedidos de documentos y avances de página). **No cancela** un archivo que ya se estaba cargando en Google: revisalo.
   Para seguir, volvé a pulsar «Completar formulario».
5. Revisá todo, incluidos los adjuntos, y pulsá **Enviar**.
6. En el panel, verificá la respuesta y registrá el resultado. Hasta entonces el envío queda **incierto**.

## Recuperarse de errores

La preparación asistida del panel (datos para copiar y ZIP de documentos) sigue disponible siempre.

| Lo que ves | Qué hacer |
| --- | --- |
| «La extensión de Banfield no está instalada en este navegador» | Instalala o activala, y recargá el panel |
| «La extensión se actualizó: recargá esta página» | Recargá el panel y volvé a pulsar «Completar en Google Forms» |
| No aparece el aviso «Banfield» | La pestaña tiene que abrirse desde el panel. Cerrala y abrila otra vez |
| «Este no es el formulario esperado» | El título no coincide: verificá a qué formulario apunta el backend |
| «El formulario cambió o esta página no corresponde» | No escribió nada. Completá con la preparación asistida y avisá: hay que actualizar el perfil del año |
| «…tiene un archivo que no es el de este envío» | Google conserva borradores: quitá ese archivo (o «Borrar formulario») y volvé a completar |
| «Cerrá el selector de archivos que está abierto» | Cerralo y pulsá «Completar formulario» |
| Pide pulsar «Agregar archivo» | Pulsalo: el documento se adjunta solo |
| «No se abrió el selector de archivos» o «El archivo no quedó adjunto» | Revisá en qué pregunta quedó el archivo, quitalo si no corresponde y reintentá |
| «La pantalla del panel ya no está abierta» | Volvé a abrir la presentación y pulsá «Completar en Google Forms» |
| «Completá a mano y volvé a pulsar…» | Falta un dato en el sistema: completá esas preguntas y pulsá «Completar formulario» |
| «Google no avanza» o «no avanzó de página» | Revisá lo que Google marca en rojo, corregilo y seguí a mano o reintentá |
| Los datos ya no están (30 minutos sin actividad) | Volvé a abrirlo desde el panel |
| «Ya se pulsó «Enviar» para este envío» | No lo repitas: verificá si llegó. Registrá el resultado o anulá y habilitá otro |
| «Los datos o documentos cambiaron» | Anulá el envío (si no se envió), revisá de nuevo y habilitá otro |

## Qué protege

- Actúa solo en la pestaña que abrió el panel y solo en ese formulario.
- Los datos quedan en memoria del navegador hasta que pulsás «Enviar», cerrás la pestaña o pasan 30 minutos sin actividad.
  Los documentos no se guardan. En disco queda solo el identificador de los envíos en los que ya pulsaste «Enviar», para no
  completarlos otra vez.
- Si Google rechaza un «Enviar» (por ejemplo, una respuesta obligatoria vacía), el envío igual queda como incierto en
  este navegador: completá lo que falte en esa pestaña y volvé a enviar, o anulalo en el panel y habilitá otro.
- Un archivo ya adjunto que no sea el de este envío detiene el proceso: hay que quitarlo.
- El aviso de «Enviar» necesita la pestaña del panel abierta; si se cerró, se informa al volver a intentar desde el mismo
  navegador. Desde otra computadora, verificá antes si ya se envió.
- No lee contraseñas, cookies ni la cuenta de Google. Permisos: `alarms`, `storage`, el panel, Google Forms y el selector de archivos.
- Los archivos adjuntados viajan a Google al instante, aunque después no envíes el formulario. Revisá antes de completar.
- **No puede enviar el formulario.** Solo pulsa opciones, «Agregar archivo» y «Siguiente», por un único punto de clic que
  rechaza «Enviar» y cualquier botón que envíe; en la página final no pulsa nada más. No genera teclas ni llama a
  `submit`, y no tiene permisos para simular a la persona. Además, con «Enviar» a la vista anula Enter en los campos de una
  línea y Ctrl/⌘+Enter, para que solo el botón envíe.

## Compatibilidad con 2027: requisito previo a producción

Solo están verificados los formularios de 2026, sobre copias de prueba. **No se puede usar en producción para 2027** hasta:

1. tener publicados los formularios oficiales de 2027;
2. cargar sus perfiles (`backend/src/main/resources/federacion/*-2027.json`): identificador, título, preguntas, tipos y
   valores;
3. recrearlos como copias `TEST_`, sin datos reales, y repetir ahí las pruebas de la extensión, con los adjuntos;
4. revisar que la aprobación quede registrada antes de habilitarlo.

Sin perfil del año, el panel no prepara la presentación. Si Google cambia su página o la federación cambia un formulario a
mitad de temporada, la extensión se detiene: se usa la preparación asistida y se repiten los pasos 2 y 3.

## Límites

- Para probar con una copia, el backend admite `FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID` y
  `FEDERACION_FORMULARIO_APTO_ID`; el título de la copia debe contener el nombre del formulario (por ejemplo
  `TEST_AG_Padron_2026`). Entorno listo para probar: [`tools/entorno-prueba`](../tools/entorno-prueba/README.md).
- «Siguiente» y «Agregar archivo» se pulsan de forma automática; en Google real eso todavía no se probó. Si Google no
  responde a esos clics, podés pulsarlos vos.
- Si Google no muestra el nombre del archivo adjunto, la extensión no puede reconocerlo y se detiene.

## Pruebas

```bash
cd frontend && npm ci && npx playwright install chromium
cd ../extension && npm test
```

Cada prueba usa un perfil de Chromium independiente para evitar que los envíos guardados y las pestañas de una prueba
afecten a otra; las pestañas y el almacenamiento siguen compartidos dentro de cada prueba. Si una página de Chromium
falla, la suite informa el evento sin registrar direcciones ni datos del formulario. Esto no determina por sí solo la
causa de una caída del navegador.
