#!/usr/bin/env bash
# Seeds local development data through the gateway: a few customers, each with one or more accounts.
# Repeatable: users that already exist are reused, and a user who already has accounts is not given more.
#
#   scripts/seed-dev-data.sh                 # uses http://localhost:8080
#   GATEWAY=http://localhost:8080 scripts/seed-dev-data.sh
#
# Needs: infrastructure + auth-service, account-service and api-gateway running (scripts/dev.sh start).
# All seeded users share the password below. DEVELOPMENT ONLY: never run this against a real environment.
set -euo pipefail

GATEWAY="${GATEWAY:-http://localhost:8080}"
PASSWORD="Dev-Password-1"
JAR_DIR="$(mktemp -d)"
trap 'rm -rf "$JAR_DIR"' EXIT

# email | full name | phone | accounts as TYPE:INITIAL_DEPOSIT (comma separated)
USERS=(
  "alice@example.com|Alice Johnson|0711000001|SAVING:1000.00,CURRENT:500.00"
  "bob@example.com|Bob Williams|0711000002|SAVING:750.00,FIXED_DEPOSIT:2000.00"
  "carol@example.com|Carol Martinez|0711000003|CURRENT:1500.00"
)

status() { curl -s --max-time 20 -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' "$@"; }

for entry in "${USERS[@]}"; do
  IFS='|' read -r email name phone accounts <<<"$entry"
  jar="$JAR_DIR/$email.jar"

  code=$(status -X POST "$GATEWAY/api/v1/auth/register" \
    -d "{\"email\":\"$email\",\"password\":\"$PASSWORD\",\"fullName\":\"$name\"}")
  case "$code" in
    201) echo "user $email: created" ;;
    409) echo "user $email: already exists" ;;
    *)   echo "user $email: register failed (HTTP $code)" >&2; exit 1 ;;
  esac

  code=$(status -c "$jar" -X POST "$GATEWAY/api/v1/auth/login" -d "{\"email\":\"$email\",\"password\":\"$PASSWORD\"}")
  [[ "$code" == 200 ]] || { echo "user $email: login failed (HTTP $code), does the existing user have a different password?" >&2; exit 1; }

  existing=$(curl -s --max-time 20 -b "$jar" "$GATEWAY/api/v1/accounts/mine" | grep -o '"totalElements":[0-9]*' | head -1 | cut -d: -f2)
  if [[ "${existing:-0}" -gt 0 ]]; then
    echo "  already has $existing account(s), skipping"
    continue
  fi

  IFS=',' read -ra specs <<<"$accounts"
  for spec in "${specs[@]}"; do
    type="${spec%%:*}"; deposit="${spec##*:}"
    resp=$(curl -s --max-time 20 -b "$jar" -H 'Content-Type: application/json' -w ' [%{http_code}]' -X POST "$GATEWAY/api/v1/accounts" \
      -d "{\"accountHolderName\":\"$name\",\"email\":\"$email\",\"phone\":\"$phone\",\"initialDeposit\":$deposit,\"accountType\":\"$type\"}")
    [[ "$resp" == *"[201]" ]] || { echo "  account $type failed: $resp" >&2; exit 1; }
    number=$(grep -o '"accountNumber":"[0-9]*"' <<<"$resp" | cut -d'"' -f4)
    echo "  account $type $deposit -> $number"
  done
done

echo "Done. Log in with any seeded email and the password '$PASSWORD'."
