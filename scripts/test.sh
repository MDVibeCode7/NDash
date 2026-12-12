#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_jdk "$javac" "$java"
mkdir -p build
work="$(mktemp -d build/test.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
src=ndash/src/main/java/one/ndash
suites=(PerformanceTelemetryTest NDashSettingsTest NDashLogTest GForceTest AccelerationTimerTest
        DashboardLayoutTest RunReviewTest BoostReferenceTest SignalHealthTest TemperatureSamplesTest
        FactoryGetterTest ShiftLightTest ShiftPatternTest ConfirmedSelectorTest GearFeedbackTest GearUsbExportTest)
inputs=()
for suite in "${suites[@]}"; do inputs+=("tests/$suite.java"); done
"$javac" -encoding UTF-8 --release 8 -d "$work" \
    "$src"/{PerformanceTelemetry,PerformanceHistory,DashboardUnits,DashboardTheme,Timeline,SessionLog,Recording,GForceSignal,AccelerationTimer,DashboardLayout,RunHistory,TraceAlignment,BoostReference,SignalHealth,TemperatureSamples,FactoryGetter,ShiftLight,ShiftPattern,ConfirmedDctSelector,GearFeedback,GearUsbExport}.java \
    "${inputs[@]}"
for suite in "${suites[@]}"; do "$java" -cp "$work" "one.ndash.$suite"; done
printf 'PASS: %s NDash JVM suites.\n' "${#suites[@]}"
