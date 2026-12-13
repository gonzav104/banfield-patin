# Extensión «Banfield — formularios federativos»

Completa el formulario de la federación con los datos y documentos que ADMIN revisó en el panel. **No envía**: la persona
revisa y pulsa «Enviar».

## Instalar (en cada computadora de un ADMIN)

1. Obtené esta carpeta y construí la extensión para la dirección del panel:

   ```bash
   cd extension
   node construir.mjs ~/banfield-extension https://DIRECCION-DEL-PANEL
   ```

   Solo se admite HTTPS (o `http://localhost` para pruebas). Se puede construir una vez y copiar el resultado a otras
   computadoras: no contiene datos, credenciales ni sesiones.
2. En Chrome, abrí `chrome://extensions`, activá «Modo de desarrollador» y elegí «Cargar descomprimida» con esa carpeta.
3. Recargá el panel.

No está publicada en Chrome Web Store: se instala así y se actualiza repitiendo los pasos (y pulsando «Recargar»).

## Usar

1. En el panel, abrí la presentación federativa del deportista, revisá y confirmá el envío.
2. Pulsá «Completar en Google Forms». Se abre el formulario en una pestaña nueva. **No cierres la pestaña del panel**: los
   documentos se piden ahí, uno por uno.
3. Iniciá sesión en Google si el formulario lo pide (la extensión no interviene en el inicio de sesión).
4. En el aviso «Banfield», pulsá «Completar formulario». Si no abre solo el selector, pulsá «Agregar archivo» en la
   pregunta indicada: el documento se adjunta igual.
5. Revisá todo y pulsá «Enviar». El panel marca el envío como **incierto** hasta que confirmes el resultado.

Si la página no coincide con lo esperado, no escribe nada: usá la preparación asistida del panel (datos y ZIP).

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
- Los archivos adjuntados viajan a Google al instante, aunque después no envíes el formulario: quedan en el Drive de la
  cuenta usada. Revisá antes de completar.

## Límites

- El formulario y sus preguntas salen del perfil del año en el backend. Los de 2027 se validan cuando existan.
- Para probar con una copia, el backend admite `FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID` y
  `FEDERACION_FORMULARIO_APTO_ID`; el título de la copia debe contener el nombre del formulario (por ejemplo
  `TEST_AG_Padron_2026`).
- «Siguiente» y «Agregar archivo» se pulsan de forma automática; en Google real eso todavía no se probó. Si Google no
  responde a esos clics, podés pulsarlos vos.

## Pruebas

```bash
cd frontend && npm ci && npx playwright install chromium
cd ../extension && npm test
```
