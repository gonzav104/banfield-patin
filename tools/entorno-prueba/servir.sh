#!/usr/bin/env bash
# Lo llama .github/scripts/frontend-e2e.sh con el backend ya arriba: frontend, datos sintéticos y extensión.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PANEL="http://127.0.0.1:5173"
EXTENSION_DIR="${EXTENSION_DIR:-$HOME/banfield-extension-prueba}"
ACCESO="${XDG_CACHE_HOME:-$HOME/.cache}/banfield-entorno-prueba"
VITE_PID=""
trap 'if [ -n "$VITE_PID" ]; then kill -- "-$VITE_PID" 2>/dev/null || true; fi; rm -rf "$ACCESO"' EXIT
trap 'exit 0' INT TERM

cd "$ROOT/frontend"
setsid npm run dev -- --host 127.0.0.1 >/dev/null 2>&1 &
VITE_PID=$!
listo=0
for _ in $(seq 1 60); do
  if curl -fsS -o /dev/null "$PANEL/login" 2>/dev/null; then listo=1; break; fi
  sleep 1
done
[ "$listo" = 1 ] || { echo "El frontend no respondió a tiempo." >&2; exit 1; }

echo "Sembrando datos sintéticos (tarda alrededor de un minuto)..."
node e2e/support/enrol-admin.ts
npx playwright test -c playwright.manual.config.ts

node "$ROOT/extension/construir.mjs" "$EXTENSION_DIR" "$PANEL"
(umask 077; mkdir -p "$ACCESO"; printf 'Correo: %s\nContraseña: %s\n' "$E2E_ADMIN_EMAIL" "$E2E_ADMIN_PASSWORD" >"$ACCESO/admin")

cat <<TEXTO

Entorno listo. Todo es sintético y se borra al salir con Ctrl+C.

  Panel:        $PANEL/admin/login
  Extensión:    $EXTENSION_DIR  (chrome://extensions → «Cargar descomprimida» o «Recargar»)
  En otra terminal:
    bash tools/entorno-prueba/acceso.sh     correo, contraseña y código de 6 dígitos
TEXTO
cat "$ACCESO/direcciones"
wait "$VITE_PID"
