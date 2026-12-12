# Banco de viabilidad U22-8 (T8-1)

Evidencia **local y sintética**. No toca Google, no usa datos personales ni sesiones. No es la solución productiva.

```bash
PLAYWRIGHT_DIR=/ruta/a/frontend/node_modules/playwright node --test viabilidad/viabilidad.test.mjs
```

| Archivo | Qué es |
| --- | --- |
| `formulario-sintetico.mjs` | Formulario generado desde la estructura pública 2026 (`../fixtures/`): secciones, saltos, obligatorios, selector de archivos en un iframe de otro origen, envío que puede perder la respuesta. Solo `127.0.0.1`. |
| `ejecutor-sintetico.mjs` | Playwright: comparar esquema → completar → detenerse → confirmar una vez. Se niega a cualquier destino que no sea local. |
| `extension/` | Extensión MV3 mínima que completa campos y adjunta archivos; no avanza ni envía. |
| `viabilidad.test.mjs` | 7 escenarios. |

Lo que este banco **no** demuestra: el comportamiento de Google Forms, de su selector de archivos (Picker), del inicio de sesión, de los borradores ni de sus defensas contra automatización.
