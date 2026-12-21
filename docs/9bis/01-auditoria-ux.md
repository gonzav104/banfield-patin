# Fase 9-BIS · 01 · Auditoría UX/UI del sistema actual

Fuente: demo local integral (origin/main 3afba2d) a 1440×900 y 390×844 (más 820×1180 para tablet). Métricas: Playwright + axe (WCAG 2.1 A/AA). Capturas: `~/banfield-patin-evidencias/9bis/actual*/`.

## Lo que funciona
- Sin desbordamiento horizontal en ninguna pantalla auditada. axe casi limpio (solo `label-content-name-mismatch` en la ficha ADMIN).
- Lenguaje claro y en español rioplatense; jerarquía de títulos correcta; estados con texto.

## Hallazgos (ordenados por impacto)
| # | Hallazgo | Evidencia | Impacto |
|---|---|---|---|
| 1 | **Navegación ADMIN en celular**: los 11 enlaces envuelven arriba y el bloque mide 284 px; el contenido empieza en y=527 de 844 (62 % de la primera pantalla). | `admin-inicio-movil.png`, `metricas.json` | Crítico en celular/tablet (en tablet el contenido arranca en y=383). |
| 2 | Barra lateral ADMIN fija de 16 rem, sin contraer, sin grupos, 11 ítems planos, sin indicador de cantidad pendiente. | `admin-inicio-desktop.png` | Alto: 11 opciones al mismo nivel; no escala. |
| 3 | «Aptos físicos» (`/admin/aptos/pendientes`) existe como ruta pero **no está en el menú**; solo se llega desde una tarjeta del panel. | `routes.tsx`, `AdminLayout.tsx` | Alto: función oculta. |
| 4 | Objetivos táctiles < 44 px: admin-deportistas 19/34, ficha 8/37, competencias 4/19, documentos 4/17. | `metricas.json` | Alto para público no técnico. |
| 5 | Sin modo oscuro ni selector de aspecto. | — | Medio (pedido explícito). |
| 6 | Escudo «BP» provisional (SVG propio) en login, barra y favicon; no es el escudo oficial. | `components/brand.tsx` | Alto (identidad). |
| 7 | Fuente declarada «Inter» pero no se empaqueta: en Linux/Android cae a una genérica distinta en cada dispositivo. | `styles.css` | Medio: tipografía inconsistente. |
| 8 | Panel ADMIN = grilla de tarjetas del mismo tamaño con un número; no indica qué atender primero. | `admin-inicio-desktop.png` | Alto: no guía la tarea. |
| 9 | Listado de deportistas: filas planas, DNI enmascarado y badge «Activo»; no muestra documentación/apto/empadronamiento; filtros mínimos. | `admin-deportistas-desktop.png` | Alto: obliga a abrir cada ficha. |
| 10 | Portal FAMILIA: barra inferior de 3 accesos; el resto (Mis datos, Adultos, Responsabilidades, Correcciones, Solicitudes) solo desde el panel; panel = pila de tarjetas iguales. | `familia-inicio-movil.png` | Medio-alto. |
| 11 | Login: tarjeta pequeña centrada sobre un campo verde vacío en escritorio; sin escudo grande. | `login-familia-desktop.png` | Bajo-medio. |
| 12 | Etiqueta accesible distinta del texto visible en la ficha (`label-content-name-mismatch`). | axe | Bajo. |

## Dirección resultante
Navegación agrupada y colapsable, panel como lista de trabajo priorizada, listados con estado de un vistazo, escudo oficial, Figtree empaquetada, claro/oscuro, objetivos ≥ 44 px y barra inferior con «Más» para familias. Ver docs 02 y 03.
