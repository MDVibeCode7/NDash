#!/bin/bash
# Signed-app test. Uses a same-signer fixture on the isolated AVD, never a vehicle.
set -euo pipefail
if [[ $# != 2 || ! "$1" =~ ^emulator-[0-9]+$ ]]; then
    printf 'Usage: %s emulator-SERIAL signed-NDash-0.3.2.apk\n' "$0" >&2; exit 2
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
if [ "$red" = true ]; then
    [[ "$version" == 0.3.1 && "$badging" == *"package: name='one.ndash' versionCode='15' versionName='0.3.1'"* ]]
else
    [[ "$version" == 0.3.0 || "$version" == 0.3.1 || "$version" == 0.3.2 ]]
    [[ "$badging" == *"package: name='one.ndash' versionCode='16' versionName='0.3.2'"* ]]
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
d shell 'am start -W -n one.ndash.gearqa/.ReportDestination\$Bootstrap'
check() {
    out="$(d shell am instrument -w -r -e mode "$1" one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'PASS:'* && "$out" == *'INSTRUMENTATION_CODE: -1'* ]] && [[ "$out" != *'FAIL:'* ]]
}
if [ "$red" = true ]; then
    out="$(d shell am instrument -w -r -e mode red-usb one.ndash.gearqa/.GearInstrumentation | tr -d '\r')"
    printf '%s\n' "$out"
    [[ "$out" == *'review must offer a direct Save to USB action'* && "$out" == *'INSTRUMENTATION_CODE: 0'* ]]
    exit
fi
if [ "$version" != 0.3.2 ]; then check prepare; fi
d install -r --bypass-low-target-sdk-block "$candidate"
check verify
