# HiddenCamDetector

HiddenCamDetector is an Android app that performs optional Wi-Fi, BLE, local Wi-Fi network, glint/IR, and manual checklist checks on-device. It reports LOW, MEDIUM, or HIGH risk with Checked, Partially checked, and Not checked coverage. A finding is a lead to inspect, not proof of a camera.

## Features

- Wi-Fi SSID pattern checks, nearby BLE advertisement review, and local-subnet HTTP/RTSP/SSDP/ONVIF/NSD discovery.
- Camera preview glint/IR sweep with world-azimuth tracking, user-flagged preview photos, and configurable thresholds.
- Persistent room checklist, report history, named baselines, PDF export, and a debug-only mock scan button.
- Scan state, reports, settings, and flag photos are kept on the device. Scan data is not uploaded.

The bundled OUI table contains five entries only. It is intentionally not presented as a complete IEEE registry.

## Limitations

The app never claims that all cameras were found or that a room is safe. Cellular cameras, offline SD-card cameras without IR LEDs, and wired cameras on other network segments cannot be detected by these phone checks. Wi-Fi client isolation, stale scan results, missing permissions, disabled radios, camera hardware, and phone movement or lighting can limit coverage. IR detection is best-effort; reflections are not confirmation.

Coverage is `DONE` only when the module's completion criteria are met. Cached Wi-Fi results, short BLE scans, limited LAN reachability, incomplete sweeps, or a partially reviewed checklist are reported as `PARTIAL` with a reason.

## Permissions rationale

- Camera: live preview, glint/IR analysis, and user-flagged photos.
- Location and nearby-device permissions: Android radio APIs require them to scan nearby Wi-Fi/BLE data; the app does not upload location.
- Wi-Fi state/change and multicast: trigger/inspect nearby access points and receive local discovery replies.
- Internet: probe devices on the currently connected Wi-Fi subnet only.
- Bluetooth scan/connect: scan nearby BLE advertisements and check Bluetooth readiness.
- Vibration: optional proximity feedback during BLE hunt.

Checks run only when opened by the user. Review the permission rationale screen and grant only the permissions needed for the checks you choose.

## Build and run

1. Open this project in Android Studio with JDK 17 and Android SDK 35 installed.
2. Connect an Android device (or emulator), launch the debug app, and grant selected permissions.
3. Run unit tests and assemble the debug APK:

   ```sh
   ./gradlew testDebugUnitTest assembleDebug
   ```

4. Install from Android Studio or run `./gradlew installDebug` with a connected device.

## Test plan

- Unit tests cover risk boundaries/corroboration, session coverage/reset, world-coordinate glint tracking and suppression, /24 subnet selection, baseline filtering, SSID false positives, OUI lookup, and exact RSSI smoothing values.
- For a Wi-Fi signal, enable a phone hotspot named `IPC-TEST123` and run the Wi-Fi check.
- For BLE, advertise a camera-like name with nRF Connect and run BLE hunt for at least 15 seconds.
- For LAN discovery, connect the phone and a test device running IP Webcam to the same Wi-Fi, then run the network sweep.
- For glint testing, use a dark room and slowly sweep the phone across a webcam lens and a screw head; compare candidates without treating either result as proof.
- To test the checklist, mark every item Clear or Suspicious, then navigate away and back; the answers and reviewed count should persist.
- Save a report, create/select a named baseline, re-scan the same devices, and verify matching items appear as Known (baseline) with zero weight. Export and share a PDF.

Run the full requested debug validation with `./gradlew testDebugUnitTest assembleDebug`. Release minification and ABI filtering are configured separately.
