#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java com.sun.tools.javac.Main -d "$tmp" android/NightMode.java android/tests/NightTest.java
java -ea -cp "$tmp" local.andy.printmonitor.NightTest
java com.sun.tools.javac.Main -d "$tmp" android/UpdatePolicy.java android/tests/UpdateTest.java
java -ea -cp "$tmp" local.andy.printmonitor.UpdateTest
sed -n '/^const printerIssues=/,/^const lamp=/{ /^const lamp=/!p; }' sample.html > "$tmp/errors.js"
cat >> "$tmp/errors.js" <<'JS'
if (printerIssue(0)||printerIssue('0')||printerIssue(undefined)) throw Error('false alert');
if (!printerIssue(134184967).includes('nozzle')) throw Error('missing prompt');
if (!printerIssue(123).includes('0000007B')) throw Error('missing fallback');
for (const key of Object.keys(printerIssues)) {
 if (!printerIssue(parseInt(key,16)).endsWith(key)) throw Error(key);
}
print(Object.keys(printerIssues).length+' printer labels passed');
JS
gjs "$tmp/errors.js"
java com.sun.tools.javac.Main -d "$tmp" android/Lamp.java android/tests/LampTest.java
java -ea -cp "$tmp" local.andy.printmonitor.LampTest | python3 -c '
import json,sys
on,off = map(json.loads,sys.stdin)
for request, mode in [(on,"on"),(off,"off")]:
    assert list(request)==["system"]
    system=request["system"]
    assert system["command"]=="ledctrl" and system["led_node"]=="chamber_light"
    assert system["led_mode"]==mode
print("Lamp tests passed")'
