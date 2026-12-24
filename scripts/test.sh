#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_jdk "$javac" "$java"
mkdir -p build
work="$(mktemp -d build/test.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
src=ndash/src/main/java/one/ndash
suites=(LivePollPaceTest PerformanceTelemetryTest NDashSettingsTest CustomLookTest RpmRedlineTest NDashLogTest GForceTest AccelerationTimerTest
        DashboardLayoutTest RunReviewTest BoostReferenceTest SignalHealthTest FeedHealthTest PassengerTest VolunteerHealthTest DeepInventoryTest AdvancedV9Test AdvancedV8Test AdvancedV7Test AdvancedV6Test AdvancedV5Test AdvancedV4Test AdvancedV3Test AdvancedV2Test TemperatureSamplesTest
        FactoryGetterTest ParkingBrakeLampTest ShiftLightTest ShiftPatternTest ConfirmedSelectorTest DctSelectorPreviewTest GearFeedbackTest ManualGearCaptureTest
        GearUsbExportTest SupportAttachmentsTest LiveGraphWindowTest GraphViewportTest OctaneEvidenceTest ShiftLabTest
        GarageProfilesTest MyDashLayoutTest MyDashDraftTest MyDashDataTest SteeringVisualTest LookCodeTest DashPresetTest AdvancedLogTest DriveModeLinkTest RadioSnapshotTest RpmTributeTest DashboardPagesTest)
inputs=()
for suite in "${suites[@]}"; do inputs+=("tests/$suite.java"); done
"$javac" -encoding UTF-8 --release 8 -d "$work" \
    "$src"/{LivePollPace,FeedRecovery,PerformanceTelemetry,PerformanceHistory,DashboardUnits,DashboardTheme,DashboardPalette,CustomLook,RpmRedline,Timeline,SessionLog,Recording,GForceSignal,AccelerationTimer,DashboardLayout,RunHistory,TraceAlignment,BoostReference,SignalHealth,FeedHealth,TemperatureSamples,FactoryGetter,ParkingBrakeLamp,ShiftLight,ShiftPattern,ShiftLab,ConfirmedDctSelector,DctSelectorPreview,GearFeedback,ManualGearCapture,OctaneEvidence,GearReportStore,GearUsbExport,SupportAttachments,LiveGraphWindow,GraphViewport,DashTime,GarageProfiles,MyDashLayout,MyDashDraft,MyDashData,SteeringVisual,LookCode,DashPreset,SignalInventory,VehicleDiscovery,HscanEvidence,PacketChanges,DeepInventory,SignalActivity,ComparisonEvidence,CaptureCandidates,CaptureCoverage,CaptureEvidence,UnifiedEvidence,AdvancedTrace,VolunteerHealth,AdvancedLog,DriveModeLink,RadioSnapshot,RpmTribute,DashboardPages}.java \
    "${inputs[@]}"
for suite in "${suites[@]}"; do "$java" -cp "$work" "one.ndash.$suite"; done
printf 'PASS: %s NDash JVM suites.\n' "${#suites[@]}"
bash scripts/test-receiver.sh
