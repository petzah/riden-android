#!/bin/sh
# An Android 17 phone in Docker, for tests on a computer without Android Studio (needs /dev/kvm).
#
#   tools/emulator.sh up            create and start it, wait until it has booted
#   tools/emulator.sh adb <...>     run adb against it
#   tools/emulator.sh down          stop it and delete it
#
# In the emulator, this computer is 10.0.2.2.
set -eu
SDK=${ANDROID_SDK_CACHE:-$HOME/.cache/riden-android-sdk}
IMAGE=riden-android-build:1
NAME=riden-android-emulator
SYSTEM='system-images;android-37.0;default;x86_64'
case "${1:-}" in
  up)
    docker run -d --name $NAME --network host --device /dev/kvm --group-add "$(stat -c %g /dev/kvm)" --shm-size 512m \
      --memory 5g --cpus 4 -v "$SDK:/sdk" -v riden-android-avd:/avd -e ANDROID_HOME=/sdk -e ANDROID_AVD_HOME=/avd -e HOME=/avd \
      $IMAGE sh -c "
        M=/sdk/cmdline-tools/latest/bin
        [ -d /sdk/emulator ] || \$M/sdkmanager emulator '$SYSTEM'
        [ -d /avd/phone.avd ] || echo no | \$M/avdmanager create avd -n phone -k '$SYSTEM' -d pixel_6
        exec /sdk/emulator/emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics \
          -gpu swiftshader_indirect -memory 2560 -cores 4 -partition-size 3000" >/dev/null
    for i in $(seq 1 60); do
      [ "$(docker exec $NAME /sdk/platform-tools/adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && exit 0
      sleep 2
    done
    echo "not booted after 2 minutes:"; docker logs --tail 20 $NAME; exit 1 ;;
  adb) shift; exec docker exec -i $NAME /sdk/platform-tools/adb "$@" ;;
  down) docker rm -f $NAME >/dev/null 2>&1 || true; docker volume rm riden-android-avd ;;
  *) sed -n '2,8p' "$0"; exit 2 ;;
esac
