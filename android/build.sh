#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
root=$PWD
out=$root/.lab/sdk
mkdir -p "$out"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [[ -n $sdk ]]; then
    tools="$sdk/build-tools/34.0.0"
    platform="$sdk/platforms/android-33/android.jar"
else
    tools="$out/android-14"
    platform="$out/android.jar"
fi
[[ -f $platform && -x $tools/aapt2 ]] || { echo "Install Android SDK platform 33 and build tools 34.0.0, then set ANDROID_HOME." >&2; exit 1; }
cd "$out"
if [[ ! -f paho.jar ]]; then
    curl -fsSL https://repo.maven.apache.org/maven2/org/eclipse/paho/org.eclipse.paho.client.mqttv3/1.2.5/org.eclipse.paho.client.mqttv3-1.2.5.jar -o paho.jar.tmp
    mv paho.jar.tmp paho.jar
fi
echo "59914287adac506a28d5e8172eed262a22605f3df4d426b9d92f41dae2448185  paho.jar" | sha256sum -c -
if [[ ! -e frame.p12 && ! -e frame.pass ]]; then
    openssl rand -hex 32 > frame.pass
    keytool -genkeypair -keystore frame.p12 -storetype PKCS12 -alias monitor -storepass:file frame.pass \
        -keyalg RSA -keysize 3072 -validity 9000 -dname CN=PrintMonitor
fi
[[ -s frame.pass && -s frame.p12 ]] || { echo "Restore the matching frame.p12 and frame.pass pair." >&2; exit 1; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes"
java com.sun.tools.javac.Main --release 8 -cp "$platform:paho.jar" -d "$work/classes" "$root"/android/*.java
java -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --lib "$platform" --min-api 30 \
    --output "$work" "$work"/classes/local/andy/printmonitor/*.class paho.jar
python3 - "$work" <<'PY'
from zipfile import ZipFile, ZIP_DEFLATED
from pathlib import Path
import sys
work = Path(sys.argv[1])
with ZipFile(work/'payload.zip', 'w', compression=ZIP_DEFLATED) as out, ZipFile('paho.jar') as jar:
    out.write(work/'classes.dex','classes.dex')
    for name in jar.namelist():
        if name.startswith('META-INF/services/') or name.endswith('.properties'):
            out.writestr(name,jar.read(name))
    page = Path('../../sample.html').read_bytes()
    assert b'const live=false;' in page
    out.writestr('assets/dashboard.html',page.replace(b'const live=false;',b'const live=true;'))
PY
for target in monitor provision; do
    flags=()
    if [[ $target == provision ]]; then flags+=(--debug-mode); fi
    "$tools/aapt2" link "${flags[@]}" -I "$platform" --manifest "$root/android/AndroidManifest.xml" -o "$work/unsigned.apk"
    python3 - "$work" <<'PY'
from zipfile import ZipFile
from pathlib import Path
import sys
work = Path(sys.argv[1])
with ZipFile(work/'unsigned.apk','a') as out, ZipFile(work/'payload.zip') as payload:
    for info in payload.infolist():
        out.writestr(info,payload.read(info))
PY
    "$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
    java -jar "$tools/lib/apksigner.jar" sign --ks frame.p12 --ks-pass file:frame.pass --out "$work/$target.apk" "$work/aligned.apk"
    java -jar "$tools/lib/apksigner.jar" verify "$work/$target.apk"
done
mv "$work/monitor.apk" "$work/provision.apk" .
