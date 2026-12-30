#!/bin/sh
# Signs the release APK of tools/build.sh with the project's key and checks it: build/riden-psu-<version>.apk
#
#   RIDEN_APP_KEY=<folder with app_key.pk8 and app_cert.pem> tools/sign_release.sh     default: ~/.config/riden
#
# Android only updates an installed app from an APK with the same key: keep it, and a copy of it, safe.
#
# --alignment-preserved: otherwise the signature doesn't fit F-Droid's own build of the same source, and F-Droid can't publish
# the app with this key.
set -eu
cd "$(dirname "$0")/.."
KEY=${RIDEN_APP_KEY:-$HOME/.config/riden}
VERSION=$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
mkdir -p build
docker run --rm --network none --user "$(id -u):$(id -g)" -v "${ANDROID_SDK_CACHE:-$HOME/.cache/riden-android-sdk}:/sdk:ro" \
  -v "$PWD:/app" -v "$KEY/app_key.pk8:/key.pk8:ro" -v "$KEY/app_cert.pem:/cert.pem:ro" -w /app riden-android-build:1 sh -ec "
    T=/sdk/build-tools/37.0.0
    \$T/apksigner sign --key /key.pk8 --cert /cert.pem --v4-signing-enabled false --alignment-preserved true \
      --out build/riden-psu-$VERSION.apk app/build/outputs/apk/release/app-release-unsigned.apk
    \$T/apksigner verify --print-certs build/riden-psu-$VERSION.apk
    \$T/aapt2 dump badging build/riden-psu-$VERSION.apk | grep -E '^package|^minSdk|^targetSdk|permission'"
sha256sum "build/riden-psu-$VERSION.apk"
