#!/bin/sh
# Play Store pictures from an emulator: phone (1080 x 1920) and the feature graphic (1024 x 500) into fastlane/metadata/android/ko-KR/images.
#   usage: ANDROID_SERIAL=emulator-5554 scripts/screenshots_android.sh   (a debug build installed; not on a phone in use: it replaces the history)
set -eu
case "${ANDROID_SERIAL:-}" in emulator-*) ;; *) echo "set ANDROID_SERIAL to an emulator" >&2; exit 1 ;; esac
OUT="$(cd "$(dirname "$0")/.." && pwd)/fastlane/metadata/android/ko-KR/images"
APP=com.saturnstudio.tinykey
mkdir -p "$OUT/phoneScreenshots"
shot() {  # page file
  adb shell am force-stop $APP
  adb shell ime enable $APP/.KeyboardService >/dev/null      # stopping the app also takes its keyboard away
  adb shell ime set $APP/.KeyboardService >/dev/null
  sleep 1
  adb shell am start -W -n $APP/.StoreShotActivity --ei page "$1" >/dev/null
  sleep 3
  adb exec-out screencap -p > "$2"
}
adb shell pm grant $APP android.permission.RECORD_AUDIO
adb shell wm size 1080x1920; adb shell wm density 440; sleep 3
for n in 1 2 3 4 5 6; do shot $n "$OUT/phoneScreenshots/$n.png"; done
adb shell wm size 1024x500; adb shell wm density 320; sleep 3
shot 0 "$OUT/featureGraphic.png"
adb shell wm size reset; adb shell wm density reset
