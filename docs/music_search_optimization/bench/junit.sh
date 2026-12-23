#!/usr/bin/env bash
# 在 run.sh 创建的目录旁隔离运行。只接受现有 JUnit Console Standalone 和依赖。
set -euo pipefail
root=$(cd "$1" && pwd -P)
repo=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
tmp=$(mktemp -d "$root/junit.XXXXXXXX")
echo "$tmp"
test -f "$JUNIT_JAR"
if [[ -n "${BENCH_CP:-}" ]]; then deps=$BENCH_CP; else deps=$(cat "$root/dependencies.txt"); fi
mkdir -p "$tmp/A" "$tmp/F/backend"
git -C "$repo" archive b69b37db53b9918242aeed0189d96b0c0b989829 backend/src backend/pom.xml | tar -xf - -C "$tmp/A"
cp -R "$repo/backend/src" "$repo/backend/pom.xml" "$tmp/F/backend/"
failed=0
for arm in F A; do
  cd "$tmp/$arm/backend"
  mkdir classes tests
  find src/main/java -name '*.java' | sed 's/.*/"&"/' > sources
  find src/test/java -name '*.java' | sed 's/.*/"&"/' > testsources
  javac --release 27 -encoding UTF-8 -proc:none -cp "$deps" -d classes @sources
  javac --release 27 -encoding UTF-8 -proc:none -cp "$PWD/classes:$deps" -d tests @testsources
  function run_suite {
    java --enable-native-access=ALL-UNNAMED -cp "$JUNIT_JAR:$PWD/tests:$PWD/classes:src/main/resources:src/test/resources:$deps" org.junit.platform.console.ConsoleLauncher execute --disable-ansi-colors --details=summary "$@"
  }
  if [[ $arm == F ]]; then
    run_suite --select-package com.neko.music.search --select-class com.neko.music.service.MusicSearchRankerTest \
      --select-class com.neko.music.handlers.MusicSearchHandlerTest --select-class com.neko.music.service.UserSearchHistoryServiceTest \
      --select-class com.neko.music.config.SystemSettingRegistryTest > "$tmp/targeted.log" 2>&1 || failed=1
    tail -14 "$tmp/targeted.log"
  fi
  run_suite --scan-class-path="$PWD/tests" > "$tmp/$arm.log" 2>&1 || failed=1
  tail -14 "$tmp/$arm.log"
done
exit "$failed"
