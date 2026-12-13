# Probar la extensión en un entorno local y descartable

Panel, backend y base reales, en tu computadora, con datos y documentos sintéticos, contra tus copias `TEST_` de Google
Forms. Nada toca bases compartidas ni formularios oficiales, y todo se borra al salir. Los documentos se guardan en un
Storage simulado y el antivirus es un doble: este entorno no prueba ni Supabase ni ClamAV.

## Requisitos

- Docker, Java 21, Node 24, `curl` y `openssl`, con `npm ci` hecho en `frontend/` y `npx playwright install chromium`.
- Puertos libres: `5173`, `8080` y `55432` (no se puede usar a la vez que los E2E).
- Chrome, con sesión en una cuenta de Google que pueda responder tus copias `TEST_`.

## Iniciar

El «enlace de respuesta» de cada copia se obtiene en Google Forms con **Enviar → enlace**, sin la opción «Acortar URL»
(`https://docs.google.com/forms/d/e/…/viewform`).

```bash
FORM_EMPADRONAMIENTO='<enlace de TEST_AG_Padron_2026>' \
FORM_APTO='<enlace de TEST_AG_AptosFisicos2026>' \
EXTENSION_DIR=/mnt/c/Users/<usuario>/banfield-extension \
bash tools/entorno-prueba/iniciar.sh
```

Tarda unos minutos. No inicia si falta un enlace o si es el del formulario oficial. Al terminar muestra las direcciones de
las dos presentaciones listas. `EXTENSION_DIR` es la carpeta que se carga en Chrome (en WSL, una ruta de Windows).

En otra terminal, para ingresar: `bash tools/entorno-prueba/acceso.sh` (correo, contraseña y un código de 6 dígitos; la
cuenta ya tiene el segundo factor configurado y no hace falta una aplicación de códigos).

Entrá al panel por `http://127.0.0.1:5173/admin/login`, exactamente esa dirección: la extensión no funciona con otra.

## Qué viene sembrado

| Presentación | Deportista ficticia | Adjuntos esperados |
| --- | --- | --- |
| Empadronamiento | Menor, con madre y padre verificados | 9 |
| Apto físico | Adulta ya empadronada | 1 |

Cada PDF dice en la página qué documento es (por ejemplo «DEPORTISTA A DNI_DEPORTISTA_FRENTE» o «MADRE DNI DORSO»).

## Qué probar (lo nuevo frente a G1)

Instalá la extensión según [`extension/README.md`](../../extension/README.md). Para cada presentación:

1. En el panel: «Revisé los datos y los documentos» → **Habilitar el envío** → **Completar en Google Forms**.
2. En Google: **Completar formulario**, en el aviso «Banfield».

| Capacidad | Qué tiene que pasar |
| --- | --- |
| Navegación automática | Pasa de página sola y se detiene en la última con «Revisalo y pulsá «Enviar» vos» |
| Apertura del selector | El selector de archivos se abre solo. Si no, el aviso pide pulsar «Agregar archivo» y el documento se adjunta igual |
| Reconocimiento de adjuntos | Cada archivo aparece como `banfield-xxxxxxxx.pdf` y la extensión sigue con la siguiente pregunta |
| Correspondencia documental | Abrí cada adjunto: el texto del PDF corresponde a la pregunta, sin cruces entre madre y padre ni frente y dorso |
| Confirmación humana | No se envía solo, y Enter en un campo de la última página no envía. Al pulsar **Enviar**, el panel pide registrar el resultado |

Al pulsar «Enviar» en una copia, **no registres la presentación**: el panel avisa que es una copia de prueba. Anulá el
envío con la observación «Prueba en copia» y podés repetir.

Anotá el texto exacto del aviso «Banfield» si se detiene, y en qué pregunta. No hace falta repetir lo ya probado en G1
(precarga y carga de un archivo).

## Terminar

`Ctrl+C` en la terminal de `iniciar.sh`: se eliminan la base, los documentos, las credenciales y los procesos. Después,
quitá la extensión desde `chrome://extensions`, borrá su carpeta y eliminá en tu Drive las respuestas y archivos de prueba.
Si reiniciás el entorno, los datos son nuevos: recargá la extensión y el panel.
