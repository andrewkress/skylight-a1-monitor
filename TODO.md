# Skylight A1 Monitor enhancements

These are proposed improvements. Keep the dashboard usable without a server and leave print job controls in Bambu Handy.

## 1.4.1 · printer connection

- [x] Request fresh status after 12 seconds without usable reports. Reconnect only the status feed after 45 seconds of silence, leaving the camera alone.
- [ ] Verify on the frame during idle time and a full print. Check report age, confirm the camera stays live, and verify recovery without tapping Retry.

## Released in 1.4.0 · awaiting frame tests

- [x] Print statistics from the last 20 local observations, with active time and success rate.
- [x] Match cached 3MF plate previews by name, with manual selection for unmatched jobs.
- [x] Idle clock, printer status and optional weather for a selected city.
- [x] Opt-in local timelapse capture, playback and deletion.
- [ ] Test these features during a complete print on the frame, including a pause, a network interruption and playback.

## Separate future release

- [ ] Dashboard customization, including choosing which metrics to show.

## Released in 1.3.0

- [x] **Connection diagnostics.** Show Wi-Fi, printer reports and camera status separately. Retry both feeds while retaining certificate checks.
- [x] **AMS Lite.** Display the active slot, material and color from the printer. Hide the badge for external spools or missing data.
- [x] **Print history.** Opt in to storing up to 20 local observations. Mark gaps and incomplete jobs, support clearing, and exclude images.

## Released in 1.2.0 · awaiting frame tests

- [x] **Add optional sounds.** Play one chime per completion or new error. Default to silent, respect quiet hours and avoid replaying alerts on reconnect.
- [x] **Show printer warnings.** Display filament guidance and HMS codes, wake the dimmed dashboard and clear resolved warnings.
- [x] **Show how fresh the data is.** Track printer reports and camera frames separately. If the picture freezes while progress keeps updating, show the age of the last frame. Clear the warning when fresh data arrives. Test both failures independently in the demo.
- [x] **Make completion visible across the room.** Show a large Finished banner, observed finish time and current bed temperature. Keep it until dismissed or a new job starts. A disconnect or cancellation must never trigger it.
- [x] **Customize night mode.** Let users set quiet hours, dim level and idle delay. Preserve the existing defaults and test schedules that cross midnight.

## Low priority

- [ ] **Refresh the light indicator sooner.** The lamp turns on and off immediately. The dashboard takes about two seconds to show the change, consistent with its polling interval. Keep showing only printer-confirmed states.

## Installation and reliability

- [ ] **Pair directly on the frame.** Support setup and address changes without a desktop pairing file. Require explicit fingerprint verification before trusting a new certificate.
- [ ] **Test recovery on hardware.** Check cold boot, router restart, printer sleep and wake, and returning from Handy during a print. Record recovery times and any manual steps.
- [ ] **Automate release checks.** Run desktop and Android tests on clean checkouts with disposable signing keys and simulated printer data. Verify that release builds disable debugging.

## Verified on the frame in v2

- [x] Automatically return to the dashboard after a wireless update (confirmed with 1.2.0).
- [x] Install a signed GitHub release wirelessly and retain printer pairing.
- [x] Switch the printer light from the dashboard and show its reported state.
