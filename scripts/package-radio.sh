#!/bin/bash
# Create app-only installer bundles from an explicitly supplied, already signed APK.
set -euo pipefail
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then printf 'Usage: %s path/to/signed-NDash-Settings.apk\n' "$0" >&2; exit 2; fi
apk="$1"
case "$apk" in /*) ;; *) apk="$PWD/$apk";; esac
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_sdk_tools aapt apksigner

descriptor=radio/NEMESIS.data
id=one.ndash.settings
favicon=icon.png
icon_source="ndash/packaging/$favicon"
version="$(sed -n 's/^package-version=//p' "$descriptor")"
build_code="$(sed -n 's/.* android:versionCode="\([0-9][0-9]*\)" .*/\1/p' radio/AndroidManifest.xml)"
if ! [[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]] ||
   ! grep -Fxq "id=$id" "$descriptor" ||
   ! grep -Fxq 'version=1.2' "$descriptor" ||
   ! grep -Fxq "favicon=$favicon" "$descriptor" ||
   ! grep -Fxq "package=$id" "$descriptor" ||
   ! grep -Fxq "component=$id/.SettingsActivity" "$descriptor" ||
   ! grep -Fxq 'path=app/Settings.apk' "$descriptor"; then
    printf 'Invalid NDash Settings package descriptor.\n' >&2
    exit 1
fi
if [[ ! -s "$icon_source" ]] || ! (( $(wc -c < "$icon_source") <= 256 * 1024 )) ||
   ! cmp -s <(dd if="$icon_source" bs=8 count=1 2>/dev/null) <(printf '\211PNG\r\n\032\n'); then
    printf 'The NEMESIS favicon must be a non-empty PNG of at most 256 KiB.\n' >&2
    exit 1
fi
LC_ALL=C awk '
    /^(short-desc|changelog|detailed-desc)=/ {
        sep = index($0, "=")
        key = substr($0, 1, sep - 1)
        limit = key == "detailed-desc" ? 256 : 64
        size = length(substr($0, sep + 1))
        if (size > limit) {
            printf "NEMESIS %s is %d bytes; maximum is %d.\n", key, size, limit > "/dev/stderr"
            bad = 1
        }
    }
    END { exit (bad ? 1 : 0) }
' "$descriptor"
badging="$("$tools/aapt" dump badging "$apk")"
if ! [[ "$build_code" =~ ^[0-9]+$ && "$badging" == *"package: name='$id' versionCode='$build_code' versionName='$version'"* ]] ||
   ! [[ "$badging" == *"sdkVersion:'19'"* && "$badging" == *"targetSdkVersion:'19'"* &&
       "$badging" == *"launchable-activity: name='one.ndash.settings.SettingsActivity'"* ]]; then
    printf 'The APK must match %s %s (build %s), API 19, with the Settings launch activity.\n' "$id" "$version" "$build_code" >&2
    exit 1
fi
[[ "$("$tools/aapt" dump permissions "$apk")" == "package: $id" ]]
"$tools/apksigner" verify --min-sdk-version 19 --max-sdk-version 19 "$apk"

mkdir -p build/bundles
work="$(mktemp -d build/package.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
package="$id-$version-nemesis-package.zip"
usb="$id-$version-nemesis-usb.zip"
release_name=NDash-Settings-$version
standalone="$release_name.apk"
mkdir -p "$work/app" "$work/stick/packages"
cp "$descriptor" "$work/NEMESIS.data"
cp "$icon_source" "$work/$favicon"
cp "$apk" "$work/app/Settings.apk"
(cd "$work" && zip -q -X "stick/packages/$package" NEMESIS.data app/Settings.apk "$favicon")
printf '[nemesis]\nversion=1.0\ntype=install\npath=packages/%s\n' "$package" > "$work/stick/NEMESIS.data"
(cd "$work/stick" && zip -q -X "../$usb" NEMESIS.data "packages/$package")
unzip -tq "$work/stick/packages/$package"
unzip -tq "$work/$usb"
unzip -p "$work/$usb" "packages/$package" | cmp - "$work/stick/packages/$package"
unzip -p "$work/stick/packages/$package" app/Settings.apk | cmp - "$apk"
unzip -p "$work/stick/packages/$package" "$favicon" | cmp - "$icon_source"
cp "$apk" "$work/$standalone"
mv "$work/$standalone" "$work/stick/packages/$package" "$work/$usb" build/bundles/
(cd build/bundles && shasum -a 256 "$standalone" "$package" "$usb" > "$release_name.sha256")
printf 'build/bundles/%s\n' "$package" "$usb"
