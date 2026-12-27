#!/usr/bin/env bash
# Entorno local y descartable para probar la extensión contra copias TEST_ de los formularios. Todo es sintético y se
# elimina al salir (Ctrl+C): base en un contenedor propio, Storage y antivirus simulados, y credenciales nuevas.
#
# Uso:
#   FORM_EMPADRONAMIENTO=<enlace de respuesta de TEST_AG_Padron_2026> \
#   FORM_APTO=<enlace de respuesta de TEST_AG_AptosFisicos2026> \
#   EXTENSION_DIR=/mnt/c/Users/<usuario>/banfield-extension bash tools/entorno-prueba/iniciar.sh
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENLACE='^(https://docs\.google\.com/forms/d/e/)?([A-Za-z0-9_-]{40,100})(/viewform.*)?$'

identificador() { # variable
  local valor="${!1:-}"
  [[ "$valor" =~ $ENLACE ]] || {
    echo "Falta $1 o no es el enlace de respuesta de Google Forms (https://docs.google.com/forms/d/e/…/viewform)." >&2
    exit 1
  }
  # Contra todos los perfiles: un enlace oficial pegado en la otra variable también se rechaza.
  if grep -qF "\"${BASH_REMATCH[2]}\"" "$ROOT"/backend/src/main/resources/federacion/*.json; then
    echo "$1 es el formulario OFICIAL: las pruebas solo admiten tus copias TEST_." >&2
    exit 1
  fi
  printf '%s' "${BASH_REMATCH[2]}"
}

# Sin ambos identificadores, el panel apuntaría al formulario oficial: no se inicia.
EMPADRONAMIENTO_ID="$(identificador FORM_EMPADRONAMIENTO)"
APTO_ID="$(identificador FORM_APTO)"

# Nada heredado de la terminal puede apuntar el entorno a otra base, otro Storage u otro backend.
for variable in $(compgen -e | grep -E '^(SPRING_|SUPABASE_|DB_|BANFIELD_|BACKEND_URL$)' || true); do unset "$variable"; done

E2E_ENTORNO_MANUAL=true E2E_SHARD= \
  E2E_GESTION_CUENTAS=false E2E_PERFIL_FAMILIAR=false E2E_ADULTOS_FAMILIA=false E2E_CONTACTO_FAMILIA=false \
  E2E_CORRECCIONES_FAMILIA=false E2E_COMPETENCIAS=false E2E_PLANTILLAS=false \
  FEDERACION_FORMULARIO_EMPADRONAMIENTO_ID="$EMPADRONAMIENTO_ID" FEDERACION_FORMULARIO_APTO_ID="$APTO_ID" \
  exec bash "$ROOT/.github/scripts/frontend-e2e.sh"
