#!/usr/bin/env bash
set -euo pipefail

arguments=()
if [[ "${CHECK_UPGRADE:-}" == true ]]; then
    ./gradlew --stacktrace assembleDebug
    python .github/scripts/verify_debug_upgrade.py \
        "$RUNNER_TEMP/gymnote-v01/app/build/outputs/apk/debug/app-debug.apk" \
        app/build/outputs/apk/debug/app-debug.apk \
        app/schemas/com.gymnote.app.data.GymDatabase/2.json
    arguments+=(-Pandroid.testInstrumentationRunnerArguments.verifyUpgrade=true)
fi

status=0
./gradlew --stacktrace connectedDebugAndroidTest "${arguments[@]}" || status=$?
if (( status != 0 )); then
    python3 - <<'PY_TEST_REPORT'
from pathlib import Path
from xml.etree import ElementTree

for path in Path("app/build/outputs/androidTest-results").rglob("TEST-*.xml"):
    for test in ElementTree.parse(path).findall(".//testcase"):
        failure = test.find("failure")
        if failure is not None:
            print(f"{test.get('classname')}.{test.get('name')}")
            print((failure.text or failure.get("message", ""))[:5000])
PY_TEST_REPORT
fi
adb logcat -d -s 'GymnotePerf:I' '*:S'
exit "$status"
