#!/usr/bin/env bash
# COGNARA performance red lines: no entrance stagger delaying clicks.
set -u
cd "$(dirname "$0")/.." || exit 2
UI=app/src/main/java/com/cognara/app/ui
fail=0
echo "== stagger / entrance delay =="
if grep -rnE 'delay\(\s*\(?\s*index' "$UI" --include='*.kt' 2>/dev/null; then
  echo "FAIL: entrance stagger delay found"; fail=1
fi
echo "== transition delayMillis in UI =="
if grep -rn 'delayMillis' "$UI" --include='*.kt' 2>/dev/null; then
  echo "FAIL: transition delayMillis found"; fail=1
fi
if [ "$fail" -ne 0 ]; then echo "perf-check: FAILED"; exit 1; fi
echo "perf-check: OK"
