#!/usr/bin/env bash
# Pair on a trusted USB connection, then immediately replace the staging APK.
set -euo pipefail
cd "$(dirname "$0")/.."
app=local.andy.printmonitor
test -s private/printer.json || { echo 'Run python3 dashboard.py --pair first.' >&2; exit 1; }
test -s .lab/sdk/monitor.apk && test -s .lab/sdk/provision.apk || { echo 'Run bash android/build.sh first.' >&2; exit 1; }
release() {
    adb install --no-incremental --no-streaming -r .lab/sdk/monitor.apk || {
        echo 'Reconnect USB and reinstall monitor.apk immediately. The staging app may still be installed.' >&2
        return 1
    }
}
adb install --no-incremental --no-streaming -r .lab/sdk/provision.apk
trap release EXIT
adb shell "run-as $app mkdir -p files"
adb shell -T "run-as $app sh -c 'umask 077; cat > files/new.json'" < private/printer.json
adb exec-out run-as "$app" cat files/new.json | cmp -s private/printer.json -
adb shell "run-as $app mv files/new.json files/printer.json"
release
trap - EXIT
adb shell am start -W -n "$app/.Monitor"
