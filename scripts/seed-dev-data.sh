#!/usr/bin/env bash
# Seeds local development data through the gateway: a few customers, each with one or more accounts.
# Repeatable: users that already exist are reused, and a user who already has accounts is not given more.
#
#   scripts/seed-dev-data.sh                 # uses http://localhost:8080
#   GATEWAY=http://localhost:8080 scripts/seed-dev-data.sh
#
# Needs: infrastructure + auth-service, account-service and api-gateway running (scripts/dev.sh start).
# For the admin screens you also need an admin: start auth-service with a bootstrap admin, e.g.
#   AUTH_ADMIN_EMAIL=admin@example.com AUTH_ADMIN_PASSWORD=Dev-Password-1 scripts/dev.sh restart auth-service
# (it is created at startup if that email is not registered yet; log in with those credentials).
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

# ---- Transactions -------------------------------------------------------------------------------
# Goes through the real transfer flow, so the fraud rules decide the outcome (balances move, notifications fire).
# Rules in fraud-service: max 3 transfers/minute per account, amount over 80% of the balance (and >= 100) needs an OTP.
# A transfer whose description the sender already used is skipped, so re-running does not pile up transfers.

login() { curl -s --max-time 20 -o /dev/null -c "$JAR_DIR/$1.jar" -H 'Content-Type: application/json' -X POST "$GATEWAY/api/v1/auth/login" -d "{\"email\":\"$1\",\"password\":\"$PASSWORD\"}"; }
# account number of a user's richest active account of the given type
acct() { curl -s --max-time 20 -b "$JAR_DIR/$1.jar" "$GATEWAY/api/v1/accounts/mine?size=50" | jq -r --arg t "$2" '[.content[] | select(.accountType==$t and .accountStatus=="ACTIVE")] | sort_by(-.balance)[0].accountNumber'; }
# Has this sender already sent a transfer with this description? Fails (non-zero) unless the response is a JSON array,
# so a down transaction-service is not mistaken for "no history".
already_sent() { curl -sf --max-time 20 -b "$JAR_DIR/$1.jar" "$GATEWAY/api/v1/transactions/account/$2" | jq -e --arg a "$2" --arg d "$3" 'if type=="array" then any(.[]; .senderAccountNumber==$a and .description==$d) else empty end' >/dev/null; r=${PIPESTATUS[1]}; return $r; }

# sender email | sender type | receiver email | receiver type | amount | description
TRANSFERS=(
  "alice@example.com|CURRENT|bob@example.com|SAVING|25.00|Rent share"
  "alice@example.com|CURRENT|carol@example.com|CURRENT|12.50|Coffee"
  "bob@example.com|SAVING|alice@example.com|CURRENT|60.00|Concert tickets"
  "carol@example.com|CURRENT|alice@example.com|CURRENT|120.00|Groceries"
  "bob@example.com|SAVING|carol@example.com|CURRENT|45.00|Birthday gift"
  "alice@example.com|SAVING|carol@example.com|CURRENT|950.00|Laptop"
)

for e in alice bob carol; do login "$e@example.com"; done
for t in "${TRANSFERS[@]}"; do
  IFS='|' read -r se st re rt amount desc <<<"$t"
  from=$(acct "$se" "$st"); to=$(acct "$re" "$rt")
  [[ -n "$from" && "$from" != null && -n "$to" && "$to" != null ]] || { echo "transfer '$desc': account not found" >&2; continue; }
  if already_sent "$se" "$from" "$desc"; then echo "transfer '$desc': already sent, skipping"; continue
  else rc=$?; [[ $rc -eq 1 ]] || { echo "transactions: cannot read history for $from (is transaction-service up?)" >&2; exit 1; }; fi
  resp=$(curl -s --max-time 30 -b "$JAR_DIR/$se.jar" -H 'Content-Type: application/json' -w ' [%{http_code}]' -X POST "$GATEWAY/api/v1/transactions" \
    -d "{\"senderAccountNumber\":\"$from\",\"receiverAccountNumber\":\"$to\",\"amount\":$amount,\"description\":\"$desc\"}")
  [[ "$resp" == *"[201]" || "$resp" == *"[200]" ]] && echo "transfer '$desc' $amount: sent" || echo "transfer '$desc' failed: $resp" >&2
  sleep 1
done
echo "(transfers settle asynchronously through Kafka; the 950.00 Laptop transfer should end up PENDING_VERIFICATION)"

echo "Done. Log in with any seeded email and the password '$PASSWORD'."
