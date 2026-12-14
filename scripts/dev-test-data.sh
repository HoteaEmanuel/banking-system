#!/usr/bin/env bash
# Helpers for hand-testing the UI against the seeded dev users (run scripts/seed-dev-data.sh first).
#
#   scripts/dev-test-data.sh accounts   list every seeded user's accounts, numbers and balances (recipients to send to)
#   scripts/dev-test-data.sh pending    start a transfer from Alice that fraud-service holds for a one-time code, print the code
#   scripts/dev-test-data.sh otp        print recent one-time codes from the notification-service log
#
# The "email" is only a log line in dev: the code appears in .run/logs/notification-service.log and is valid for 5 minutes.
# DEVELOPMENT ONLY.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GATEWAY="${GATEWAY:-http://localhost:8080}"
PASSWORD="Dev-Password-1"
JAR="$(mktemp)"; trap 'rm -f "$JAR"' EXIT
LOG="$ROOT/.run/logs/notification-service.log"

login() { curl -s --max-time 20 -o /dev/null -c "$JAR" -H 'Content-Type: application/json' -X POST "$GATEWAY/api/v1/auth/login" -d "{\"email\":\"$1\",\"password\":\"$PASSWORD\"}"; }
mine() { curl -sf --max-time 20 -b "$JAR" "$GATEWAY/api/v1/accounts/mine?size=50"; }

otps() { # prints: time, transaction id, code
  grep -a "Generating otp notification\|Your OTP is" "$LOG" | tail -$(( ${1:-6} * 2 )) | awk '
    /Generating otp/ { tx=$NF; t=substr($1,12,8) }
    /Your OTP is/    { match($0,/Your OTP is: [0-9]+/); print t, tx, substr($0,RSTART+13,RLENGTH-13) }'
}

case "${1:-}" in
  accounts)
    printf '%-22s %-14s %-14s %s\n' USER TYPE ACCOUNT BALANCE
    for u in alice bob carol; do
      login "$u@example.com"
      mine | jq -r --arg u "$u@example.com" '.content[] | [$u, .accountType, .accountNumber, .balance] | @tsv' | awk -F'\t' '{printf "%-22s %-14s %-14s %s\n",$1,$2,$3,$4}'
    done
    echo; echo "Log in as any user above with password '$PASSWORD'. Send between users using the ACCOUNT numbers."
    echo "Fraud rules: more than 3 transfers/minute from one account, or over 80% of the balance (and >= 100), needs a code."
    ;;
  pending)
    login alice@example.com
    from=$(mine | jq -r '[.content[] | select(.accountType=="CURRENT" and .accountStatus=="ACTIVE")] | sort_by(-.balance)[0] | "\(.accountNumber) \(.balance)"')
    read -r acct bal <<<"$from"
    to=$(login bob@example.com; mine | jq -r '[.content[] | select(.accountType=="SAVING")][0].accountNumber')
    login alice@example.com
    amount=$(awk -v b="$bal" 'BEGIN{printf "%d", b*0.9}')
    [[ "$amount" -ge 100 ]] || { echo "Alice's richest CURRENT account only has $bal; need at least ~112 for the rule to trigger. Top it up first." >&2; exit 1; }
    resp=$(curl -s --max-time 30 -b "$JAR" -H 'Content-Type: application/json' -w ' [%{http_code}]' -X POST "$GATEWAY/api/v1/transactions" \
      -d "{\"senderAccountNumber\":\"$acct\",\"receiverAccountNumber\":\"$to\",\"amount\":$amount,\"description\":\"Needs a code\"}")
    [[ "$resp" == *"[201]" ]] || { echo "failed: $resp" >&2; exit 1; }
    echo "Sent $amount from Alice ($acct) to Bob ($to). Waiting for the fraud check..."
    sleep 4
    otps 1 || true
    echo "Open Transactions -> 'Needs a code' (or the banner on Alice's dashboard) and enter the code. Valid 5 minutes, ONE attempt."
    ;;
  otp) otps 6 ;;
  *) sed -n '2,9p' "$0"; exit 1 ;;
esac
