# Fase 9-BIS · 02 · Arquitectura de navegación

Regla: solo rutas que ya existen en `frontend/src/app/routes.tsx`. No se inventa ni se quita ningún acceso.

## ADMIN — agrupación propuesta
| Grupo | Ítems (ruta) |
|---|---|
| Principal | Inicio (`/admin`) |
| Gestión de personas | Deportistas (`/admin/deportistas`) · Familias (`/admin/familias`) · Solicitudes familiares (`/admin/solicitudes-familiares`) · Tutores por verificar (`/admin/tutores/por-verificar`) · Invitaciones (`/admin/invitaciones`) |
| Documentación | Documentos pendientes (`/admin/documentos/pendientes`) · **Aptos físicos** (`/admin/aptos/pendientes`, hoy sin entrada en el menú) |
| Gestión deportiva | Temporadas (`/admin/temporadas`) · Empadronamiento (`/admin/empadronamiento`) · Competencias (`/admin/competencias`; desde ahí, Plantillas de listas de buena fe en `/admin/competencias/plantillas`) |
| Sistema | Auditoría (`/admin/auditoria`) |
| Cuenta | menú de usuario (no es una sección del menú lateral en escritorio) |

**Decisiones a confirmar por el usuario**
1. (Aprobado) **«Perfil»**: hoy no existe ruta (solo la tarjeta «Tu sesión»). Propuesta: no crear página; el menú de cuenta muestra nombre, correo y rol (solo lectura). Una página de perfil sería funcionalidad nueva.
2. **«Preferencias visuales»**: no es página sino un control (Claro / Oscuro / Como el dispositivo), en la barra superior y dentro del menú de cuenta.
3. (Aprobado, ver requisitos abajo) **Contadores** del menú (2, 4, 11): son datos que el panel ya consulta; en el prototipo son ficticios. Confirmar que se pueden mostrar en el menú.
4. Subrutas (`/admin/deportistas/:id/…`, aranceles, transferencias, etc.) siguen resolviéndose bajo su ítem; hay que **conservar la lógica `isCurrent`/`ENROLLMENT_SUBPAGES`** de `AdminLayout.tsx` al implementar.

## Comportamiento por tamaño (ADMIN y FAMILIA, idéntico)
| Ancho | Estructura |
|---|---|
| ≥ 1024 px | Barra lateral de 17 rem ⇄ 4,5 rem (solo iconos + tooltip por hover/foco). Botón visible en la barra superior; preferencia persistida (`bp-nav`); el contenido empuja. Grupos en acordeón (estado persistido; el grupo activo siempre abierto). Lista con scroll propio: en alturas bajas todo es alcanzable. |
| 768–1023 px | Riel compacto fijo; «Menú» lo despliega **por encima** del contenido con velo; Escape o toque fuera lo pliega. |
| < 768 px | Barra compacta (≤ 64 px): hamburguesa + escudo + tema + cuenta. Cajón lateral con velo, foco atrapado, scroll del fondo bloqueado; cierra con X, Escape, toque fuera y al navegar; el foco vuelve a la hamburguesa. Cuenta y aspecto dentro del cajón. |

Barra superior: botón de menú, migas de pan contextuales, selector de aspecto, menú de cuenta.

## FAMILIA — misma arquitectura que ADMIN (decisión del 2026-12-18)
Un único componente de navegación (`AppShell`) para ambos roles; cada rol aporta solo su configuración (`CONFIG` en `shell/navegacion.ts`: grupos, rutas, usuario, salida). Se elimina la navegación horizontal y la barra inferior de FAMILIA.
| Grupo | Ítems (ruta existente) |
|---|---|
| Principal | Inicio (`/familia`) |
| Deportistas | Deportistas (`/familia/deportistas`) · Competencias (`/familia/competencias`, contador de respuestas pendientes) · Solicitudes de deportistas (`/familia/solicitudes`) |
| Mi familia | Mis datos (`/familia/mis-datos`) · Otros adultos (`/familia/adultos`) · Responsabilidades (`/familia/responsabilidades`) · Correcciones de datos (`/familia/correcciones`) |
Idénticos en ambos roles: posición del logo, iconos, espaciado, animaciones, estado activo, barra superior (migas + tema + cuenta), persistencia (`bp-nav` y estado de grupos compartidos), acordeón, tooltips, riel de tablet, cajón de celular. Detalle de `/familia/tutores/:id` y `/familia/deportistas/:id` hereda las migas de su ítem + «Detalle».

## Decisiones aprobadas (2026-12-18)
- Menú de cuenta desplegable con nombre, correo y rol en solo lectura; sin página de Perfil.
- Contadores de pendientes aprobados. **Requisitos para la implementación real**: datos reales, respetar permisos y feature flags (si el rol no ve la sección o la bandera está apagada, no hay contador ni consulta), **ocultarse en cero**, y evitar consultas innecesarias (una sola consulta agregada de resumen para el menú, con caché/`staleTime`, sin sondeo; no consultar contadores de ítems ocultos por permiso o bandera). El prototipo ya oculta los ceros.
- «Aptos físicos» se incorpora al menú ADMIN.
- Apariencia: claro, oscuro y sistema.

## Mapa de cobertura
Las 11 entradas actuales del menú ADMIN + «Aptos físicos» = 12 accesos; las 8 rutas FAMILIA quedan alcanzables desde el mismo tipo de menú lateral (sin barra inferior). Auditoría y las pantallas sin rediseñar abren un marcador en el prototipo.
