# Riden PSU for Android

Controls a Riden RD60xx bench power supply over WiFi, through a dongle with the
[esp32s3-riden](https://github.com/petzah/esp32s3-riden) firmware (2.2 or newer).

- Finds the dongles on your network by itself (mDNS), or takes an address
- Live voltage, current, power, CV/CC, protection, temperatures, charge and energy
- Output, voltage, current, OVP and OCP; presets M1 to M9; charts of 10 minutes, 1 hour and 24 hours; PSU settings
- Asks before switching the output on (can be turned off), never before switching it off
- Android 8.0 or newer. No account, no cloud, no tracking; only free libraries

<p>
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="24%" alt="Control: live values, output button, setpoints, protection">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="24%" alt="Presets M0 to M6 with edit and recall">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="24%" alt="Charts of voltage, current and power">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="24%" alt="Control in dark mode">
</p>

## Install

Download `riden-psu-<version>.apk` from the [releases](https://github.com/petzah/riden-android/releases) and open it on your phone.
Android asks once whether your browser may install apps. It isn't on F-Droid yet.

This is a first version. It was tested on a real phone with a real dongle, and on an emulated Android 17 phone with a simulated power supply; not yet on a range of Android versions.

The releases are signed with this certificate (`apksigner verify --print-certs`), SHA-256:
`fd42348bcb645a757aae7c9176fce15cd151c49959454413ea5f815075aca98d`

## Use

1. Set the dongle up on its own web page first: WiFi and a password.
2. Open the app. On Android 17 and newer, allow access to the local network.
3. Tap your dongle under "Found on your network" and enter its password.

If the PSU's keypad is in use, tap **Take over** to control it from the phone, and **Release keypad** when you are finished.

If the dongle isn't found, use **Add by address**. Some WiFi networks, mostly guest networks, don't let devices see each other.

## Security

**HTTPS** (dongle firmware 2.7 or newer): the app uses it by itself. Every dongle has its own certificate authority. The app remembers
it when you add the PSU, then only talks to that dongle, and never goes back to HTTP. If the certificate changes, the app warns you and sends nothing: that
is expected after a factory reset (remove the PSU and add it again), and otherwise a sign that something else poses as your dongle. Dongles endorsed by
their maker are recognised from the first connection; the maker's certificate is `app/src/main/res/raw/dongle_ca.pem` (public).

**HTTP** (older firmware): the password and all commands cross your WiFi network readably, and the app says so. Use it on a network you trust, or
over a VPN.

The app keeps the password encrypted with a key in the Android Keystore and leaves it out of backups.

## Build

Only Docker is needed:

```sh
tools/build.sh                 # unit tests, lint, debug and unsigned release APK in app/build/outputs/apk
tools/build.sh assembleDebug   # any Gradle task
```

The first run downloads the Android SDK and accepts its [licence](https://developer.android.com/studio/terms) for you.
With Android Studio or an own SDK, `./gradlew assembleDebug` works as well. `tools/sign_release.sh` signs the release APK with the project's key.

## Tests

- `app/src/test`: unit tests, with a small HTTP server in place of the dongle
- `app/src/androidTest`: the app on an Android 17 emulator. It finds a dongle announced over mDNS and controls the simulated dongle
  of esp32s3-riden (`tests/ha`: the real firmware with a simulated RD6030):

```sh
tools/build.sh assembleDebug assembleDebugAndroidTest
tools/emulator.sh up
tools/device_test.sh 10.0.2.2:18080 [password]
# The same over HTTPS, and with another certificate:
tools/tls_proxy.py 127.0.0.1:18080 18443 a 18444 b &
tools/device_test.sh https://10.0.2.2:18443 "" https://10.0.2.2:18444
tools/emulator.sh down
```

The keys in `app/src/test/resources` belong to made-up dongles and are for these tests only.

**Never point that test at a real PSU: it switches the output on.**

## Disclaimer

This is a hobby project, not made or endorsed by Riden (Hangzhou Ruideng Technology). A power supply can damage equipment, start fires
and injure people. The app comes without any warranty: you use it at your own risk, and the authors aren't responsible for any damage.
Don't rely on a phone to switch a power supply off in an emergency.

## License

[MIT](LICENSE)
