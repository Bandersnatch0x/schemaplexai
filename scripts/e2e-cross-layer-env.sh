#!/usr/bin/env bash
#
# E2E cross-layer environment (item 252).
#
# Brings up the real runtime chain exercised by
#   schemaplexai-ui/e2e/cross-layer-amber-export.spec.ts
#     UI (Vite :3000, managed by Playwright)
#       -> gateway (:8080) -> system (:8081) issues JWT
#       -> gateway (:8080) -> integration (:8088) Amber export
# against PostgreSQL (:5433, existing pgtest instance) and Redis (:6379).
#
# Usage:
#   scripts/e2e-cross-layer-env.sh up       # idempotent: build if needed, start, seed fixture
#   scripts/e2e-cross-layer-env.sh down     # idempotent: stop, delete fixture rows + artifacts
#   scripts/e2e-cross-layer-env.sh status   # port overview
#
# Then run the spec (Vite is started by Playwright's webServer, not here):
#   cd schemaplexai-ui && E2E_CROSS_LAYER=1 npx playwright test e2e/cross-layer-amber-export.spec.ts
#
# Notes:
# - PostgreSQL data dir / password file are the shared local test instance
#   (defaults under D:/code_space/pgtest); override with PG_DATA / PG_PASSWORD_FILE.
# - `E2E_EXTERNAL_INFRA=1` uses an already-running Postgres/Redis (CI service
#   containers): PG_BIN points at psql, DB_PASSWORD supplies the password, and
#   neither service is started, stopped, or requires PG_DATA/PG_PASSWORD_FILE.
# - Otherwise `down` stops PostgreSQL and Redis only when this script started
#   them (marker files under .e2e-runtime/), so a shared instance is left alone.
# - Fixture ids are fixed in the 910001 segment:
#   sf_tenant/sf_user/sf_agent_execution/sf_agent_execution_log/
#   sf_agent_execution_snapshot id=910001, tenant_id=910001,
#   username=e2e_amber_user, password=bcrypt, execution state=COMPLETED.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# pwd -W keeps Windows drive paths (D:/...) for Windows exes; Linux pwd lacks -W.
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && { pwd -W 2>/dev/null || pwd; })"
cd "$ROOT_DIR"

RUNTIME_DIR="${E2E_RUNTIME_DIR:-$ROOT_DIR/.e2e-runtime}"
LOG_DIR="$RUNTIME_DIR/logs"
PID_DIR="$RUNTIME_DIR/pids"
AMBER_ROOT="${E2E_AMBER_WORKSPACE_ROOT:-$RUNTIME_DIR/amber-workspaces}"

PG_BIN="${PG_BIN:-D:/code_space/pgtest/pgsql/bin}"
PG_DATA="${PG_DATA:-D:/code_space/pgtest/data}"
PG_PORT="${PG_PORT:-5433}"
PG_PASSWORD_FILE="${PG_PASSWORD_FILE:-D:/code_space/pgtest/pwfile.txt}"
EXTERNAL_INFRA="${E2E_EXTERNAL_INFRA:-0}"
PG_USER="sf_user"
PG_DB="schemaplexai"

REDIS_PORT="${REDIS_PORT:-6379}"
# Defaults are overridable; if a default port is reserved by Windows (for example
# an excluded port range reserved by WinNAT/Hyper-V, which fails with WSAEACCES
# even when no listener exists) the first usable offset port is selected once and
# persisted in .e2e-runtime/ports.env so down/status target the same endpoints.
SYSTEM_PORT="${SYSTEM_PORT:-8081}"
INTEGRATION_PORT="${INTEGRATION_PORT:-8088}"
GATEWAY_PORT="${GATEWAY_PORT:-8080}"
PORTS_FILE="$RUNTIME_DIR/ports.env"

# Deterministic test-only secrets shared by gateway/system/integration.
export JWT_SECRET="${JWT_SECRET:-e2e-cross-layer-jwt-secret-0123456789abcdef}"
export INTEGRATION_GATEWAY_TRUST_TOKEN="${INTEGRATION_GATEWAY_TRUST_TOKEN:-e2e-gateway-trust-token-910001}"

if [ -x "$PG_BIN/pg_ctl.exe" ]; then
  PG_CTL="$PG_BIN/pg_ctl.exe"
  PSQL="$PG_BIN/psql.exe"
else
  PG_CTL="$PG_BIN/pg_ctl"
  PSQL="$PG_BIN/psql"
fi

SYSTEM_JAR="schemaplexai-system/target/schemaplexai-system-1.0.0-SNAPSHOT-exec.jar"
INTEGRATION_JAR="schemaplexai-integration/target/schemaplexai-integration-1.0.0-SNAPSHOT-exec.jar"
GATEWAY_JAR="schemaplexai-gateway/target/schemaplexai-gateway-1.0.0-SNAPSHOT.jar"

log() { printf '[e2e-env] %s\n' "$*"; }
die() { printf '[e2e-env] ERROR: %s\n' "$*" >&2; exit 1; }

pg_up() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then
    PGPASSWORD="${DB_PASSWORD:-}" "$PSQL" -w -h 127.0.0.1 -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
      -tAc 'SELECT 1' >/dev/null 2>&1
  else
    [ -f "$PG_PASSWORD_FILE" ] && "$PG_CTL" -D "$PG_DATA" status >/dev/null 2>&1
  fi
}
redis_up() { redis-cli -p "$REDIS_PORT" ping 2>/dev/null | grep -q PONG; }
# Any HTTP response (including 4xx) means the embedded server is listening.
http_up() { curl --noproxy '*' -s -o /dev/null --max-time 2 "http://127.0.0.1:$1/" 2>/dev/null; }

db_password() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then
    [ -n "${DB_PASSWORD:-}" ] || die "DB_PASSWORD is required when E2E_EXTERNAL_INFRA=1"
    printf '%s' "$DB_PASSWORD"
  else
    tr -d '\r\n' < "$PG_PASSWORD_FILE"
  fi
}

port_bindable() {
  local port="$1"
  if command -v python >/dev/null 2>&1; then
    python -c "import socket,sys; s=socket.socket(); s.bind(('127.0.0.1', int(sys.argv[1]))); s.close()" "$port" >/dev/null 2>&1
  elif command -v python3 >/dev/null 2>&1; then
    python3 -c "import socket,sys; s=socket.socket(); s.bind(('127.0.0.1', int(sys.argv[1]))); s.close()" "$port" >/dev/null 2>&1
  else
    return 0
  fi
}

pick_port() {
  local desired="$1" candidate offset
  for offset in 0 1000 2000 3000 4000; do
    candidate=$((desired + offset))
    if [ "$candidate" -lt 65535 ] && port_bindable "$candidate"; then
      printf '%s' "$candidate"
      return 0
    fi
  done
  die "no bindable port found near $desired"
}

load_ports() {
  if [ -f "$PORTS_FILE" ]; then
    # shellcheck disable=SC1090
    source "$PORTS_FILE"
  fi
}

save_ports() {
  mkdir -p "$RUNTIME_DIR"
  cat > "$PORTS_FILE" <<EOF
SYSTEM_PORT=$SYSTEM_PORT
INTEGRATION_PORT=$INTEGRATION_PORT
GATEWAY_PORT=$GATEWAY_PORT
EOF
}

resolve_ports() {
  if [ -f "$PORTS_FILE" ]; then
    load_ports
    return 0
  fi
  SYSTEM_PORT="$(pick_port "$SYSTEM_PORT")"
  INTEGRATION_PORT="$(pick_port "$INTEGRATION_PORT")"
  GATEWAY_PORT="$(pick_port "$GATEWAY_PORT")"
  save_ports
  if [ "$SYSTEM_PORT" != "8081" ] || [ "$INTEGRATION_PORT" != "8088" ] || [ "$GATEWAY_PORT" != "8080" ]; then
    log "default ports unavailable (reserved by OS?); using system=$SYSTEM_PORT integration=$INTEGRATION_PORT gateway=$GATEWAY_PORT"
  fi
}

ensure_jars() {
  local missing=0 jar
  for jar in "$SYSTEM_JAR" "$INTEGRATION_JAR" "$GATEWAY_JAR"; do
    [ -f "$jar" ] || missing=1
  done
  if [ "$missing" -eq 0 ] && [ "${E2E_REBUILD:-0}" != "1" ]; then
    log "service jars present (set E2E_REBUILD=1 to force mvn package)"
    return 0
  fi
  log "building gateway, system, integration (first run takes ~1-2 min)..."
  mvn -pl schemaplexai-gateway,schemaplexai-system,schemaplexai-integration -am package \
    -DskipTests -B -ntp > "$LOG_DIR/build.log" 2>&1 \
    || die "maven build failed, see $LOG_DIR/build.log"
  for jar in "$SYSTEM_JAR" "$INTEGRATION_JAR" "$GATEWAY_JAR"; do
    [ -f "$jar" ] || die "missing jar after build: $jar"
  done
}

start_pg() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then
    pg_up || die "external postgres not reachable on 127.0.0.1:$PG_PORT"
    log "using external postgres on 127.0.0.1:$PG_PORT"
    return 0
  fi
  if pg_up; then
    log "postgres already running on 127.0.0.1:$PG_PORT"
    return 0
  fi
  [ -d "$PG_DATA" ] || die "PG_DATA not found: $PG_DATA"
  [ -f "$PG_PASSWORD_FILE" ] || die "PG_PASSWORD_FILE not found: $PG_PASSWORD_FILE"
  log "starting postgres ($PG_DATA) on 127.0.0.1:$PG_PORT"
  "$PG_CTL" -D "$PG_DATA" -l "$LOG_DIR/pg.log" -w -t 60 start >> "$LOG_DIR/pg-ctl.out" 2>&1 \
    || die "postgres failed to start, see $LOG_DIR/pg.log"
  touch "$RUNTIME_DIR/pg.started"
}

start_redis() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then
    redis_up || die "external redis not reachable on 127.0.0.1:$REDIS_PORT"
    log "using external redis on 127.0.0.1:$REDIS_PORT"
    return 0
  fi
  if redis_up; then
    log "redis already running on 127.0.0.1:$REDIS_PORT"
    return 0
  fi
  local redis_bin="${REDIS_BIN:-$(command -v redis-server || true)}"
  [ -n "$redis_bin" ] || die "redis-server not found on PATH; set REDIS_BIN"
  log "starting redis on 127.0.0.1:$REDIS_PORT"
  "$redis_bin" --port "$REDIS_PORT" --save "" --appendonly no --daemonize yes \
    >> "$LOG_DIR/redis.out" 2>&1 || die "redis failed to start, see $LOG_DIR/redis.out"
  touch "$RUNTIME_DIR/redis.started"
  local i
  for i in $(seq 1 20); do
    redis_up && return 0
    sleep 0.5
  done
  die "redis did not answer on 127.0.0.1:$REDIS_PORT"
}

seed_data() {
  log "seeding fixture rows (ids 910001)"
  PGPASSWORD="$(db_password)" "$PSQL" -h 127.0.0.1 -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
    -v ON_ERROR_STOP=1 -q <<'SQL'
BEGIN;
DELETE FROM sf_agent_execution_snapshot WHERE id = 910001 OR execution_id = 910001;
DELETE FROM sf_agent_execution_log WHERE id = 910001 OR execution_id = 910001;
DELETE FROM sf_agent_execution WHERE id = 910001;
DELETE FROM sf_user WHERE id = 910001;
DELETE FROM sf_tenant WHERE id = 910001;
INSERT INTO sf_tenant (id, name, code, status, deleted)
VALUES (910001, 'E2E Cross-Layer Tenant', 'E2E_CROSS_910001', 'ACTIVE', 0);
-- BCrypt (cost 10) hash of the fixture password "bcrypt"
INSERT INTO sf_user (id, tenant_id, username, password, email, status, deleted)
VALUES (910001, 910001, 'e2e_amber_user', '$2b$10$qOX24uAoqRGuar4tsmnXDe8a2pz7Ba3e1orG2Nfu97k05jU/XeIBa', 'e2e@example.test', '1', 0);
INSERT INTO sf_agent_execution (id, tenant_id, agent_id, conversation_id, state, completed_at, deleted)
VALUES (910001, 910001, 910001, 'e2e-cross-layer-910001', 'COMPLETED', CURRENT_TIMESTAMP, 0);
INSERT INTO sf_agent_execution_log (id, tenant_id, execution_id, state, message, deleted)
VALUES (910001, 910001, 910001, 'COMPLETED', 'E2E cross-layer export completed', 0);
INSERT INTO sf_agent_execution_snapshot (id, tenant_id, execution_id, snapshot_json, deleted)
VALUES (910001, 910001, 910001, '{"status":"e2e-amber-export-ok","executionId":910001}', 0);
COMMIT;
SQL
}

cleanup_data() {
  rm -rf "$AMBER_ROOT"
  if [ "$EXTERNAL_INFRA" != "1" ] && [ ! -f "$PG_PASSWORD_FILE" ]; then return 0; fi
  if pg_up; then
    log "removing fixture rows (ids 910001)"
    PGPASSWORD="$(db_password)" "$PSQL" -h 127.0.0.1 -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
      -v ON_ERROR_STOP=1 -q <<'SQL'
DELETE FROM sf_agent_execution_snapshot WHERE id = 910001 OR execution_id = 910001;
DELETE FROM sf_agent_execution_log WHERE id = 910001 OR execution_id = 910001;
DELETE FROM sf_agent_execution WHERE id = 910001;
DELETE FROM sf_user WHERE id = 910001;
DELETE FROM sf_tenant WHERE id = 910001;
SQL
  fi
}

launch_service() {
  local name="$1" port="$2" jar="$3"
  shift 3
  if http_up "$port"; then
    log "$name already listening on :$port"
    return 0
  fi
  log "starting $name on :$port"
  nohup java -jar "$jar" "$@" > "$LOG_DIR/$name.log" 2>&1 &
  echo $! > "$PID_DIR/$name.pid"
}

wait_service() {
  local name="$1" port="$2" pid_file="$PID_DIR/$1.pid" i
  for i in $(seq 1 "${E2E_START_TIMEOUT:-90}"); do
    if http_up "$port"; then
      log "$name ready on :$port"
      return 0
    fi
    if [ -f "$pid_file" ] && ! kill -0 "$(cat "$pid_file")" 2>/dev/null; then
      log "$name exited during startup; last log lines:"
      tail -n 30 "$LOG_DIR/$name.log" >&2 || true
      rm -f "$pid_file"
      return 1
    fi
    sleep 1
  done
  log "$name did not become ready on :$port; last log lines:"
  tail -n 30 "$LOG_DIR/$name.log" >&2 || true
  return 1
}

start_services() {
  local password
  password="$(db_password)"
  export DB_HOST=127.0.0.1 DB_PORT="$PG_PORT" DB_USERNAME="$PG_USER" DB_PASSWORD="$password"
  export REDIS_HOST=127.0.0.1 REDIS_PORT="$REDIS_PORT"
  mkdir -p "$AMBER_ROOT"

  launch_service system "$SYSTEM_PORT" "$SYSTEM_JAR" "--server.port=${SYSTEM_PORT}"
  # integration has no datasource in application.yml; inject it (see PR body).
  launch_service integration "$INTEGRATION_PORT" "$INTEGRATION_JAR" \
    "--server.port=${INTEGRATION_PORT}" \
    "--spring.datasource.url=jdbc:postgresql://127.0.0.1:${PG_PORT}/${PG_DB}" \
    "--spring.datasource.username=${PG_USER}" \
    "--spring.datasource.password=${password}" \
    "--spring.datasource.driver-class-name=org.postgresql.Driver" \
    "--amber.workspace-root=${AMBER_ROOT}"
  if [ "$SYSTEM_PORT" != "8081" ] || [ "$INTEGRATION_PORT" != "8088" ] || [ "$GATEWAY_PORT" != "8080" ]; then
    # Spring Boot cannot override individual indices of a YAML list from CLI
    # args (the whole routes list must come from one source); materialize the
    # gateway config with the selected ports instead.
    local gateway_config="$RUNTIME_DIR/gateway-application.yml"
    sed -e "s/^  port: 8080$/  port: ${GATEWAY_PORT}/" \
      -e "s#http://localhost:8081#http://localhost:${SYSTEM_PORT}#g" \
      -e "s#http://localhost:8088#http://localhost:${INTEGRATION_PORT}#g" \
      schemaplexai-gateway/src/main/resources/application.yml > "$gateway_config"
    launch_service gateway "$GATEWAY_PORT" "$GATEWAY_JAR" \
      "--spring.config.location=file:${gateway_config}"
  else
    launch_service gateway "$GATEWAY_PORT" "$GATEWAY_JAR"
  fi

  wait_service system "$SYSTEM_PORT"
  wait_service integration "$INTEGRATION_PORT"
  wait_service gateway "$GATEWAY_PORT"
}

stop_service() {
  local name="$1" pid_file="$PID_DIR/$1.pid" pid i
  [ -f "$pid_file" ] || return 0
  pid="$(tr -d '\r\n' < "$pid_file")"
  if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
    log "stopping $name (pid $pid)"
    kill "$pid" 2>/dev/null || true
    for i in $(seq 1 15); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 0.5
    done
    if kill -0 "$pid" 2>/dev/null; then
      kill -9 "$pid" 2>/dev/null || true
    fi
  fi
  rm -f "$pid_file"
}

stop_redis() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then return 0; fi
  if [ -f "$RUNTIME_DIR/redis.started" ]; then
    if redis_up; then
      log "stopping redis"
      redis-cli -p "$REDIS_PORT" shutdown nosave >/dev/null 2>&1 || true
    fi
    rm -f "$RUNTIME_DIR/redis.started"
  fi
}

stop_pg() {
  if [ "$EXTERNAL_INFRA" = "1" ]; then return 0; fi
  if [ -f "$RUNTIME_DIR/pg.started" ]; then
    if pg_up; then
      log "stopping postgres"
      "$PG_CTL" -D "$PG_DATA" -m fast -w -t 60 stop >> "$LOG_DIR/pg-ctl.out" 2>&1 || true
    fi
    rm -f "$RUNTIME_DIR/pg.started"
  fi
}

cmd_up() {
  mkdir -p "$LOG_DIR" "$PID_DIR" "$AMBER_ROOT"
  resolve_ports
  ensure_jars
  start_pg
  start_redis
  seed_data
  start_services
  log "environment ready. Run the spec:"
  log "  cd schemaplexai-ui && NO_PROXY=localhost,127.0.0.1,::1 no_proxy=localhost,127.0.0.1,::1 E2E_CROSS_LAYER=1 E2E_CROSS_LAYER_GATEWAY_URL=http://localhost:${GATEWAY_PORT} npx playwright test e2e/cross-layer-amber-export.spec.ts"
  log "  (NO_PROXY avoids Playwright's webServer probe being sent through a local HTTP proxy)"
}

cmd_down() {
  load_ports
  stop_service gateway
  stop_service integration
  stop_service system
  cleanup_data
  stop_redis
  stop_pg
  rm -f "$PORTS_FILE"
  log "environment stopped"
}

cmd_status() {
  load_ports
  local pg_state="down" redis_state="down"
  pg_up && pg_state="up"
  redis_up && redis_state="up"
  printf 'postgres    : %s :%s (%s)\n' "$pg_state" "$PG_PORT" "$PG_DATA"
  printf 'redis       : %s :%s\n' "$redis_state" "$REDIS_PORT"
  local entry name port state
  for entry in "system:$SYSTEM_PORT" "integration:$INTEGRATION_PORT" "gateway:$GATEWAY_PORT"; do
    name="${entry%%:*}"
    port="${entry##*:}"
    state="down"
    http_up "$port" && state="up"
    printf '%-11s : %s :%s\n' "$name" "$state" "$port"
  done
}

case "${1:-}" in
  up) cmd_up ;;
  down) cmd_down ;;
  status) cmd_status ;;
  *) die "usage: $0 {up|down|status}" ;;
esac
