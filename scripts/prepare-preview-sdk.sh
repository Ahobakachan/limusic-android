#!/usr/bin/env bash
# API 37 introduced SDK package names with a minor suffix (android-37.0).
# compileSdk = 37 selects the base API, so install that platform, not 36 or a
# higher minor platform that requires a different compileSdk DSL.
set -euo pipefail

sdk_root="${ANDROID_HOME:?ANDROID_HOME must point to the Android SDK}"
sdkmanager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"

base_platform() {
    local package
    for package in android-37.0 android-37; do
        if [[ -s "$sdk_root/platforms/$package/android.jar" ]]; then
            printf '%s\n' "$package"
            return 0
        fi
    done
    return 1
}

if ! platform="$(base_platform)"; then
    # Prefer the official API 37.0 package. Only try the legacy spelling if
    # necessary, since some old SDK installations have the unqualified name.
    "$sdkmanager" --sdk_root="$sdk_root" --channel=0 "platforms;android-37.0" || true
    if ! platform="$(base_platform)"; then
        "$sdkmanager" --sdk_root="$sdk_root" --channel=3 "platforms;android-37" || true
        if ! platform="$(base_platform)"; then
            echo "::error::API 37.0 SDK platform unresolved; compileSdk must remain 37." >&2
            # Print the available package names to make the failing runner diagnosable.
            packages="$(mktemp)"
            "$sdkmanager" --sdk_root="$sdk_root" --list --channel=3 > "$packages" || true
            grep -E 'platforms;android-37|build-tools;37' "$packages" || true
            rm -f "$packages"
            exit 1
        fi
    fi
fi

echo "Using Android SDK platform: $platform"
if [[ -f "$sdk_root/platforms/$platform/source.properties" ]]; then
    cat "$sdk_root/platforms/$platform/source.properties"
fi
printf 'sdk.dir=%s\n' "$sdk_root" > local.properties
