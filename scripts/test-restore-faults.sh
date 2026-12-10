#!/usr/bin/env bash
# Intentionally kills a debug app process twice; NEVER run on a physical device.
set -euo pipefail
serial="${1:?Usage: scripts/test-restore-faults.sh emulator-5554 [evidence-directory]}"
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || { echo "Refusing non-emulator serial" >&2; exit 2; }
adb -s "$serial" shell run-as com.outflow.app id >/dev/null
out="${2:-$(mktemp -d)}"
mkdir -p "$out"
test_class="com.outflow.data.RestoreFaultTest#terminateDuringRestoreAndVerifyOnNextProcess"
runner="com.outflow.app.test/androidx.test.runner.AndroidJUnitRunner"
for stage in before after; do
    adb -s "$serial" logcat -c
    adb -s "$serial" shell am instrument -w -r -e class "$test_class" -e faultPhase "kill-$stage" "$runner" > "$out/kill-$stage.log" 2>&1 || true
    grep -qi 'process crashed' "$out/kill-$stage.log"
    adb -s "$serial" logcat -d -s RestoreFaultTest:I > "$out/kill-$stage-marker.log"
    if [[ "$stage" == before ]]; then
        grep -q KILL_REACHED_PREFERENCES_COMMITTED "$out/kill-$stage-marker.log"
    else
        grep -q KILL_REACHED_DATABASE_COMMITTED "$out/kill-$stage-marker.log"
    fi
    adb -s "$serial" shell am instrument -w -r -e class "$test_class" -e faultPhase "verify-$stage" "$runner" | tee "$out/verify-$stage.log"
    grep -q 'OK (1 test)' "$out/verify-$stage.log"
    adb -s "$serial" logcat -d -s RestoreFaultTest:I | grep "RECOVERY_VERIFIED_verify-$stage"
done
echo "Both process-death recovery checks passed: $out"
