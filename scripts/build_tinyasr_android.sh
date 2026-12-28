#!/bin/sh
# Builds tinyasr (C API) as a static library for Android (arm64) and unpacks the bundled models (Korean, English,
# language ID, VAD) into this project. The Android counterpart of build_tinyasr.sh.
#   TINYASR_SRC: a checkout of https://github.com/dkaraush/tinyasr (default: ~/Dev/tinyasr/src)
#   ANDROID_NDK_HOME: an NDK (default: the newest one in the SDK)
#   needs: rustup target add aarch64-linux-android
set -eu
SRC="${TINYASR_SRC:-$HOME/Dev/tinyasr/src}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
NDK="${ANDROID_NDK_HOME:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}"
# keep this computer's home folder out of the compiled library
export RUSTFLAGS="${RUSTFLAGS:-} --remap-path-prefix=$HOME=/build"
CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$(ls "$NDK"/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android28-clang)"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER
mkdir -p "$HERE/Vendor/tinyasr/android/arm64-v8a" "$HERE/Vendor/tinyasr/include" "$HERE/Models"
(cd "$SRC" && cargo build --release --features c-api --lib --target aarch64-linux-android)
cp "$SRC/target/aarch64-linux-android/release/libtinyasr.a" "$HERE/Vendor/tinyasr/android/arm64-v8a/"
cp "$SRC/include/tinyasr.h" "$SRC/include/tinylid.h" "$HERE/Vendor/tinyasr/include/"
for f in ko.tzf en-es-it-pt.tzf silero_vad.onnx tinylid.bin; do
  [ -f "$HERE/Models/$f" ] || gunzip -c "$SRC/models/$f.gz" > "$HERE/Models/$f"
done
echo "tinyasr ready for Android: $(ls -1 "$HERE/Models" | tr '\n' ' ')"
