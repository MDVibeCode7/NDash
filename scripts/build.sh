#!/bin/bash
# Build the NDash source without any private material. Never signs or installs.
set -euo pipefail
cd "$(dirname "$0")/.."
. ./scripts/toolchain.sh
if [ "$#" -ne 0 ]; then printf 'Usage: %s\n' "$0" >&2; exit 2; fi
if [ ! -r "$platform" ]; then
    printf 'Missing %s. Install Android SDK Platform 19 or set ANDROID_JAR to its android.jar.\n' "$platform" >&2
    exit 1
fi
require_sdk_tools aapt2 d8 zipalign aapt
require_jdk "$javac" "$jar"
jdk_home="${JAVA_HOME:-$("$javac" -J-XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.home = //p')}"
java_base="$jdk_home/jmods/java.base.jmod"
if [ ! -r "$java_base" ]; then
    printf 'Point JAVA_HOME at a full JDK 17 with jmods/ to build NDash.\n' >&2
    exit 1
fi

mkdir -p build
work="$(mktemp -d build/apk.XXXXXX)"
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/gen" "$work/classes" "$work/stubs" "$work/dex" "$work/lambda"
manifest=ndash/src/main/AndroidManifest.xml
"$tools/aapt2" compile --dir ndash/src/main/res -o "$work/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest "$manifest" --java "$work/gen" -A ndash/src/main/assets \
    -o "$work/unsigned.apk" "$work/resources.zip"

find ndash/src/compile-stubs/java -name '*.java' -type f -print | LC_ALL=C sort > "$work/stub-sources"
"$javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$platform" -classpath "$platform" -d "$work/stubs" "@$work/stub-sources"
"$jar" cf "$work/stubs.jar" -C "$work/stubs" .

# The API 19 SDK jar lacks javac's lambda bootstraps. This JDK package is
# compile-time only, like the OEM declarations; D8 emits API 19 bytecode.
(cd "$work/lambda" && "$jar" xf "$java_base" classes/java/lang/invoke/)
"$jar" cf "$work/lambda.jar" -C "$work/lambda/classes" java/lang/invoke
find ndash/src/main/java "$work/gen" -name '*.java' -type f -print | LC_ALL=C sort > "$work/sources"
"$javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$platform:$work/lambda.jar" -classpath "$platform:$work/stubs.jar" \
    -d "$work/classes" "@$work/sources"
"$jar" cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --release --min-api 19 --lib "$platform" --classpath "$work/stubs.jar" \
    --output "$work/dex" "$work/classes.jar"

zip -qj "$work/unsigned.apk" "$work/dex/classes.dex"
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
"$tools/zipalign" -c 4 "$work/aligned.apk"
version="$("$tools/aapt" dump badging "$work/aligned.apk" | sed -n "s/^package: .* versionName='\([0-9.]*\)'.*/\1/p")"
[[ "$version" =~ ^[0-9]+(\.[0-9]+)*$ ]]
output="build/NDash-$version-unsigned.apk"
mv "$work/aligned.apk" "$output"
printf '%s\n' "$output"
