# Shared Android SDK and JDK discovery for the standalone shell build.
# Source this after changing to the project directory.
sdk_default="$HOME/Android/Sdk"
if [ -d "$HOME/Library/Android/sdk" ]; then sdk_default="$HOME/Library/Android/sdk"; fi
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$sdk_default}}"
tools="${BUILD_TOOLS_DIR:-$sdk/build-tools/35.0.0}"
platform="${ANDROID_JAR:-$sdk/platforms/android-19/android.jar}"
javac="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
jar="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"

require_sdk_tools() {
    local tool
    for tool in "$@"; do
        if [ ! -x "$tools/$tool" ]; then
            printf 'Missing %s. Install Android Build Tools 35.0.0 or set BUILD_TOOLS_DIR.\n' "$tools/$tool" >&2
            return 1
        fi
    done
}

require_jdk() {
    local tool
    for tool in "$@"; do
        if ! command -v "$tool" >/dev/null 2>&1; then
            printf 'Missing %s. Set JAVA_HOME to a full JDK 17.\n' "$tool" >&2
            return 1
        fi
    done
}
