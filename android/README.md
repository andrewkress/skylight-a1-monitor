# Android setup

## Build

Use Linux with Bash, JDK 17, Python 3.11+, curl, OpenSSL, sha256sum and Android SDK platform tools. Install SDK platform 33 and Build Tools 34.0.0. Set ANDROID_HOME to the absolute SDK directory and put adb on PATH. Run all commands from the repository root.

```bash
sdkmanager "platform-tools" "platforms;android-33" "build-tools;34.0.0"
bash android/build.sh
```

The script downloads [Eclipse Paho Java](https://github.com/eclipse-paho/paho.mqtt.java) 1.2.5 from Maven Central, checks its SHA-256 digest and signs two packages in .lab/sdk. Save frame.p12 and frame.pass together in a secure backup. Updates require the same key. Keep the temporary debuggable provision.apk private. The daily app is monitor.apk.

## Pair and install

1. Reserve the printer address in your router. Confirm the printer and frame share a trusted LAN that permits local camera and MQTT access.
2. Run the pairing command below. Check the IP on the printer before trusting the first TLS fingerprints. The tool prompts for the printer serial and LAN code locally. Investigate unexpected certificate changes before pairing again.
3. Enable USB debugging in Android Developer options, connect the frame with a data cable and authorize your own computer. Verify the intended device with adb devices. If several devices are attached, set ANDROID_SERIAL to the frame's serial.
4. Run the installer. It temporarily installs provision.apk to copy the pairing file into app-private storage, compares the copy and installs the signed release. Keep the cable connected throughout.

```bash
python3 dashboard.py --pair
adb devices
bash android/install.sh
```

If interrupted after staging, immediately reinstall the release with the update command below. Check that the following command reports “package not debuggable” before leaving the frame unattended.

```bash
adb shell run-as local.andy.printmonitor id
```

The monitor pins separate TLS leaf certificates for telemetry and camera. If the printer address changes or the camera was unavailable during pairing, repeat pairing and installation. Removing app storage erases the pairing.

## Optional setup

- To start automatically, select A1 mini Monitor in Android Settings → Apps → Default apps → Home app. Choose Skylight there to restore the original launcher. Tap the dashboard printer name to reach Settings.
- Install Bambu Handy separately to use the MakerWorld shortcut. Grant the monitor permission to display over other apps for the floating return button. The shortcut resumes Handy where you left it. Android may hide overlays on sensitive screens. Return to the dashboard before switching to another app.
- Tap the clock to set quiet hours, brightness (1–100%) and idle delay (1–60 minutes). The defaults are 10 PM to 7 AM local time, 8% brightness and two minutes. Equal start and end times enable all-day dimming. Preview tries the brightness without saving. One tap wakes it. This affects only the dashboard window.
- If the stock Bluetooth service crashes on startup, turning off Bluetooth may help. The monitor uses Wi-Fi.

Verify the camera and readings, turn USB debugging back off, and use the frame's separate power supply.

## Updates

Rebuild with the original signing key and use the following command to preserve the pairing. Turn USB debugging on only while needed.

```bash
bash android/build.sh
adb install --no-incremental --no-streaming -r .lab/sdk/monitor.apk
```

## Printer messages

The dashboard maps selected eight-digit device error codes from [Bambu's English error table](https://e.bambulab.com/query.php?lang=en) to local explanations. For other codes, check the printer or Handy. The dashboard never sends a print job.

The dashboard also combines the two parts of each HMS report into a 16-digit code. It identifies selected filament runouts, possible tangles, broken filament and feed problems. An overloaded motor can have several causes. The warning panel brightens the active dashboard and clears when the printer clears the fault. Show progress hides the panel without changing printer state. A connection loss replaces the warning with offline status.

Tap the clock to open **Night mode and alerts** to enable an alert tone, a completion tone or both. Save your changes. Both start off and use Android notification volume. Quiet hours silence both even if dimming is disabled. A printer already reporting an issue when the dashboard opens or reconnects shows a visual warning without a tone. Sounds and brightness changes apply to the foreground dashboard only.

## Wireless updates

Install the first updater-enabled monitor.apk using the existing update command above. Keep the original signing key and do not uninstall the app. Tap the printer name and choose **Check for updates**. Optional daily checks contact GitHub while the dashboard is open. A green underline beneath the printer name indicates an available update.

Choose Download update and confirm. If prompted, allow installs from A1 mini Monitor, return and choose Download again. Android asks for installation confirmation. You can revoke the install permission afterward.

For maintainers, increment versionCode and versionName in AndroidManifest.xml, build with the original signing key and attach only monitor.apk to a stable GitHub Release. Use the release series and app version together, e.g. v2-1.3.0. Each version component is 0–99 without leading zeros. Compute versionCode as series × 1000000 + major × 10000 + minor × 100 + patch. For example, v2-1.3.0 uses code 2010300. The signed APK must match both the version name and code.

For the transition from 1.1.0 only, publish **v2010200** with the title **Skylight A1 Monitor v2 · 1.2.0**. The old updater accepts only numeric tags. Leave this release as latest until existing frames have upgraded. Once a readable tag becomes latest, any remaining 1.1.0 frames need a manual in-place installation of the signed APK. The updater checks the latest stable release in andrewkress/skylight-a1-monitor. Independently signed builds reject its APKs. Never upload provision.apk, pairing files or signing material.

Before marking the updater complete, test a signed upgrade on the frame, including canceling once, confirming installation, checking printer connectivity, night settings and Home behavior, and verifying the new version in the menu.

The release workflow expects the signed monitor.apk at the root of the tagged commit. Keep the APK out of main by making a separate child commit for the tag. The workflow checks the public signing certificate fingerprint, package, version code and debug flag before publishing. Fork maintainers must configure their own repository and public signer fingerprint.

### Test dashboard recovery in 1.2.0

With the monitor set as Home and overlay access enabled, open Handy once and return to the dashboard. Install the signed update without rebooting. The replacement app requests a dashboard launch when Android sends MY_PACKAGE_REPLACED. If the dashboard hasn't resumed after 2.5 seconds, look for a temporary Dashboard button near the upper left. It expires after two minutes. Check that it disappears when the dashboard opens, the printer reconnects and the normal return button works on the next visit to Handy. Canceling an install should never trigger this recovery flow.

## 1.3.0 frame checks

- Tap the printer name → Connection diagnostics. Compare printer report and camera ages. Retry reconnects both feeds and keeps certificate checks enabled. A pending network operation can take several seconds to return. If the address changed, verify the router reservation. Treat a changed certificate as an identity warning and verify the printer before pairing again.
- Open Print history and turn it on before printing. The frame keeps up to 20 job names, first observed local times and outcomes in app-private storage. Partial means the frame joined late or missed reports. Incomplete means it did not observe a confirmed outcome. Restarting the app during a print may split observations. Turning recording off preserves previous rows. Clear removes them after confirmation. If recording remains on, an active print may appear again. No images are saved.
- With an AMS Lite print, compare the camera badge to the active slot on the printer. Switch to an external spool and confirm the badge disappears. The browser demo provides simulated slot data.
