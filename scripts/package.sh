#!/bin/bash
# Create app-only installer bundles from an explicitly supplied, already signed APK.
set -euo pipefail
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then printf 'Usage: %s path/to/signed-NDash.apk\n' "$0" >&2; exit 2; fi
apk="$1"
case "$apk" in /*) ;; *) apk="$PWD/$apk";; esac
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
require_sdk_tools aapt apksigner

descriptor=ndash/packaging/NEMESIS.data
version="$(sed -n 's/^package-version=//p' "$descriptor")"
if ! [[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]] ||
   ! grep -Fxq 'id=one.ndash' "$descriptor" ||
   ! grep -Fxq 'package=one.ndash' "$descriptor" ||
   ! grep -Fxq 'path=app/NDash.apk' "$descriptor"; then
    printf 'Invalid standalone NDash package descriptor.\n' >&2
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
if ! [[ "$badging" == *"package: name='one.ndash' "*" versionName='$version'"* ]] ||
   ! [[ "$badging" == *"sdkVersion:'19'"* && "$badging" == *"targetSdkVersion:'19'"* &&
       "$badging" == *"launchable-activity: name='one.ndash.NDashActivity'"* ]]; then
    printf 'The APK must be one.ndash %s, API 19, with the NDash launch activity.\n' "$version" >&2
    exit 1
fi
[[ "$("$tools/aapt" dump permissions "$apk")" == 'package: one.ndash' ]]
"$tools/apksigner" verify --min-sdk-version 19 --max-sdk-version 19 "$apk"

mkdir -p build/bundles
work="$(mktemp -d build/package.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
package="one.ndash-$version-nemesis-package.zip"
usb="one.ndash-$version-nemesis-usb.zip"
standalone="NDash-$version.apk"
mkdir -p "$work/app" "$work/stick/packages"
cp "$descriptor" "$work/NEMESIS.data"
cp "$apk" "$work/app/NDash.apk"
(cd "$work" && zip -q -X "stick/packages/$package" NEMESIS.data app/NDash.apk)
printf '[nemesis]\nversion=1.0\ntype=install\npath=packages/%s\n' "$package" > "$work/stick/NEMESIS.data"
(cd "$work/stick" && zip -q -X "../$usb" NEMESIS.data "packages/$package")
unzip -tq "$work/stick/packages/$package"
unzip -tq "$work/$usb"
unzip -p "$work/$usb" "packages/$package" | cmp - "$work/stick/packages/$package"
unzip -p "$work/stick/packages/$package" app/NDash.apk | cmp - "$apk"
cp "$apk" "$work/$standalone"
mv "$work/$standalone" "$work/stick/packages/$package" "$work/$usb" build/bundles/
(cd build/bundles && shasum -a 256 "$standalone" "$package" "$usb" > "NDash-$version.sha256")
printf 'build/bundles/%s\n' "$package" "$usb"
