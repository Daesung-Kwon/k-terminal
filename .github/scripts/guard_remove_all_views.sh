#!/usr/bin/env bash
# Android 7 hot-path UI guard: detect new removeAllViews() inflow.
# Existing non-hot-path call sites are allowlisted so the current tree stays green.
set -euo pipefail

ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT"

HOT_PATH_FILES=(
  "android/app/src/main/java/com/kterminal/app/CandleChartView.kt"
  "android/app/src/main/java/com/kterminal/app/LineChartView.kt"
  "android/app/src/main/java/com/kterminal/app/SparklineView.kt"
  "android/app/src/main/java/com/kterminal/app/QuoteAdapter.kt"
  "android/app/src/main/java/com/kterminal/app/MainActivity.kt"
)

ALLOWLIST_FILES=(
  "android/app/src/main/java/com/kterminal/app/AlertStore.kt"
  "android/app/src/main/java/com/kterminal/app/DetailActivity.kt"
)

is_allowed() {
  local path="$1"
  local allowed
  for allowed in "${ALLOWLIST_FILES[@]}"; do
    if [[ "$path" == "$allowed" ]]; then
      return 0
    fi
  done
  return 1
}

fail=0

for path in "${HOT_PATH_FILES[@]}"; do
  if [[ -f "$path" ]] && grep -n -F -- 'removeAllViews(' "$path"; then
    echo "Hot-path UI must not call removeAllViews(): $path" >&2
    fail=1
  fi
done

while IFS= read -r path; do
  if grep -q -F -- 'removeAllViews(' "$path"; then
    if is_allowed "$path"; then
      continue
    fi
    echo "New removeAllViews() inflow outside allowlist: $path" >&2
    grep -n -F -- 'removeAllViews(' "$path" >&2 || true
    fail=1
  fi
done < <(git ls-files -- 'android/**/*.kt' 'android/**/*.java')

if [[ "$fail" -ne 0 ]]; then
  exit 1
fi

echo "removeAllViews guard passed: hot-path UI clean, existing allowlist unchanged."
