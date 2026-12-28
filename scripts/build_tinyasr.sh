#!/bin/sh
# Builds tinyasr (C API) as static libraries for iPhone and the simulator, and copies them, the headers and the
# bundled models (Korean, English, language ID, VAD) into this project.
#   TINYASR_SRC: a checkout of https://github.com/dkaraush/tinyasr (default: ~/Dev/tinyasr/src)
#   needs: rustup target add aarch64-apple-ios aarch64-apple-ios-sim
set -eu
SRC="${TINYASR_SRC:-$HOME/Dev/tinyasr/src}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
export IPHONEOS_DEPLOYMENT_TARGET=17.0
# keep this computer's home folder out of the compiled library
export RUSTFLAGS="${RUSTFLAGS:-} --remap-path-prefix=$HOME=/build"
mkdir -p "$HERE/Vendor/tinyasr/ios" "$HERE/Vendor/tinyasr/sim" "$HERE/Vendor/tinyasr/include" "$HERE/Models"
for target in aarch64-apple-ios aarch64-apple-ios-sim; do
  (cd "$SRC" && cargo build --release --features c-api --lib --target "$target")
done
cp "$SRC/target/aarch64-apple-ios/release/libtinyasr.a" "$HERE/Vendor/tinyasr/ios/"
cp "$SRC/target/aarch64-apple-ios-sim/release/libtinyasr.a" "$HERE/Vendor/tinyasr/sim/"
cp "$SRC/include/tinyasr.h" "$SRC/include/tinylid.h" "$HERE/Vendor/tinyasr/include/"
for f in ko.tzf en-es-it-pt.tzf silero_vad.onnx tinylid.bin; do
  [ -f "$HERE/Models/$f" ] || gunzip -c "$SRC/models/$f.gz" > "$HERE/Models/$f"
done
echo "tinyasr ready: $(ls -1 "$HERE/Models" | tr '\n' ' ')"
