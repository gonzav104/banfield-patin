# Fase 9-BIS · 04 · Plan de implementación en unidades ODD

No se ejecuta nada hasta la aprobación visual del prototipo. Cada unidad = rama/commit revisable (~400 líneas autorales como heurística), con tests y docs. Riesgo: ninguna unidad toca backend, contratos API, permisos ni reglas; solo frontend.

| U | Contenido | Riesgo | Verificación |
|---|---|---|---|
| U1 | Tokens + Figtree + Lucide + logo oficial y favicon en la app real; tema claro/oscuro con persistencia; selector. | Ninguno (ítem 3 si se tocan clases compartidas: diferencial visual) | tsc, lint, unit, axe |
| U2 | Primitivas UI (Button, Field, Estado, Aviso, Tabs, Menu, Tip, Dialog) sobre `components/ui/*` existentes, sin romper su API. | Ítem 3: componentes compartidos | suite + diferencial de pantallas actuales |
| U3 | **`AppShell` compartido** (componentes de navegación únicos) + configuración por rol; `AdminLayout` pasa a usarlo: barra lateral colapsable, grupos, riel tablet, cajón celular, migas, cuenta; conservar `isCurrent`/`ENROLLMENT_SUBPAGES`; agregar «Aptos físicos». Sin contadores todavía (se cablean en U4). | Ítem 3 (navegación consumida) | e2e Playwright de navegación (expandida/compacta/tablet/cajón), axe |
| U4 | `FamiliaLayout` sobre el mismo `AppShell` (se elimina la navegación horizontal y la barra inferior); **contadores de pendientes** reales para ambos roles: un único endpoint/consulta agregada ya existente o de solo lectura, filtrado por permisos y feature flags, oculto en cero, sin sondeo, `staleTime` y sin consultar ítems ocultos. Si no existe una consulta agregada sin tocar backend, se propone antes de implementar (el backend no se modifica en 9-BIS). | Ítem 3 (navegación) e ítem 2 (permisos/banderas: solo lectura, sin cambiar reglas) → verificador independiente | e2e por rol + tests de contadores (cero oculto, permiso, bandera) + foco no tapado |
| U5 | Logins (familia, admin, MFA, registro por invitación). | Ítem 2 si se toca el flujo: **solo presentación** | e2e de login existentes |
| U6 | Panel ADMIN (lista de trabajo) y panel FAMILIA. | — | e2e + axe |
| U7 | Listado y ficha de deportistas (ADMIN) con estado de un vistazo, filtros plegables, pestañas. | — | e2e |
| U8 | Familias, tutores, solicitudes, invitaciones, auditoría. | — | e2e |
| U9 | Documentos y aptos (revisión), empadronamiento/licencias/pagos. | — | e2e |
| U10 | Competencias / LBF (ADMIN y FAMILIA). | — | e2e |
| U10-BIS | Plantillas maestras de la lista de buena fe: completar el XLSX oficial y gestionarlo desde ADMIN. Diseño en `05-plantillas-maestras-lbf.md` y `06-apm-c1-diseno.md`. Desarrollo cerrado (#180 a #191); R1 pendiente antes de producción. | V46 y API ADMIN nueva | JUnit, e2e y Excel real |
| U11 | Estados transversales (cargando, vacío, error, confirmación) y pase final de responsive/a11y en los 13 viewports + intermedios, zoom 200 %, teclado; circuitos reales, temporada simulada y cierre de la fase. Plan a aprobar en `07-u11-cierre-transversal.md`. | Ver el plan | matriz Playwright completa, zoom 200 % |

Entrega: PRs encadenados (skill `chained-pr`), RDD según assess por commit. Fuera de alcance: backend, rifas, Fase 10, banderas, despliegue.

## Matriz de verificación del prototipo (ya ejecutada, ambos roles)
`~/banfield-patin-evidencias/9bis/verificar-prototipo.mjs` → 23 viewports (incluye equivalentes a zoom 200 %: 384×512, 512×384, 640×360, 720×450, 960×540) × 10 rutas × 2 temas: desbordamiento 0, objetivos < 44 px 0, axe 0 (390/820/1440, ambos temas), 75/75 comprobaciones de navegación por rol (escritorio, tablet, celular, baja altura, teclado con foco visible, cuenta, persistencia, tooltips, ceros ocultos, sin barra inferior), 0 errores de consola.
