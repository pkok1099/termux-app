#!/usr/bin/env bash
# Builds the Rust native libraries for every ABI the app ships and places them
# in rust/jniLibs/<abi>/ with the file names the existing loadLibrary calls use.
set -euo pipefail

cd "$(dirname "$0")"

NDK_VERSION="${NDK_VERSION:-29.0.14206865}"
ANDROID_API="${ANDROID_API:-21}"

if [[ -z "${ANDROID_HOME:-}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
    ANDROID_HOME="$ANDROID_SDK_ROOT"
fi
if [[ -z "${ANDROID_HOME:-}" ]]; then
    echo "ANDROID_HOME or ANDROID_SDK_ROOT must point at the Android SDK" >&2
    exit 1
fi

HOST_TAG="linux-x86_64"
if [[ "$(uname -s)" == "Darwin" ]]; then
    HOST_TAG="darwin-x86_64"
fi
TOOLCHAIN="$ANDROID_HOME/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/$HOST_TAG/bin"

if [[ ! -d "$TOOLCHAIN" ]]; then
    echo "NDK $NDK_VERSION not found at $TOOLCHAIN" >&2
    exit 1
fi

OUT="jniLibs"
rm -rf "$OUT"

build_target() {
    local abi="$1"
    local triple="$2"
    local linker="$3"
    local linker_var="CARGO_TARGET_$(echo "$triple" | tr 'a-z-' 'A-Z_')_LINKER"

    export "$linker_var=$TOOLCHAIN/${linker}${ANDROID_API}-clang"

    cargo build --release --target "$triple" \
        -p termux-bootstrap -p termux -p local-socket

    mkdir -p "$OUT/$abi"
    cp "target/$triple/release/libtermux_bootstrap.so" "$OUT/$abi/libtermux-bootstrap.so"
    cp "target/$triple/release/libtermux.so" "$OUT/$abi/libtermux.so"
    cp "target/$triple/release/liblocal_socket.so" "$OUT/$abi/liblocal-socket.so"
}

build_target x86 i686-linux-android i686-linux-android
build_target x86_64 x86_64-linux-android x86_64-linux-android
build_target armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi
build_target arm64-v8a aarch64-linux-android aarch64-linux-android
