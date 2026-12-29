#!/bin/sh
# Installs the debug build and runs the tests on the phone of tools/emulator.sh.
#   tools/device_test.sh [dongle address:port] [password] [impostor]     without an address, only the mDNS test runs
set -eu
cd "$(dirname "$0")/.."
adb() { tools/emulator.sh adb "$@"; }
for apk in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; do
  size=$(stat -c %s "$apk")
  docker exec -i riden-android-emulator /sdk/platform-tools/adb exec-in cmd package install -r -t -S "$size" <"$apk"
done
for i in $(seq 1 60); do # a phone that has just booted takes a while to register the tests
  adb shell pm list instrumentation | grep -q uk.znik.ridenpsu && break
  sleep 1
done
sleep 5 # Android stops an app that starts while its installation is still being announced
adb shell am instrument -w ${1:+-e dongle "$1"} ${2:+-e password "$2"} ${3:+-e impostor "$3"} \
  uk.znik.ridenpsu.debug.test/androidx.test.runner.AndroidJUnitRunner | tee /dev/stderr | grep -q '^OK'
