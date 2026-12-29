#!/bin/sh
# Runs Gradle in Docker, with the Android SDK and Gradle's cache kept between runs.
#
#   tools/build.sh [gradle task...]     default: unit tests, lint and both APKs
#
# The first run downloads the SDK (about 500 MB) and accepts its licence:
# https://developer.android.com/studio/terms
set -eu
cd "$(dirname "$0")/.."
SDK=${ANDROID_SDK_CACHE:-$HOME/.cache/riden-android-sdk}
IMAGE=riden-android-build:1
docker image inspect $IMAGE >/dev/null 2>&1 || docker build -q -t $IMAGE docker
docker volume inspect riden-android-gradle >/dev/null 2>&1 || {
  docker volume create riden-android-gradle >/dev/null
  docker run --rm -v riden-android-gradle:/gradle $IMAGE chown "$(id -u):$(id -g)" /gradle
}
mkdir -p "$SDK/.home"
run() {
  docker run --rm --user "$(id -u):$(id -g)" -e HOME=/sdk/.home -e ANDROID_HOME=/sdk -e GRADLE_USER_HOME=/gradle \
    -v "$SDK:/sdk" -v riden-android-gradle:/gradle -v "$PWD:/app" -w /app $IMAGE "$@"
}
if [ ! -d "$SDK/platforms/android-37.2" ]; then
  run sh -c 'cd /sdk && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip -o t.zip &&
    mkdir -p cmdline-tools && (cd cmdline-tools && unzip -q ../t.zip && mv cmdline-tools latest) && rm t.zip &&
    yes | cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null &&
    cmdline-tools/latest/bin/sdkmanager "platforms;android-37.2" "build-tools;37.0.0" platform-tools'
fi
[ $# -gt 0 ] || set -- testDebugUnitTest lintDebug assembleDebug assembleRelease
run ./gradlew --no-daemon --console=plain "$@"
