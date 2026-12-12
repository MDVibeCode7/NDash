#!/bin/bash
# Signed-app test. Uses a same-signer fixture on the isolated AVD, never a vehicle.
set -euo pipefail
if [[ $# != 2 || ! "$1" =~ ^emulator-[0-9]+$ ]]; then
    printf 'Usage: %s emulator-SERIAL signed-NDash.apk\n' "$0" >&2; exit 2
fi
serial="$1"; candidate="$2"
case "$candidate" in /*) ;; *) candidate="$PWD/$candidate";; esac
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_sdk_tools aapt2 aapt d8 zipalign apksigner
require_jdk "$javac" "$jar"
: "${NDASH_KEYSTORE:?Set NDASH_KEYSTORE to the existing release keystore}"
: "${NDASH_STORE_PASS_FILE:?Set NDASH_STORE_PASS_FILE to its private password file}"
key_alias="${NDASH_KEY_ALIAS:-ndash}"
adb="$sdk/platform-tools/adb"
d() { "$adb" -s "$serial" "$@"; }
[[ "$(d emu avd name | tr -d '\r')" == $'nglow_qa\nOK' && "$(d shell getprop ro.kernel.qemu | tr -d '\r')" == '1' ]]
[[ "$(d shell getprop sys.boot_completed | tr -d '\r')" == '1' ]]
badging="$("$tools/aapt" dump badging "$candidate")"
version="$(d shell dumpsys package one.ndash | tr -d '\r' | awk -F= '/^[[:space:]]+versionName=/{print $2;exit}')"
red="${NDASH_GEAR_RED_USB:-false}"
recovery="${NDASH_GEAR_RECOVERY:-}"
usb_only_red="${NDASH_GEAR_USB_ONLY_RED:-false}"
manual_red="${NDASH_GEAR_M_MODE_RED:-false}"
auto_red="${NDASH_GEAR_AUTO_M_MODE_RED:-false}"
if [ "$auto_red" = true ]; then
    [[ "$version" == 0.3.5 && "$badging" == *"package: name='one.ndash' versionCode='19' versionName='0.3.5'"* ]]
elif [ "$manual_red" = true ]; then
    [[ "$version" == 0.3.4 && "$badging" == *"package: name='one.ndash' versionCode='18' versionName='0.3.4'"* ]]
elif [ "$red" = true ]; then
    [[ "$version" == 0.3.1 && "$badging" == *"package: name='one.ndash' versionCode='15' versionName='0.3.1'"* ]]
elif [ "$recovery" = red ]; then
    [[ "$version" == 0.3.2 && "$badging" == *"package: name='one.ndash' versionCode='16' versionName='0.3.2'"* ]]
elif [ "$usb_only_red" = true ]; then
    [[ "$version" == 0.3.3 && "$badging" == *"package: name='one.ndash' versionCode='17' versionName='0.3.3'"* ]]
elif [ "${NDASH_GEAR_CSV_USB_RED:-false}" = true ] || [ "${NDASH_GEAR_PAUSED_REPORT_RED:-false}" = true ] \
        || [ "${NDASH_GEAR_RELEASE_REVIEW_RED:-false}" = true ]; then
    [[ "$version" == 0.3.4 ]]
    [[ "$badging" == *"package: name='one.ndash' versionCode='18' versionName='0.3.4'"* ]]
else
    [[ "$version" =~ ^0\.3\.[0-7]$ ]]
    [[ "$badging" == *"package: name='one.ndash' versionCode='21' versionName='0.3.7'"* ]]
fi
[[ -z "$(d shell pm path one.ndash.gearqa)" ]]
fixture=tests/gear-instrumentation
platform="$sdk/platforms/android-35/android.jar"
work="$(mktemp -d "$HOME/.hermes/cache/scratch/ndash-gear-instrumentation.XXXXXX")"
installed=false
cleanup() {
    if [ "$installed" = true ]; then d uninstall one.ndash.gearqa >/dev/null; fi
    rm -rf -- "$work"
}
trap cleanup EXIT
mkdir "$work/classes" "$work/dex"
"$tools/aapt2" link -I "$platform" --manifest "$fixture/AndroidManifest.xml" -o "$work/unsigned.apk"
"$javac" -encoding UTF-8 --release 8 -cp "$platform" -d "$work/classes" "$fixture/"*.java
"$jar" cf "$work/fixture.jar" -C "$work/classes" .
"$tools/d8" --release --min-api 26 --lib "$platform" --output "$work/dex" "$work/fixture.jar"
zip -qj "$work/unsigned.apk" "$work/dex/classes.dex"
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$NDASH_KEYSTORE" --ks-key-alias "$key_alias" --ks-pass "file:$NDASH_STORE_PASS_FILE" \
    --out "$work/fixture.apk" "$work/aligned.apk"
d install "$work/fixture.apk"
installed=true
check() {
    out="$(d shell am instrument -w -r -e mode "$1" one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'PASS:'* && "$out" == *'INSTRUMENTATION_CODE: -1'* ]] && [[ "$out" != *'FAIL:'* ]]
}
if [ "$auto_red" = true ]; then
    out="$(d shell am instrument -w -r -e mode auto-m-mode-red one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'qualified M1 must display without enabling a setting'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "$manual_red" = true ]; then
    out="$(d shell am instrument -w -r -e mode m-mode-red one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'qualified opted-in M1 must render on live'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "$red" = true ]; then
    out="$(d shell am instrument -w -r -e mode red-usb one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'review must offer a direct Save to USB action'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "$recovery" = red ]; then
    check restart-write
    d shell am force-stop one.ndash
    out="$(d shell am instrument -w -r -e mode restart-read one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'finished volunteer report survives process restart'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "$usb_only_red" = true ]; then
    out="$(d shell am instrument -w -r -e mode usb-only-ui one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'volunteer review must have no picker or share actions'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "${NDASH_GEAR_CSV_USB_RED:-false}" = true ]; then
    [[ "$version" == 0.3.4 ]]
    out="$(d shell am instrument -w -r -e mode csv-usb one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'regular CSV export must not launch the Android file picker'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "${NDASH_GEAR_PAUSED_REPORT_RED:-false}" = true ]; then
    [[ "$version" == 0.3.4 ]]
    out="$(d shell am instrument -w -r -e mode report-resume one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'resuming the report must show the completed write without navigation'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "${NDASH_GEAR_RELEASE_REVIEW_RED:-false}" = true ]; then
    [[ "$version" == 0.3.4 ]]
    for mode in csv-usb run-csv-usb; do
        if [ "$mode" = csv-usb ]; then expected='Boost check still opens its picker when live speed is unavailable';
        else expected='verified CSV save must say to safely eject the drive'; fi
        out="$(d shell am instrument -w -r -e mode "$mode" one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
        printf '%s\n' "$out"
        [[ "$out" == *"$expected"* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    done
    exit
fi
if [ "${NDASH_GEAR_M_MODE_ONLY:-false}" = true ]; then
    [[ "$version" == 0.3.7 ]]
    check m-mode
    exit
fi
carry=false
if [[ "$version" =~ ^0\.3\.[3-6]$ ]]; then carry=true; fi
if [ "$version" != 0.3.7 ]; then check prepare; fi
if [ "$carry" = true ]; then check restart-write; fi
d install -r --bypass-low-target-sdk-block "$candidate"
if [ "$carry" = true ]; then check restart-read; fi
check usb-only-ui
check verify
check m-mode
check report-resume
check restart-write
d shell am force-stop one.ndash
check restart-read
d shell am force-stop one.ndash
check restart-discarded
