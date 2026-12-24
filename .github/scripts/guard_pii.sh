#!/usr/bin/env bash
# Tracked-file PII / legacy-repo guard.
# Patterns are assembled at runtime so this script itself does not store the raw tokens.
set -euo pipefail

ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT"

needles=()
needles+=("$(printf '%s-%s' 'Daesung' 'Kwon')")
needles+=("$(printf '%s%s' '@naver' '.com')")
needles+=("$(printf '%s%s' 'gmail' '.com')")
needles+=("$(printf '/%s/' 'Users')")
needles+=("$(printf '%b' '\uad8c\ub300\uc131')")

fail=0
for needle in "${needles[@]}"; do
  if git grep -I -n -F -- "$needle" -- .; then
    echo "PII/legacy guard failed: forbidden token found in tracked files." >&2
    fail=1
  fi
done

# Public Naver Finance API hosts remain allowed; they do not include the mailbox token.
if git grep -I -n -F -- 'stock.naver.com' -- . >/dev/null; then
  echo "stock.naver.com references are allowed."
fi

if [[ "$fail" -ne 0 ]]; then
  exit 1
fi

echo "PII/legacy guard passed: 0 forbidden tokens."
