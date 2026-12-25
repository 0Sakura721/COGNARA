#!/usr/bin/env bash
# COGNARA quality guards. Text-only; exit 1 on violations.
set -u
cd "$(dirname "$0")/.." || exit 2
fail=0

echo "== 1. no web-view anywhere in app sources =="
if grep -rniE 'webview|android\.webkit' app/src --include='*.kt' --include='*.xml' --include='*.kts'; then
  echo "FAIL: web-view reference found"; fail=1
fi
if grep -rniE 'webview' build.gradle.kts settings.gradle.kts app/build.gradle.kts gradle/libs.versions.toml; then
  echo "FAIL: web-view in build files"; fail=1
fi

echo "== 2. no leftover PLENARA naming =="
if grep -rni 'plenara' app/src README.md CHANGELOG.md PLAN.md build.gradle.kts settings.gradle.kts app/build.gradle.kts gradle .github 2>/dev/null | grep -viE '同 PLENARA|PLENARA 同款|PLENARA 路线|PLENARA 同|mirrors PLENARA|like PLENARA'; then
  echo "FAIL: PLENARA leftover found"; fail=1
fi

echo "== 3. no single-char IconChip =="
if grep -rnE '\bIconChip\b' app/src --include='*.kt'; then
  echo "FAIL: IconChip found"; fail=1
fi

echo "== 4. no hardcoded secrets =="
if grep -rnE 'sk-[A-Za-z0-9]{16,}' app/src --include='*.kt'; then
  echo "FAIL: hardcoded secret found"; fail=1
fi

echo "== 5. package name consistency =="
bad=$(grep -rl '^package ' app/src/main/java --include='*.kt' | xargs grep -L '^package com\.cognara\.app' || true)
if [ -n "$bad" ]; then echo "FAIL: wrong package in: $bad"; fail=1; fi

if [ "$fail" -ne 0 ]; then echo "quality-check: FAILED"; exit 1; fi
echo "quality-check: OK"
