#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_jdk "$javac" "$java"
mkdir -p build
work="$(mktemp -d build/test.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
src=ndash/src/main/java/one/ndash
suites=(PerformanceTelemetryTest NDashSettingsTest CustomLookTest RpmRedlineTest NDashLogTest GForceTest AccelerationTimerTest
        DashboardLayoutTest RunReviewTest BoostReferenceTest SignalHealthTest TemperatureSamplesTest
        FactoryGetterTest ShiftLightTest ShiftPatternTest ConfirmedSelectorTest DctSelectorPreviewTest GearFeedbackTest ManualGearCaptureTest
        GearUsbExportTest LiveGraphWindowTest GraphViewportTest OctaneEvidenceTest)
inputs=()
for suite in "${suites[@]}"; do inputs+=("tests/$suite.java"); done
"$javac" -encoding UTF-8 --release 8 -d "$work" \
    "$src"/{PerformanceTelemetry,PerformanceHistory,DashboardUnits,DashboardTheme,DashboardPalette,CustomLook,RpmRedline,Timeline,SessionLog,Recording,GForceSignal,AccelerationTimer,DashboardLayout,RunHistory,TraceAlignment,BoostReference,SignalHealth,TemperatureSamples,FactoryGetter,ShiftLight,ShiftPattern,ConfirmedDctSelector,DctSelectorPreview,GearFeedback,ManualGearCapture,OctaneEvidence,GearReportStore,GearUsbExport,LiveGraphWindow,GraphViewport,DashTime}.java \
    "${inputs[@]}"
for suite in "${suites[@]}"; do "$java" -cp "$work" "one.ndash.$suite"; done
printf 'PASS: %s NDash JVM suites.\n' "${#suites[@]}"
