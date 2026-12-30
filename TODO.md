# Skylight A1 Monitor enhancements

These are proposed improvements. Keep the dashboard usable without a server and leave print job controls in Bambu Handy.

## Next up

- [ ] **Update the dashboard without USB.** Check GitHub Releases for newer stable versions and show an update indicator. On tap, download the APK, verify its package name, version and signing certificate against the installed app, then open the Android installer for confirmation. Test that printer credentials and settings survive the update.
- [ ] **Show how fresh the data is.** Track printer reports and camera frames separately. If the picture freezes while progress keeps updating, show the age of the last frame. Clear the warning when fresh data arrives. Test both failures independently in the demo.
- [ ] **Make completion visible across the room.** Show a large Finished banner, observed finish time and current bed temperature. Keep it until dismissed or a new job starts. A disconnect or cancellation must never trigger it.
- [ ] **Explain connection failures.** Add a diagnostics panel with separate status and camera indicators, a retry button and specific guidance for Wi-Fi loss, a changed printer address or a certificate mismatch. Keep credentials hidden and preserve certificate checks.

## Everyday use

- [ ] **Show and control the printer light.** Display the reported on/off state beside the camera and allow a tap to switch the light. Wait for confirmation from the printer and disable the switch when offline or unsupported.
- [ ] **Customize night mode.** Let users set quiet hours, dim level and idle delay. Preserve the existing defaults and test schedules that cross midnight.
- [ ] **Add optional sounds.** Play one chime per completion or new error. Default to silent, respect quiet hours and avoid replaying alerts on reconnect.
- [ ] **Show AMS Lite filament.** Display the active slot, material and color when reported. Hide the panel for external spools or missing data.
- [ ] **Keep a local print history.** Make it opt-in, limit it to 20 jobs, mark incomplete observations and provide a clear-history button. Store no camera images.

## Installation and reliability

- [ ] **Pair directly on the frame.** Support setup and address changes without a desktop pairing file. Require explicit fingerprint verification before trusting a new certificate.
- [ ] **Test recovery on hardware.** Check cold boot, router restart, printer sleep and wake, and returning from Handy during a print. Record recovery times and any manual steps.
- [ ] **Automate release checks.** Run desktop and Android tests on clean checkouts with disposable signing keys and simulated printer data. Verify that release builds disable debugging.
