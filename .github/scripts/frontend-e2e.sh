#!/usr/bin/env bash
# E2E reales del frontend: PostgreSQL descartable (Docker) + backend Spring + Vite + Playwright.
# Es el mismo script en GitHub Actions y en local. Requisitos: Docker, Java 21, Node con las dependencias de
# frontend/ instaladas (npm ci) y el Chromium de Playwright (npx playwright install chromium); `setsid` (Linux).
#
# Nada sensible se guarda: las credenciales se generan en cada ejecución, viven solo en el entorno de este proceso
# y la base (un contenedor propio, con nombre único) se elimina al terminar. No toca otros contenedores.
#
# Carga documental (U15): el backend arranca con la carga HABILITADA contra dos DOBLES de prueba que este script levanta en
# 127.0.0.1 (puertos libres) y detiene al terminar: frontend/e2e/support/fakes/storage-fake.ts (subconjunto de la API de
# Supabase Storage) y frontend/e2e/support/fakes/clamd-fake.ts (INSTREAM de clamd; solo reconoce la cadena de prueba EICAR).
# Viven únicamente en la infraestructura de pruebas: el código y la configuración del backend no cambian y sus valores por
# defecto siguen con la carga deshabilitada. No reemplazan las pruebas opt-in contra Supabase y ClamAV reales.
#
# Variables opcionales:
#   E2E_PG_PORT (puerto local de la base, 55432 por defecto).
#   E2E_ALTA_RESPONSABLES (true por defecto SOLO en esta base descartable de E2E; false prueba la bandera apagada, como en produccion. El
#               valor por defecto del backend sigue siendo false).
#   E2E_CARGA_DOCUMENTAL (true por defecto SOLO en esta base descartable de E2E; false prueba la bandera DOCUMENTOS_CARGA_HABILITADA apagada, como en
#               produccion: lo usa el shard 3, junto con E2E_ALTA_RESPONSABLES=false).
#   E2E_GESTION_CUENTAS (true por defecto SOLO en esta base descartable de E2E): enciende CUENTAS_GESTION_HABILITADA (U21-BIS C0,
#               quitar/devolver el acceso a una cuenta familiar), que en produccion queda apagada.
#   E2E_EMPADRONAMIENTO (true por defecto SOLO en esta base descartable de E2E): enciende EMPADRONAMIENTO_HABILITADO (U22: licencias, aranceles,
#               pagos, transferencias, trámite y presentación del apto). El valor por defecto del backend sigue siendo false. El correo
#               institucional es ficticio (example.invalid); el real va en el entorno de despliegue, nunca aquí.
#   E2E_PERFIL_FAMILIAR (true por defecto SOLO en esta base descartable de E2E): enciende AUTOSERVICIO_PERFIL_HABILITADO (U21-BIS C1,
#               «Mis datos» de la familia); false lo prueba apagado, como en produccion: lo usa el shard 3.
#   E2E_ADULTOS_FAMILIA (true por defecto SOLO en esta base descartable de E2E): enciende AUTOSERVICIO_TUTORES_HABILITADO (U21-BIS C2,
#               «Otros adultos» de la familia); false lo prueba apagado, como en produccion: lo usa el shard 3.
#   E2E_CONTACTO_FAMILIA (true por defecto SOLO en esta base descartable de E2E): enciende AUTOSERVICIO_CONTACTO_HABILITADO
#               (U21-BIS C5-1, contacto y domicilio de un deportista propio); false lo apaga, como en produccion: lo usa el shard 3.
#   E2E_CORRECCIONES_FAMILIA (true por defecto SOLO en esta base descartable de E2E): enciende AUTOSERVICIO_CORRECCIONES_HABILITADO
#               (U21-BIS C5-2, pedidos familiares de corrección); false lo apaga, como en produccion: lo usa el shard 3.
#   E2E_COMPETENCIAS (true por defecto SOLO en esta base descartable de E2E): enciende COMPETENCIAS_HABILITADAS (fase 6); false la
#               apaga, como en produccion: lo usa el shard 3. El valor por defecto del backend sigue siendo false.
#   E2E_PLANTILLAS (true por defecto SOLO en esta base descartable de E2E): enciende LISTA_PLANTILLAS_HABILITADAS (U10-BIS, plantillas de
#               las listas de buena fe); false la apaga, como en produccion: lo usa el shard 3. El valor por defecto del backend sigue siendo false.
#   E2E_SOLICITUDES (true en las bases E2E de los shards 1 y 2 o en ejecución local sin shard, por defecto).
#               false prueba el valor por defecto de producción en el shard 3.
#   E2E_RESPONSABILIDADES (por defecto, el mismo valor que E2E_SOLICITUDES): enciende AUTOSERVICIO_RESPONSABILIDADES_HABILITADO
#               (U21-BIS C4) solo en la base descartable. Requiere la separación de roles de C3.
#   E2E_SHARD   (numero de shard, segun frontend/e2e/shards.json). Sin ella corre la suite COMPLETA, como siempre. Con ella corre solo
#               los archivos de ese shard, en una base, un backend y unas credenciales propios: los shards de CI son runners distintos
#               y cada uno tiene su administrador. Dos shards no pueden correr a la vez en la misma maquina (mismos puertos 8080/5173).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PG_NAME="bp-e2e-postgres-${GITHUB_RUN_ID:-local}-$$"
PG_PORT="${E2E_PG_PORT:-55432}"
PG_IMAGE="postgres:17-alpine"
PG_USER="bp_e2e"
PG_DB="bp_e2e"
BACKEND_PORT=8080 # el proxy de Vite apunta aquí por defecto
WORK="$(mktemp -d)"
BACKEND_PID=""
STORAGE_PID=""
CLAMD_PID=""
STORAGE_BUCKET="bp-e2e-documentos"
STORAGE_OBJECTS="$WORK/storage-objects" # inspección de prueba: los objetos que recibió el doble de Storage
STATE_FILE="$ROOT/frontend/e2e/.state.json"

cleanup() {
  local status=$?
  if [ "$status" -ne 0 ] && [ -f "$WORK/backend.log" ]; then
    echo "--- últimas líneas del log del backend ---"
    tail -n 80 "$WORK/backend.log" || true
    for fake in storage-fake clamd-fake; do # solo forma de ruta y veredicto: ni claves, ni credencial, ni contenido
      if [ -f "$WORK/${fake}.log" ]; then echo "--- últimas líneas de ${fake} ---"; tail -n 20 "$WORK/${fake}.log" || true; fi
    done
  fi
  if [ -n "$BACKEND_PID" ]; then
    kill -- "-$BACKEND_PID" 2>/dev/null || true # grupo propio: incluye la JVM que lanza Maven
  fi
  for pid in "$STORAGE_PID" "$CLAMD_PID"; do
    if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; fi
  done
  docker rm -fv "$PG_NAME" >/dev/null 2>&1 || true
  rm -f "$STATE_FILE" # secreto TOTP de la base descartable
  rm -rf "$WORK"
  exit "$status"
}
trap cleanup EXIT

# Estado de una corrida anterior: la base es nueva, así que el enrolamiento TOTP se repite.
rm -f "$STATE_FILE"

# Reparto por shards: se valida ANTES de levantar nada. Ni falta, ni sobra, ni se repite ningún escenario de los 102 y el spec que
# enrola al administrador va primero en su shard (si algo no cierra, esto falla y no se ejecuta ningún shard a medias).
SHARD="${E2E_SHARD:-}"
E2E_ARGS=()
NEEDS_ENROLMENT="no"
if [ -n "$SHARD" ]; then
  (cd "$ROOT/frontend" && node e2e/support/shards.ts check)
  # Asignaciones simples (no `done < <(...)`): si el shard no existe, el comando falla y `set -e` corta acá. Un shard inválido NUNCA
  # debe terminar ejecutando la suite completa.
  SHARD_PATTERNS="$(cd "$ROOT/frontend" && node e2e/support/shards.ts patterns "$SHARD")"
  NEEDS_ENROLMENT="$(cd "$ROOT/frontend" && node e2e/support/shards.ts needs-enrolment "$SHARD")"
  while IFS= read -r pattern; do
    if [ -n "$pattern" ]; then E2E_ARGS+=("$pattern"); fi
  done <<<"$SHARD_PATTERNS"
  if [ "${#E2E_ARGS[@]}" -eq 0 ]; then echo "El shard ${SHARD} no tiene archivos de E2E." >&2; exit 1; fi
  echo "Shard ${SHARD}: ${#E2E_ARGS[@]} archivo(s) de E2E."
fi

if [ "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:${BACKEND_PORT}/api/auth/csrf" || true)" != "000" ]; then
  echo "El puerto ${BACKEND_PORT} ya está en uso: detené ese backend antes de correr los E2E." >&2
  exit 1
fi
if [ "$(curl --max-time 2 -s -o /dev/null -w '%{http_code}' http://127.0.0.1:5173/login || true)" != "000" ]; then
  echo "El puerto 5173 ya está en uso: los E2E necesitan su propio frontend." >&2
  exit 1
fi

# Credenciales efímeras.
DB_PASSWORD="$(openssl rand -hex 16)"
C3="${E2E_SOLICITUDES:-}"
if [ -z "$C3" ]; then
  case "$SHARD" in ""|1|2) C3=true;; *) C3=false;; esac
fi
case "$C3" in true|false) ;; *) echo "E2E_SOLICITUDES debe ser true o false." >&2; exit 1;; esac
C4="${E2E_RESPONSABILIDADES:-$C3}"
case "$C4" in true|false) ;; *) echo "E2E_RESPONSABILIDADES debe ser true o false." >&2; exit 1;; esac
if [ "$C4" = true ] && [ "$C3" != true ]; then echo "E2E_RESPONSABILIDADES=true requiere E2E_SOLICITUDES=true." >&2; exit 1; fi
RUNTIME_USER="$PG_USER"
RUNTIME_PASSWORD="$DB_PASSWORD"
RESOLUCION_PASSWORD=""
FLYWAY_EN_EJECUCION=true
BACKEND_CMD=("$ROOT/backend/mvnw" -B -q -f "$ROOT/backend/pom.xml" spring-boot:run)
JWT_SECRET="$(openssl rand -base64 48 | tr -d '\n')"
MFA_CLAVE_CIFRADO="$(openssl rand -base64 32 | tr -d '\n')"
ADMIN_EMAIL="ci-admin@example.test"
ADMIN_PASSWORD="Ci-$(openssl rand -hex 10)-Aa1"
# Credencial SINTÉTICA del doble de Storage, con forma de JWT de rol service_role (U7c: solo esa forma permite confirmar una
# ausencia). No es una clave de Supabase ni está firmada: el doble solo la compara con la que recibe.
b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
STORAGE_CREDENTIAL="$(printf '{"alg":"none","typ":"JWT"}' | b64url).$(printf '{"role":"service_role","iss":"bp-e2e-sintetico"}' | b64url).$(openssl rand -hex 16)"
if [ "${GITHUB_ACTIONS:-}" = "true" ]; then
  for value in "$DB_PASSWORD" "$JWT_SECRET" "$MFA_CLAVE_CIFRADO" "$ADMIN_PASSWORD" "$STORAGE_CREDENTIAL"; do
    echo "::add-mask::${value}"
  done
fi

echo "Iniciando PostgreSQL descartable (${PG_IMAGE}) en 127.0.0.1:${PG_PORT}..."
# La etiqueta es la que exige frontend/e2e/support/db.ts antes de ejecutar SQL destructivo: solo este contenedor la lleva.
docker run -d --name "$PG_NAME" --label "com.banfieldpatin.e2e.disposable=true" \
  -e POSTGRES_USER="$PG_USER" -e POSTGRES_DB="$PG_DB" -e POSTGRES_PASSWORD="$DB_PASSWORD" \
  -p "127.0.0.1:${PG_PORT}:5432" "$PG_IMAGE" >/dev/null
ready=0
for _ in $(seq 1 60); do
  # -h 127.0.0.1: por TCP, para no confundir el servidor temporal de inicialización con el definitivo.
  if docker exec "$PG_NAME" pg_isready -h 127.0.0.1 -U "$PG_USER" -d "$PG_DB" -q; then ready=1; break; fi
  sleep 1
done
[ "$ready" = 1 ] || { echo "PostgreSQL no quedó listo a tiempo." >&2; exit 1; }

# C3 usa la misma separación de propietario, migrador, runtime y resolución que el despliegue.
# No se usan estos roles ni el puerto de la base para otros entornos.
if [ "$C3" = true ]; then
  MIGRADOR_PASSWORD="$(openssl rand -hex 16)"
  RUNTIME_PASSWORD="$(openssl rand -hex 16)"
  RESOLUCION_PASSWORD="$(openssl rand -hex 16)"
  if [ "${GITHUB_ACTIONS:-}" = true ]; then
    for value in "$MIGRADOR_PASSWORD" "$RUNTIME_PASSWORD" "$RESOLUCION_PASSWORD"; do echo "::add-mask::${value}"; done
  fi
  psql_e2e() { docker exec -i "$PG_NAME" psql -X -q -v ON_ERROR_STOP=1 -U "$PG_USER" -d "$PG_DB"; }
  psql_e2e <<SQL
REVOKE CREATE ON DATABASE bp_e2e FROM PUBLIC;
CREATE ROLE banfield_schema_owner NOLOGIN;
CREATE ROLE banfield_migrator LOGIN NOINHERIT PASSWORD '$MIGRADOR_PASSWORD';
CREATE ROLE banfield_runtime LOGIN NOINHERIT PASSWORD '$RUNTIME_PASSWORD';
CREATE ROLE banfield_resolucion_admin LOGIN NOINHERIT PASSWORD '$RESOLUCION_PASSWORD';
SQL
  OPS="$ROOT/backend/ops/postgresql"
  psql_e2e < "$OPS/preparar-migracion.sql"
  echo "Empaquetando el backend y migrando la base E2E de C3..."
  "$ROOT/backend/mvnw" -B -q -f "$ROOT/backend/pom.xml" -Dmaven.test.skip=true package
  JAR="$ROOT/backend/target/backend-0.0.1-SNAPSHOT.jar"
  mkdir "$WORK/boot"
  (cd "$WORK/boot" && jar xf "$JAR")
  cat > "$WORK/MigrarE2e.java" <<'JAVA'
import org.flywaydb.core.Flyway;
class MigrarE2e {
  public static void main(String[] args) {
    Flyway.configure().dataSource(args[0], "banfield_migrator", System.getenv("E2E_MIGRADOR_PASSWORD"))
        .schemas("gestion_patin").defaultSchema("gestion_patin").locations("classpath:db/migration")
        .initSql("SET ROLE banfield_schema_owner").load().migrate();
  }
}
JAVA
  E2E_MIGRADOR_PASSWORD="$MIGRADOR_PASSWORD" \
    java -cp "$WORK/boot/BOOT-INF/classes:$WORK/boot/BOOT-INF/lib/*" "$WORK/MigrarE2e.java" \
      "jdbc:postgresql://127.0.0.1:${PG_PORT}/${PG_DB}"
  for etapa in c1 c2a c2b c3a c3a1 c3b c4 c4-t2 c5 c5-resolucion c5-adultos c5-adultos-resolucion u22-1 u22-3 u22-7a u22-4 u22-7b u22-8 f6 f7 u10bis f9; do
    { printf 'SET ROLE banfield_schema_owner;\n'; cat "$OPS/autorizar-runtime-$etapa.sql"; } | psql_e2e
  done
  RUNTIME_USER=banfield_runtime
  FLYWAY_EN_EJECUCION=false
  BACKEND_CMD=(java -jar "$JAR")
  # Presentación federativa: el formulario oficial cambia cada año. Si el del año en curso todavía no está en el repositorio, el
  # backend de esta prueba recibe una copia del último, fuera del empaquetado. El destino es simulado: nada llega a Google. Solo se hace en esta rama (C3), la del shard que prueba el envío.
  ANIO_ESCUELA="$(TZ=America/Argentina/Buenos_Aires date +%Y)"
  PERFILES="$ROOT/backend/src/main/resources/federacion"
  for tramite in empadronamiento apto; do
    if [ ! -f "$PERFILES/$tramite-$ANIO_ESCUELA.json" ]; then
      ultimo="$(find "$PERFILES" -name "$tramite-*.json" | sort | tail -n 1)"
      mkdir -p "$WORK/perfiles/federacion"
      cp "$ultimo" "$WORK/perfiles/federacion/$tramite-$ANIO_ESCUELA.json"
      echo "Formulario de $tramite de $ANIO_ESCUELA: copia de prueba de $(basename "$ultimo")."
    fi
  done
  if [ -d "$WORK/perfiles" ]; then
    BACKEND_CMD=(java "-Dloader.path=$WORK/perfiles" -cp "$JAR" org.springframework.boot.loader.launch.PropertiesLauncher)
  fi
fi

echo "Iniciando los dobles de Storage y clamd (solo 127.0.0.1)..."
mkdir -m 700 "$STORAGE_OBJECTS" "$WORK/cargas"
E2E_STORAGE_CREDENTIAL="$STORAGE_CREDENTIAL" node "$ROOT/frontend/e2e/support/fakes/storage-fake.ts" \
  --port-file "$WORK/storage.port" --objects-dir "$STORAGE_OBJECTS" --bucket "$STORAGE_BUCKET" >"$WORK/storage-fake.log" 2>&1 &
STORAGE_PID=$!
node "$ROOT/frontend/e2e/support/fakes/clamd-fake.ts" --port-file "$WORK/clamd.port" >"$WORK/clamd-fake.log" 2>&1 &
CLAMD_PID=$!
fakes=0
for _ in $(seq 1 100); do
  kill -0 "$STORAGE_PID" 2>/dev/null && kill -0 "$CLAMD_PID" 2>/dev/null || { echo "Un doble de prueba terminó antes de arrancar." >&2; exit 1; }
  if [ -s "$WORK/storage.port" ] && [ -s "$WORK/clamd.port" ]; then fakes=1; break; fi
  sleep 0.1
done
[ "$fakes" = 1 ] || { echo "Los dobles de prueba no quedaron listos a tiempo." >&2; exit 1; }
STORAGE_PORT="$(cat "$WORK/storage.port")"
CLAMD_PORT="$(cat "$WORK/clamd.port")"

echo "Iniciando el backend..."
setsid env \
  SPRING_PROFILES_ACTIVE=dev SERVER_ADDRESS=127.0.0.1 \
  DB_URL="jdbc:postgresql://127.0.0.1:${PG_PORT}/${PG_DB}" DB_USERNAME="$RUNTIME_USER" DB_PASSWORD="$RUNTIME_PASSWORD" \
  SPRING_FLYWAY_ENABLED="$FLYWAY_EN_EJECUCION" DB_RESOLUCION_ADMIN_PASSWORD="$RESOLUCION_PASSWORD" \
  JWT_SECRET="$JWT_SECRET" MFA_CLAVE_CIFRADO="$MFA_CLAVE_CIFRADO" \
  AUTH_COOKIE_SECURE=false FRONTEND_URL_BASE="http://127.0.0.1:5173" \
  BOOTSTRAP_ADMIN_HABILITADO=true BOOTSTRAP_ADMIN_EMAIL="$ADMIN_EMAIL" BOOTSTRAP_ADMIN_NOMBRE=Admin \
  BOOTSTRAP_ADMIN_APELLIDO=CI BOOTSTRAP_ADMIN_PASSWORD="$ADMIN_PASSWORD" \
  DOCUMENTOS_CARGA_HABILITADA="${E2E_CARGA_DOCUMENTAL:-true}" DOCUMENTOS_STORAGE_HABILITADO=true \
  BANFIELD_RESPONSABLES_ALTA_HABILITADA="${E2E_ALTA_RESPONSABLES:-true}" \
  EMPADRONAMIENTO_HABILITADO="${E2E_EMPADRONAMIENTO:-true}" FEDERACION_CORREO_INSTITUCIONAL="${E2E_CORREO_FEDERATIVO:-club.e2e@example.invalid}" \
  CUENTAS_GESTION_HABILITADA="${E2E_GESTION_CUENTAS:-true}" \
  AUTOSERVICIO_PERFIL_HABILITADO="${E2E_PERFIL_FAMILIAR:-true}" \
  AUTOSERVICIO_TUTORES_HABILITADO="${E2E_ADULTOS_FAMILIA:-true}" \
  AUTOSERVICIO_CONTACTO_HABILITADO="${E2E_CONTACTO_FAMILIA:-true}" \
  AUTOSERVICIO_CORRECCIONES_HABILITADO="${E2E_CORRECCIONES_FAMILIA:-true}" \
  COMPETENCIAS_HABILITADAS="${E2E_COMPETENCIAS:-true}" LISTA_PLANTILLAS_HABILITADAS="${E2E_PLANTILLAS:-true}" \
  AUTOSERVICIO_SOLICITUDES_HABILITADO="$C3" AUTOSERVICIO_TOPE_CLAVES_PROTEGIDAS=4 \
  AUTOSERVICIO_RESPONSABILIDADES_HABILITADO="$C4" \
  SUPABASE_URL="http://127.0.0.1:${STORAGE_PORT}" SUPABASE_BUCKET_DOCUMENTOS="$STORAGE_BUCKET" \
  SUPABASE_SERVICE_ROLE_KEY="$STORAGE_CREDENTIAL" \
  BANFIELD_DOCUMENTOS_CARGA_SCANNERHOST=127.0.0.1 BANFIELD_DOCUMENTOS_CARGA_SCANNERPUERTO="$CLAMD_PORT" \
  BANFIELD_DOCUMENTOS_CARGA_TEMPORALES="$WORK/cargas" \
  "${BACKEND_CMD[@]}" >"$WORK/backend.log" 2>&1 &
BACKEND_PID=$!

up=0
for _ in $(seq 1 120); do
  kill -0 "$BACKEND_PID" 2>/dev/null || { echo "El backend terminó antes de arrancar." >&2; exit 1; }
  if curl -fsS -o /dev/null "http://127.0.0.1:${BACKEND_PORT}/api/auth/csrf" 2>/dev/null; then up=1; break; fi
  sleep 2
done
[ "$up" = 1 ] || { echo "El backend no respondió a tiempo." >&2; exit 1; }
# Entorno manual (tools/entorno-prueba/iniciar.sh): en lugar de la suite, se siembran datos sintéticos y se deja todo servido.
if [ "${E2E_ENTORNO_MANUAL:-false}" = true ]; then
  E2E_ADMIN_EMAIL="$ADMIN_EMAIL" E2E_ADMIN_PASSWORD="$ADMIN_PASSWORD" E2E_BACKEND_URL="http://127.0.0.1:${BACKEND_PORT}" \
    bash "$ROOT/tools/entorno-prueba/servir.sh"
  exit 0
fi
echo "Backend listo. Ejecutando Playwright..."

cd "$ROOT/frontend"
# Un shard que no contiene auth.real.spec.ts (el spec que enrola al administrador por la interfaz) lo enrola antes por la API real:
# su base es propia y todos los demás specs dependen de un administrador enrolado. No es un escenario ni cambia ninguno.
if [ "$NEEDS_ENROLMENT" = "yes" ]; then
  E2E_ADMIN_EMAIL="$ADMIN_EMAIL" E2E_ADMIN_PASSWORD="$ADMIN_PASSWORD" E2E_BACKEND_URL="http://127.0.0.1:${BACKEND_PORT}" \
    node e2e/support/enrol-admin.ts
fi
E2E_ADMIN_EMAIL="$ADMIN_EMAIL" E2E_ADMIN_PASSWORD="$ADMIN_PASSWORD" E2E_CARGA_DOCUMENTAL="${E2E_CARGA_DOCUMENTAL:-true}" \
  E2E_SOLICITUDES="$C3" E2E_RESPONSABILIDADES="$C4" E2E_DB_CONTAINER="$PG_NAME" E2E_DB_NAME="$PG_DB" \
  E2E_STORAGE_OBJECTS_DIR="$STORAGE_OBJECTS" E2E_STORAGE_BUCKET="$STORAGE_BUCKET" \
  npm run test:e2e -- ${E2E_ARGS[@]+"${E2E_ARGS[@]}"}
