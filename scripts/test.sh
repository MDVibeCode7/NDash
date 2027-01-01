#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_jdk "$javac" "$java"
mkdir -p build
work="$(mktemp -d build/test.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
src=ndash/src/main/java/one/ndash
suites=(ObdModeTest ObdProtocolTest ObdLinkTest ObdSessionTest InstrumentStyleTest LivePollPaceTest PerformanceTelemetryTest NDashSettingsTest CustomLookTest RpmRedlineTest NDashLogTest GForceTest AccelerationTimerTest
        DashboardLayoutTest RunReviewTest BoostReferenceTest SignalHealthTest FeedHealthTest PassengerTest VolunteerHealthTest DeepInventoryTest AdvancedV9Test AdvancedV8Test AdvancedV7Test AdvancedV6Test AdvancedV5Test AdvancedV4Test AdvancedV3Test AdvancedV2Test TemperatureSamplesTest
        FactoryGetterTest ParkingBrakeLampTest ShiftLightTest ShiftPatternTest ConfirmedSelectorTest DctSelectorPreviewTest GearFeedbackTest ManualGearCaptureTest
        GearUsbExportTest SupportAttachmentsTest LiveGraphWindowTest GraphViewportTest OctaneEvidenceTest ShiftLabTest
        GarageProfilesTest MyDashLayoutTest MyDashDraftTest MyDashDataTest SteeringVisualTest LookCodeTest DashPresetTest AdvancedLogTest DriveModeLinkTest RadioSnapshotTest RpmTributeTest DashboardPagesTest NemesisDisplayTest DashboardSnapshotTest PackageGroupTest)
suites+=(ReportContractTest VehicleProfileContractTest UsbContractTest SubscriptionContractTest AdvancedV10Test)
inputs=()
for suite in "${suites[@]}"; do inputs+=("tests/$suite.java"); done
"$javac" -encoding UTF-8 --release 8 -d "$work" \
    "$src"/{ObdMode,ObdGauges,ObdProtocol,ObdLink,ObdSession,ObdSample,ObdTarget,LivePollPace,FeedRecovery,PerformanceTelemetry,PerformanceHistory,DashboardUnits,DashboardTheme,InstrumentStyle,AppTheme,InstrumentLayout,StudioLayout,DashboardPalette,CustomLook,RpmRedline,Timeline,SessionLog,Recording,GForceSignal,AccelerationTimer,DashboardLayout,RunHistory,TraceAlignment,BoostReference,SignalHealth,FeedHealth,TemperatureSamples,FactoryGetter,ParkingBrakeLamp,ShiftLight,ShiftPattern,ShiftLab,ConfirmedDctSelector,DctSelectorPreview,GearFeedback,ManualGearCapture,OctaneEvidence,GearReportStore,GearUsbExport,SupportAttachments,LiveGraphWindow,GraphViewport,DashTime,GarageProfiles,MyDashLayout,MyDashDraft,MyDashData,SteeringVisual,LookCode,DashPreset,SignalInventory,VehicleDiscovery,HscanEvidence,PacketChanges,DeepInventory,SignalActivity,ComparisonEvidence,CaptureCandidates,CaptureCoverage,CaptureEvidence,UnifiedEvidence,AdvancedTrace,VolunteerHealth,AdvancedLog,DriveModeLink,RadioSnapshot,RpmTribute,DashboardPages,NemesisDisplay,DashboardSnapshot}.java \
    "$src"/{DiagReport,DiagSurvey,ListenerEvidence,SubscriptionContract,VehicleProfile}.java \
    "${inputs[@]}"
for suite in "${suites[@]}"; do
    case "$suite" in
        ReportContractTest|VehicleProfileContractTest|UsbContractTest)
            mkdir "$work/$suite"
            "$java" -cp "$work" "one.ndash.$suite" "$work/$suite" ;;
        *) "$java" -cp "$work" "one.ndash.$suite" ;;
    esac
done
printf 'PASS: %s NDash JVM suites.\n' "${#suites[@]}"
bash scripts/test-receiver.sh

# The V10 Binder stand-ins are separate from the normal battery and OBD service fixtures.
mkdir "$work/v10"
"$javac" -encoding UTF-8 --release 8 -d "$work/v10" \
    -sourcepath tests/v10:tests/receiver:ndash/src/main/java:ndash/src/compile-stubs/java \
    "$src/BcmSurvey.java" tests/v10/BcmSurveyTest.java tests/receiver/AdvancedV10ReceiverTest.java
"$java" -cp "$work/v10" one.ndash.AdvancedV10ReceiverTest
for scenario in open pending denied wrong absent uncertain; do
    "$java" -cp "$work/v10" one.ndash.BcmSurveyTest "$scenario"
done
python3 -B tests/test_advanced_safety.py
python3 -B tests/test_unified_logs.py
