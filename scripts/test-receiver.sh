#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_jdk "$javac" "$java"
mkdir -p build
out="$(mktemp -d build/receiver.XXXXXX)"
trap 'rm -rf -- "$out"' EXIT
src=ndash/src/main/java/one/ndash
"$javac" -encoding UTF-8 --release 8 -d "$out" -sourcepath tests/receiver:ndash/src/main/java:ndash/src/compile-stubs/java \
  "$src/FactoryNModeFeed.java" "$src/PerformanceTelemetry.java" tests/receiver/RecoveryTest.java \
  tests/receiver/ModeResumeTest.java tests/receiver/BatteryChargeTest.java tests/receiver/ManualGearEstimateOrderTest.java \
  tests/receiver/LatePollAfterPower.java \
  tests/receiver/ManualGearFallbackTest.java tests/receiver/ObdAndroidTest.java
"$java" -cp "$out" one.ndash.ManualGearFallbackTest
"$java" -cp "$out" one.ndash.RecoveryTest
"$java" -cp "$out" one.ndash.ModeResumeTest
"$java" -cp "$out" one.ndash.BatteryChargeTest
"$java" -cp "$out" one.ndash.ManualGearEstimateOrderTest
"$java" -cp "$out" one.ndash.LatePollAfterPower
"$java" -cp "$out" one.ndash.ObdAndroidTest
