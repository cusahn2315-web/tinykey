#!/bin/sh
# App Store screenshots from a simulator: 6.9" (1320 x 2868) into fastlane/screenshots/ko, 6.3" (1206 x 2622) into ko-6.3.
#   usage: scripts/screenshots.sh SIMULATOR_UDID   (an iPhone 17 Pro Max with a Debug build installed)
set -eu
OUT="$(cd "$(dirname "$0")/.." && pwd)/fastlane/screenshots/ko"
mkdir -p "$OUT" "$OUT-6.3"
for n in 1 2 3 4 5 6; do
  xcrun simctl launch --terminate-running-process "$1" com.saturnstudio.tinykey -home -demo -store "$n" >/dev/null
  sleep 2.2
  xcrun simctl io "$1" screenshot "$OUT/$n.png" >/dev/null 2>&1
  sips -z 2622 1206 "$OUT/$n.png" --out "$OUT-6.3/$n.png" >/dev/null
done
