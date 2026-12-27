# Fase 9-BIS · 03 · Sistema de diseño

Implementación de referencia: `frontend/prototipo/src/styles.css` (variables CSS; el modo oscuro solo redefine variables). Vista viva: `/sistema` en el prototipo. En la implementación real estos tokens se mapean al `@theme` de Tailwind 4 de `frontend/src/styles.css`.

## Identidad (logo oficial)
- Archivo oficial sin modificar salvo reescalado (halving con canvas, sin redibujar). PNG 1254×1254 RGBA ya transparente en el exterior: **no se quitó fondo**.
- Derivados en `prototipo/public/brand/`: `logo-{1024…64}.{png,webp}`, `logo-{48,32,16}.png`, `favicon.ico` (16/32/48), `apple-touch-icon.png`, `paleta-extraida.json`. Script reproducible: `prototipo/scripts/generar-logo.mjs`.
- Oscuro: aro claro de 2 px alrededor del círculo (el verde del escudo sobre fondo oscuro da ~2,8:1).
- Favicon: a 16 px el detalle interior no se lee; se verifica en la revisión visual (ver Log del ODD).

## Color
Verde de marca extraído del escudo: anillo `#027037`, patines `#054A31`.
Rampa: 50 `#eaf5ee` · 100 `#d2eadb` · 200 `#a8d5bb` · 300 `#74bb92` · 400 `#3aa86a` · 500 `#0b8043` · 600 `#027037` · 700 `#045c2e` · 800 `#054a31` · 900 `#04301f`.
| Rol | Claro | Oscuro |
|---|---|---|
| Fondo / superficie | `#f4f7f5` / `#fff` | `#0b130f` / `#121d17` |
| Tinta / apagado | `#0f1c15` / `#55635a` | `#e9f2ec` / `#95a89c` |
| Acción primaria | `#027037` (6,2:1 sobre blanco) | `#0b8043` + texto blanco |
| Texto de acento | `#045c2e` | `#6fd09b` |
Estados: ok (verde), aviso (ámbar), error (rojo), info (azul), neutro. **Siempre icono + texto**, nunca solo color. Si dos estados comparten tono o necesitan distinguirse mejor, la insignia admite otro icono.

## Tipografía
Figtree variable (OFL), empaquetada (`latin`, `latin-ext`), `font-display: swap`. Escala fija: 13 / 15 / 16 / 18 / 21 / 26 / 32 px. Base 16 px (los campos también: evita zoom en iOS). Números tabulares en cifras.

## Espaciado, forma, movimiento
Base 4 px (4–48). Radios 8 / 12 / 16. Sombras suaves (2 niveles). Foco: anillo de 3 px, siempre visible. Movimiento 180 ms `cubic-bezier(.2,.8,.2,1)`, solo funcional (acordeón, cajón, hoja, tooltip); `prefers-reduced-motion` lo anula.
Objetivo táctil mínimo 44 px (`--objetivo`). Safe areas con `env(safe-area-inset-*)`; `100dvh`.

## Íconos
Lucide (ISC), 58 íconos embebidos, trazo 2, decorativos (`aria-hidden`); el nombre accesible va en el control.

## Componentes del prototipo
Botón (primario/secundario/suave/peligro/icono/cargando) · campo + error + ayuda · estado (insignia) · aviso · tabla ⇄ filas compactas · filtros plegables · pestañas ARIA con flechas · pasos · panel · lista de tareas · menú de cuenta/tema (ARIA menu) · tooltip (portal, hover+foco, Escape) · cajón lateral (diálogo con foco atrapado) · aviso efímero (`role=status`) · esqueleto · estado vacío/error con acción.

## Navegación compartida
`AppShell` es el único contenedor de navegación para ADMIN y FAMILIA (sidebar expandible/compacta, riel en tablet, cajón en celular, migas, tema, cuenta). Los roles solo difieren en datos de configuración. No existe barra inferior ni «Más». El módulo de la página actual y el título de su grupo van destacados; en el menú compacto, sin títulos, el grupo lleva un contorno, y el menú se desplaza solo hasta mostrarlos.

## Reglas de uso
Sin tarjetas anidadas; sin métrica-héroe; una sola acción primaria por pantalla; texto de error dice qué pasó y qué hacer; tablas con `caption` y `scope`; formularios de una columna en celular.
