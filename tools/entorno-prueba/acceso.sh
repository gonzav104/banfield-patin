#!/usr/bin/env bash
# Acceso del ADMIN de prueba del entorno en ejecución. La cuenta y sus códigos solo sirven para la base descartable.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ACCESO="${XDG_CACHE_HOME:-$HOME/.cache}/banfield-entorno-prueba/admin"
[ -f "$ACCESO" ] || { echo "No hay un entorno de prueba en ejecución." >&2; exit 1; }
cat "$ACCESO"
cd "$ROOT/frontend"
node --input-type=module -e "
import { loadState } from './e2e/support/state.ts';
import { freshCode } from './e2e/support/totp.ts';
const { adminSecret, lastTotpStep } = loadState();
// Un código ya usado se rechaza: si hace falta, espera al siguiente.
const { code } = await freshCode(adminSecret, lastTotpStep ?? null);
console.log('Código: ' + code);
"
