#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname -- "$0")/.."

adb="${ANDROID_HOME:+$ANDROID_HOME/platform-tools/adb}"
if [[ ! -x "$adb" ]]; then
    adb=adb
fi
installer=io.github.kazewwk.xapkinstaller
sample="$installer.sample"
reports=build/e2e
mkdir -p "$reports"
capture_failure() {
    local status=$?
    if (( status != 0 )); then
        timeout 30s "$adb" logcat -d > "$reports/logcat.txt" 2>&1 || true
        timeout 30s "$adb" exec-out screencap -p > "$reports/failure.png" || true
    fi
}
trap capture_failure EXIT

for extension in apk xapk apks; do
    test -s "app/build/generated/installFixtures/sample.$extension"
done
api=$("$adb" shell -T getprop ro.build.version.sdk)
test_class="$installer.test.InstallE2eTest"
case "$api" in
    24) tests="$test_class#installsSingleApkAndStartsSample"; expected=1 ;;
    34) tests="$test_class#installsXapkAndStartsSample,$test_class#installsApksAndStartsSample,$test_class#resumesAfterLeavingConfirmation"; expected=3 ;;
    36) tests="$test_class#installsXapkAndStartsSample"; expected=1 ;;
    *) printf 'Unsupported E2E API: %s\n' "$api" >&2; exit 2 ;;
esac

./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -Pscreenshots=skip
"$adb" install -r app/build/outputs/apk/debug/app-debug.apk
"$adb" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if (( api < 26 )); then
    "$adb" shell settings put secure install_non_market_apps 1
else
    "$adb" shell appops set "$installer" REQUEST_INSTALL_PACKAGES allow
fi
"$adb" shell -T am instrument -w -r -e class "$tests" \
    -e uiTimeoutMs "${UI_TIMEOUT_MS:-60000}" \
    "$installer.test/androidx.test.runner.AndroidJUnitRunner" | tee "$reports/instrumentation.txt"
grep -Eq "^OK \(${expected} tests?\)$" "$reports/instrumentation.txt"
"$adb" logcat -d -s 'InstallerE2E:I' '*:S'
"$adb" shell -T pm list packages "$sample" | tee "$reports/packages.txt"
grep -Fxq "package:$sample" "$reports/packages.txt"
