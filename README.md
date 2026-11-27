# HiddenCamDetector

An on-device Android app that helps users inspect nearby Wi-Fi networks, BLE advertisements, devices on the connected Wi-Fi subnet, camera-sensor glints, and common room objects. The report combines observed findings into a LOW, MEDIUM, or HIGH risk estimate and lists which checks ran.

## Limitations

This app cannot guarantee that a room is safe or detect every camera. Cellular cameras, offline SD-card cameras without IR LEDs, and wired cameras on other network segments cannot be detected by these phone checks. Network isolation, permissions, radio state, camera hardware, and device orientation can limit results. A suspicious signal is not proof of a camera.

## Build and run

1. Open this project in Android Studio with JDK 17 and an Android SDK installed.
2. Connect an Android device (or start an emulator); grant the permissions needed for the checks you choose.
3. Build and test from the project directory:

   ```sh
   ./gradlew testDebugUnitTest assembleDebug
   ```

4. Install the debug app from Android Studio, or run `./gradlew installDebug` with a connected device.
