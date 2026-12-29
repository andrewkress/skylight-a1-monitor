#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java com.sun.tools.javac.Main -d "$tmp" android/NightMode.java android/tests/NightTest.java
java -ea -cp "$tmp" local.andy.printmonitor.NightTest
sed -n '/^const printerIssues=/,/^function show(d)/{ /^function show(d)/!p; }' sample.html > "$tmp/errors.js"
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
