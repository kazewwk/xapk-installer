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

test -s app/build/generated/installFixtures/sample.xapk
test -s app/build/generated/installFixtures/sample.apks
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -Pscreenshots=skip
"$adb" install -r app/build/outputs/apk/debug/app-debug.apk
"$adb" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
"$adb" shell appops set "$installer" REQUEST_INSTALL_PACKAGES allow
"$adb" shell am instrument -w -r -e class "$installer.test.InstallE2eTest" \
    -e uiTimeoutMs "${UI_TIMEOUT_MS:-60000}" \
    "$installer.test/androidx.test.runner.AndroidJUnitRunner" | tee "$reports/instrumentation.txt"
grep -Fq 'OK (2 tests)' "$reports/instrumentation.txt"
"$adb" logcat -d -s 'InstallerE2E:I' '*:S'
"$adb" shell pm list packages "$sample" | tee "$reports/packages.txt"
grep -Fxq "package:$sample" "$reports/packages.txt"
