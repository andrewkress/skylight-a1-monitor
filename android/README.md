# Skylight A1 Monitor

Turn a Skylight photo frame into a standalone touchscreen monitor for a Bambu Lab A1 mini. The Android app connects directly to the printer over Wi-Fi. Once paired, it runs without a USB cable, a desktop server, or a replacement ROM.

![Browser demo of a spiral vase print with a simulated camera image, job progress and temperatures](dashboard-preview.png)

The screenshot shows the browser demo with sample data and a generated camera illustration. The Android dashboard replaces the demo selector with a shortcut to Bambu Handy.

See the [enhancement checklist](TODO.md) for proposed improvements.

## Try the demo

Open [sample.html](sample.html) locally with [demo.png](demo.png) alongside it. Choose a printer state in the header and tap the camera to enlarge it. Alternatively, run the following with Python 3.11+ and open [the local demo](http://127.0.0.1:8765).

```sh
python3 dashboard.py
```

## Install on a frame

Follow the [Android build, pairing and installation guide](android/README.md). The original installation was tested on a Skylight Frame 2 (102-FRM-1) running Android 13 with a working WebView. Setup requires Android Settings access and temporary USB debugging. The app can be selected as Home while keeping Skylight installed.

- See the live camera, job name, progress, remaining time, estimated finish, temperatures, layer count and speed.
- On Android, tap the light button beside the camera to switch the printer lamp. The indicator follows printer reports. If a change is unconfirmed, check the printer before trying again.
- A missing camera feed shows the last frame age. Printer reports show their age after 15 seconds and go offline after 45 seconds. Try Camera lost and Reports lost in the demo.
- When the dashboard observes an active print finish at 100% without an error, it shows the time it saw the finish and the current bed temperature. Tap Dismiss to return to the job details.
- Tap the clock to configure night mode. Tap the printer name for updates and Android Settings.
- Open the optional Bambu Handy app with the MakerWorld button. A draggable shortcut returns to the dashboard, and a timer brings it back after five minutes of inactivity.
- View 50 printer error labels and selected HMS filament warnings. Try Runout and Tangle in the demo. Tap Show progress to acknowledge a warning. The code remains visible until the printer clears it.

The monitor subscribes to MQTT reports over TLS on port 8883, requests a status snapshot on connection and reads camera frames on port 6000. It does not start or control prints. Bambu Handy handles those actions separately and requires its own installation and account for cloud features.

## In development · 1.3.0

Tap the printer name for **Connection diagnostics** or **Print history**. History is off by default. An AMS Lite badge shows the selected slot, material and color when available. Select **Demo · AMS Lite** in the browser to preview it.

## Optional desktop monitor

Install Python 3.11+, OpenSSL and paho-mqtt 2.x in a virtual environment. Pair on a trusted LAN and verify the printer address and certificate fingerprints before entering the LAN access code.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install 'paho-mqtt>=2,<3'
python dashboard.py --pair
python dashboard.py --live
```

Visit [the local live monitor](http://127.0.0.1:8766). This server listens on loopback and only subscribes to reports. Some fields may stay blank until the printer reports them. Stop with Ctrl+C.

**Keep private/printer.json and .lab/ private.** They can contain credentials, signing keys and local builds. The desktop pairing file stores the LAN code in plaintext with owner-only permissions. Never attach it to an issue.

## Tests

Run the Python tests in the virtual environment. The Android logic checks use a JDK and the GNOME JavaScript runtime (gjs). Neither test suite needs a printer.

```sh
python -B -m unittest -v test_dashboard
bash android/tests/check.sh
```

This is an independent project. Skylight, Bambu Handy and printer firmware are not distributed here.

## 1.3.0 frame checks

- Tap the printer name → Connection diagnostics. Compare printer report and camera ages. Retry reconnects both feeds and keeps certificate checks enabled. A pending network operation can take several seconds to return. If the address changed, verify the router reservation. Treat a changed certificate as an identity warning and verify the printer before pairing again.
- Open Print history and turn it on before printing. The frame keeps up to 20 job names, first observed local times and outcomes in app-private storage. Partial means the frame joined late or missed reports. Incomplete means it did not observe a confirmed outcome. Restarting the app during a print may split observations. Turning recording off preserves previous rows. Clear removes them after confirmation. If recording remains on, an active print may appear again. No images are saved.
- With an AMS Lite print, compare the camera badge to the active slot on the printer. Switch to an external spool and confirm the badge disappears. The browser demo provides simulated slot data.
