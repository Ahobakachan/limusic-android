#!/usr/bin/env bash
# Exercise the installer decisions without downloading anything or touching a real SDK.
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/prepare-preview-sdk.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

make_case() {
    local name="$1"
    export ANDROID_HOME="$tmp/$name/sdk"
    export SDK_LOG="$tmp/$name/sdk.log"
    export SDK_CASE="$name"
    mkdir -p "$ANDROID_HOME/cmdline-tools/latest/bin" "$tmp/$name"
    cat > "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$SDK_LOG"
last="${!#}"
if [[ "$last" == "platforms;android-37.0" && "$SDK_CASE" == "modern" ]] ||
   [[ "$last" == "platforms;android-37" && "$SDK_CASE" == "legacy" ]]; then
    dir="$ANDROID_HOME/platforms/${last#platforms;}"
    mkdir -p "$dir"
    printf 'fake test jar\n' > "$dir/android.jar"
else
    exit 1
fi
MOCK
    chmod +x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    cd "$tmp/$name"
}

make_case modern
bash "$script"
grep -q 'platforms;android-37.0' "$SDK_LOG"
if grep -q 'platforms;android-37$' "$SDK_LOG"; then exit 1; fi
grep -Fx "sdk.dir=$ANDROID_HOME" local.properties

make_case preinstalled
mkdir -p "$ANDROID_HOME/platforms/android-37.0"
printf 'fake test jar\n' > "$ANDROID_HOME/platforms/android-37.0/android.jar"
bash "$script"
[[ ! -e "$SDK_LOG" ]]

make_case legacy
bash "$script"
grep -q 'platforms;android-37$' "$SDK_LOG"
[[ -s "$ANDROID_HOME/platforms/android-37/android.jar" ]]

make_case failed
mkdir -p "$ANDROID_HOME/platforms/android-37.0" "$ANDROID_HOME/platforms/android-36"
printf 'fake test jar\n' > "$ANDROID_HOME/platforms/android-36/android.jar"
if bash "$script" > failure.log 2>&1; then
    echo "Expected failure with only API 36" >&2
    exit 1
fi
[[ ! -e local.properties ]]
grep -q 'compileSdk must remain 37' failure.log
if grep -q 'platforms;android-36' "$SDK_LOG"; then exit 1; fi
echo "PASS: SDK selection checks"
