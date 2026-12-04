#!/usr/bin/env bash
set -euo pipefail

if [[ "${CHECK_UPGRADE:-}" == true ]]; then
    ./gradlew --stacktrace assembleDebug
    python .github/scripts/verify_debug_upgrade.py \
        "$RUNNER_TEMP/gymnote-v01/app/build/outputs/apk/debug/app-debug.apk" \
        app/build/outputs/apk/debug/app-debug.apk \
        app/schemas/com.gymnote.app.data.GymDatabase/2.json
    ./gradlew --stacktrace connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.verifyUpgrade=true
else
    ./gradlew --stacktrace connectedDebugAndroidTest
fi

adb logcat -d -s 'GymnotePerf:I' '*:S'
