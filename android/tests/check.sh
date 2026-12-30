#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java com.sun.tools.javac.Main -d "$tmp" android/ReportWatch.java android/tests/ReportWatchTest.java
java -ea -cp "$tmp" local.andy.printmonitor.ReportWatchTest
java com.sun.tools.javac.Main -d "$tmp" android/NightMode.java android/tests/NightTest.java
java -ea -cp "$tmp" local.andy.printmonitor.NightTest
java com.sun.tools.javac.Main -d "$tmp" android/ReleaseVersion.java android/UpdatePolicy.java android/tests/UpdateTest.java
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
sed -n '/^function ageLabel/,/^let progress=/{ /^let progress=/!p; }' sample.html > "$tmp/state.js"
cat >> "$tmp/state.js" <<'JS'
const run=completion({}, {gcode_state:'RUNNING',subtask_name:'A'},1);
const end={gcode_state:'FINISH',mc_percent:100,subtask_name:'A'};
const done=completion(run,end,2);
if(done.at!==2||completion(done,end,3).at!==2)throw Error('finish timestamp');
if(completion({},end,1).at||completion(run,{...end,print_error:2},2).at||
   completion(run,{...end,mc_percent:80},2).at||completion(run,{...end,subtask_name:'B'},2).at)
 throw Error('spurious finish');
for(const state of ['OFFLINE','CANCELLED','FAILED','IDLE']){
 const stopped=completion(run,{gcode_state:state},3);
 if(stopped.at||completion(stopped,end,4).at)throw Error(state);
}
if(completion(done,{gcode_state:'RUNNING'},4).at)throw Error('new print');
if(ageLabel(53)!=='53s'||ageLabel(180)!=='3m'||ageLabel(3600)!=='1h')throw Error('age');
print('Completion and age tests passed');
JS
gjs "$tmp/state.js"
# Exercise the complete browser demo with a small in-memory DOM.
cat > "$tmp/demo.js" <<'JS'
const signals=[];
const FrameAlerts={signal(...args){signals.push(args)}};
const elements={};
function element(){return {value:'RUNNING',classList:{contains(){return false}},style:{setProperty(){}},append(){},removeAttribute(){},setAttribute(){}}}
const document={body:element(),getElementById(id){return elements[id]||(elements[id]=element())},
 createElement:element,addEventListener(){}};
function setInterval(){}
JS
sed -n '/^<script>$/,/^<\/script>/{ /^</!p; }' sample.html >> "$tmp/demo.js"
cat >> "$tmp/demo.js" <<'JS'
function choose(mode){$('demo').value=mode;$('demo').onchange()}
choose('AMS');
if($('filament').hidden||$('material').textContent!=='Slot 3 · PLA'||$('swatch').style.backgroundColor!=='#F47B21')throw Error('AMS');
choose('CAM');
if(!$('filament').hidden)throw Error('stale AMS');
if($('empty').textContent!=='Last frame 24s ago'||$('state').textContent!=='Printing')throw Error('camera warning');
choose('REPORT');
photo.onload();
if($('age').textContent!=='Last report 53s ago'||photo.hidden)throw Error('report warning');
choose('RUNNING');
if($('age').textContent)throw Error('report recovery');
choose('FINISH');
if($('complete').hidden||$('cooling').textContent!=='Bed 38°C')throw Error('completion panel');
$('dismiss').onclick();
preview();
if(!$('complete').hidden)throw Error('dismissal');
if(signals.filter(s=>s[2]).length!==1)throw Error('completion chime');
choose('EMPTY');
if($('warning').hidden||$('faultTitle').textContent!=='Filament out')throw Error('runout');
preview();
if(signals.filter(s=>s[1]).length!==1)throw Error('repeat');
$('acknowledge').onclick();
preview();
if(!$('warning').hidden||!$('reason').textContent.includes('07FF8011'))throw Error('ack');
choose('TANGLE');
if($('warning').hidden||$('faultTitle').textContent!=='Possible tangle')throw Error('tangle');
choose('OFFLINE');
choose('TANGLE');
if(signals.filter(s=>s[1]).length!==2)throw Error('reconnect');
choose('RUNNING');
if(!$('warning').hidden||signals[signals.length-1][0])throw Error('clear');
const slot={attr:0x07002200,code:0x20001};
if(!issues({hms:[slot]}).alerts[0].hint.includes('Slot 3'))throw Error('slot');
if(issues({hms:[{...slot,code:0x30002}]}).alerts.length)throw Error('auto refill');
if(issues({print_error:0x0300400C}).alerts.length)throw Error('cancel');
if(!issues({hms:[{attr:1,code:2}]}).alerts[0].id.includes('0001-0000-0002'))throw Error('unknown HMS');
choose('CLOCK');
if($('saver').hidden||!$('saverState').textContent.includes('Ready'))throw Error('idle clock');
choose('TANGLE');
if(!$('saver').hidden)throw Error('alert wake');
choose('CLOCK');
choose('RUNNING');
if(!$('saver').hidden)throw Error('print wake');
print('Demo and alert scenarios passed');
JS
gjs "$tmp/demo.js"
java com.sun.tools.javac.Main -d "$tmp" android/Filament.java android/CaptureSchedule.java android/PrintHistory.java android/tests/MonitorTest.java
java -ea -cp "$tmp" local.andy.printmonitor.MonitorTest
java com.sun.tools.javac.Main -cp "$tmp" -d "$tmp" android/ModelPreview.java android/tests/PreviewTest.java
java -ea -cp "$tmp" local.andy.printmonitor.PreviewTest
