#!/usr/bin/env bash
# Starts the banking-system services as plain JVMs with small, fixed memory caps.
# Much lighter than `mvnw spring-boot:run` (which runs a Maven JVM next to every app JVM).
#
#   scripts/dev.sh build            build the jars (skips tests)
#   scripts/dev.sh start [svc...]   start all services (or only the named ones); builds if jars are missing
#   scripts/dev.sh stop [svc...]    stop them
#   scripts/dev.sh restart [svc...] stop + start
#   scripts/dev.sh status           show what is running and how much memory each uses
#   scripts/dev.sh logs <svc>       follow a service's log
#
# Needs the infrastructure first:  docker compose up -d --wait
# Heap cap per service can be overridden:  HEAP=384m scripts/dev.sh start

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_DIR="$ROOT/.run"
LOG_DIR="$RUN_DIR/logs"
HEAP="${HEAP:-256m}"

# Start order matters a little: the gateway last, so its routes have somewhere to go.
ALL_SERVICES=(auth-service account-service transaction-service fraud-service notification-service payment-service api-gateway)
declare -A PORTS=(
  [api-gateway]=8080 [account-service]=8081 [transaction-service]=8082
  [notification-service]=8083 [fraud-service]=8084 [payment-service]=8085 [auth-service]=8087
)

# -Xmx caps the heap; the other flags keep the non-heap part small too.
jvm_flags() {
  echo "-Xms64m -Xmx${HEAP} -XX:+UseSerialGC -XX:MaxMetaspaceSize=192m -XX:ReservedCodeCacheSize=64m -Xss512k -XX:TieredStopAtLevel=1"
}

jar_of() { ls "$ROOT/$1"/target/"$1"-*.jar 2>/dev/null | grep -v '\.original$' | head -1; }
pid_file() { echo "$RUN_DIR/$1.pid"; }
is_running() { local f; f="$(pid_file "$1")"; [[ -f "$f" ]] && kill -0 "$(cat "$f")" 2>/dev/null; }

services_or_all() { if [[ $# -gt 0 ]]; then echo "$@"; else echo "${ALL_SERVICES[@]}"; fi; }

cmd_build() {
  echo "Building jars (tests skipped)..."
  (cd "$ROOT" && ./mvnw -q -DskipTests package)
  echo "Done."
}

start_one() {
  local svc="$1" jar
  if is_running "$svc"; then echo "  $svc already running (pid $(cat "$(pid_file "$svc")"))"; return; fi
  jar="$(jar_of "$svc")"
  if [[ -z "$jar" ]]; then echo "  $svc: no jar found, run '$0 build' first" >&2; return 1; fi
  # Run from the repo root so payment-service finds ./payment-service/.env
  # shellcheck disable=SC2046
  (
    cd "$ROOT"
    nohup java $(jvm_flags) -jar "$jar" >"$LOG_DIR/$svc.log" 2>&1 &
    echo $! >"$(pid_file "$svc")"
  )
  echo "  $svc starting on :${PORTS[$svc]} (pid $(cat "$(pid_file "$svc")"), heap ${HEAP})"
}

stop_one() {
  local svc="$1" pid
  if ! is_running "$svc"; then rm -f "$(pid_file "$svc")"; echo "  $svc not running"; return; fi
  pid="$(cat "$(pid_file "$svc")")"
  pkill -P "$pid" 2>/dev/null || true
  kill "$pid" 2>/dev/null || true
  for _ in $(seq 1 20); do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
  kill -0 "$pid" 2>/dev/null && kill -9 "$pid"
  rm -f "$(pid_file "$svc")"
  echo "  $svc stopped"
}

cmd_start() {
  mkdir -p "$LOG_DIR"
  local svcs; read -ra svcs <<<"$(services_or_all "$@")"
  for s in "${svcs[@]}"; do [[ -n "${PORTS[$s]:-}" ]] || { echo "Unknown service: $s" >&2; exit 1; }; done
  for s in "${svcs[@]}"; do [[ -n "$(jar_of "$s")" ]] || { cmd_build; break; }; done
  for s in "${svcs[@]}"; do start_one "$s"; done
  echo "Logs: $LOG_DIR/<service>.log   (scripts/dev.sh status, scripts/dev.sh logs <service>)"
}

cmd_stop() {
  local svcs; read -ra svcs <<<"$(services_or_all "$@")"
  for s in "${svcs[@]}"; do stop_one "$s"; done
}

cmd_status() {
  printf '%-22s %-6s %-9s %s\n' SERVICE PORT STATE RSS
  local total=0 rss
  for s in "${ALL_SERVICES[@]}"; do
    if is_running "$s"; then
      rss=$(( $(ps -o rss= -p "$(cat "$(pid_file "$s")")") / 1024 )); total=$((total + rss))
      printf '%-22s %-6s %-9s %s MB\n' "$s" "${PORTS[$s]}" running "$rss"
    else
      printf '%-22s %-6s %-9s -\n' "$s" "${PORTS[$s]}" stopped
    fi
  done
  echo "Total: ${total} MB"
}

cmd_logs() { [[ $# -eq 1 ]] || { echo "usage: $0 logs <service>" >&2; exit 1; }; tail -n 100 -f "$LOG_DIR/$1.log"; }

case "${1:-}" in
  build)   cmd_build ;;
  start)   shift; cmd_start "$@" ;;
  stop)    shift; cmd_stop "$@" ;;
  restart) shift; cmd_stop "$@"; cmd_start "$@" ;;
  status)  cmd_status ;;
  logs)    shift; cmd_logs "$@" ;;
  *) sed -n '2,13p' "${BASH_SOURCE[0]}"; exit 1 ;;
esac
