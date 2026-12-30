# Skylight A1 Monitor enhancements

These are proposed improvements. Keep the dashboard usable without a server and leave print job controls in Bambu Handy.

## Next up

- [ ] **Return to the dashboard after updates.** After installing v2, Bambu Handy was in front and the floating return button was gone. Restarting the frame restored the dashboard. In 1.2.0, verify automatic relaunch and the temporary Dashboard shortcut on the frame. Check that Home, night settings and the Handy shortcut still work.
- [ ] **Explain connection failures.** Add a diagnostics panel with separate status and camera indicators, a retry button and specific guidance for Wi-Fi loss, a changed printer address or a certificate mismatch. Keep credentials hidden and preserve certificate checks.

## Everyday use

- [ ] **Show AMS Lite filament.** Display the active slot, material and color when reported. Hide the panel for external spools or missing data.
- [ ] **Keep a local print history.** Make it opt-in, limit it to 20 jobs, mark incomplete observations and provide a clear-history button. Store no camera images.

## Implemented locally in 1.2.0 · awaiting frame tests

- [x] **Add optional sounds.** Play one chime per completion or new error. Default to silent, respect quiet hours and avoid replaying alerts on reconnect.
- [x] **Show printer warnings.** Display filament guidance and HMS codes, wake the dimmed dashboard and clear resolved warnings.
- [x] **Show how fresh the data is.** Track printer reports and camera frames separately. If the picture freezes while progress keeps updating, show the age of the last frame. Clear the warning when fresh data arrives. Test both failures independently in the demo.
- [x] **Make completion visible across the room.** Show a large Finished banner, observed finish time and current bed temperature. Keep it until dismissed or a new job starts. A disconnect or cancellation must never trigger it.
- [x] **Customize night mode.** Let users set quiet hours, dim level and idle delay. Preserve the existing defaults and test schedules that cross midnight.

## Low priority

- [ ] **Improve light response.** Measure the time from tap to physical light change, printer confirmation and screen refresh separately. Show confirmation promptly without guessing the light state.

## Installation and reliability

- [ ] **Pair directly on the frame.** Support setup and address changes without a desktop pairing file. Require explicit fingerprint verification before trusting a new certificate.
- [ ] **Test recovery on hardware.** Check cold boot, router restart, printer sleep and wake, and returning from Handy during a print. Record recovery times and any manual steps.
- [ ] **Automate release checks.** Run desktop and Android tests on clean checkouts with disposable signing keys and simulated printer data. Verify that release builds disable debugging.

## Verified on the frame in v2

- [x] Install a signed GitHub release wirelessly and retain printer pairing.
- [x] Switch the printer light from the dashboard and show its reported state.
