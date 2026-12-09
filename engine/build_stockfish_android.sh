#!/usr/bin/env bash
set -euo pipefail

# Builds official Stockfish 16 (sf_16) with embedded NNUE for Android ABIs
# Output: app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64}/libstockfish.so

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_DIR="$ROOT_DIR/engine/.build"
JNILIBS_DIR="$ROOT_DIR/app/src/main/jniLibs"
STOCKFISH_TAG="sf_16"
STOCKFISH_TARBALL_URL="https://github.com/official-stockfish/Stockfish/archive/refs/tags/${STOCKFISH_TAG}.tar.gz"

# Skip rebuild if all ABI binaries are already present and non-empty
if [[ "${FORCE_REBUILD:-0}" != "1" ]] && \
   [[ -s "$JNILIBS_DIR/arm64-v8a/libstockfish.so" ]] && \
   [[ -s "$JNILIBS_DIR/armeabi-v7a/libstockfish.so" ]] && \
   [[ -s "$JNILIBS_DIR/x86_64/libstockfish.so" ]]; then
    echo "Stockfish native binaries already present in $JNILIBS_DIR."
    exit 0
fi

# Locate Android NDK
NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK_DIR" ]] && [[ -n "${ANDROID_HOME:-}" ]] && [[ -d "$ANDROID_HOME/ndk" ]]; then
    NDK_DIR="$(ls -1d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -z "$NDK_DIR" ]] && [[ -n "${ANDROID_SDK_ROOT:-}" ]] && [[ -d "$ANDROID_SDK_ROOT/ndk" ]]; then
    NDK_DIR="$(ls -1d "$ANDROID_SDK_ROOT"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi

if [[ -z "$NDK_DIR" || ! -d "$NDK_DIR" ]]; then
    echo "ERROR: Android NDK not found. Set ANDROID_NDK_HOME or install NDK via Android SDK Manager."
    exit 1
fi

HOST_OS="linux-x86_64"
if [[ "$(uname -s)" == "Darwin" ]]; then
    HOST_OS="darwin-x86_64"
fi

TOOLCHAIN_BIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_OS/bin"
if [[ ! -d "$TOOLCHAIN_BIN" ]]; then
    echo "ERROR: NDK LLVM toolchain not found at $TOOLCHAIN_BIN"
    exit 1
fi

echo "Using Android NDK: $NDK_DIR"
mkdir -p "$BUILD_DIR"

TARBALL_PATH="$BUILD_DIR/stockfish-${STOCKFISH_TAG}.tar.gz"
SRC_ROOT="$BUILD_DIR/Stockfish-${STOCKFISH_TAG}"

if [[ ! -d "$SRC_ROOT/src" ]]; then
    echo "Downloading official Stockfish (${STOCKFISH_TAG})..."
    curl -fSL "$STOCKFISH_TARBALL_URL" -o "$TARBALL_PATH" || {
        echo "ERROR: Failed to download Stockfish from $STOCKFISH_TARBALL_URL"
        exit 1
    }
    tar -xzf "$TARBALL_PATH" -C "$BUILD_DIR"
fi

if [[ ! -d "$SRC_ROOT/src" ]]; then
    echo "ERROR: Stockfish source directory missing after extraction."
    exit 1
fi

# Download official NNUE network required by Stockfish 16
echo "Fetching official Stockfish NNUE network..."
make -C "$SRC_ROOT/src" net || {
    echo "ERROR: Failed to fetch Stockfish NNUE network file."
    exit 1
}

CPP_FILES=$(cd "$SRC_ROOT/src" && find . -name '*.cpp' | sort | tr '\n' ' ')
STRIP_BIN="$TOOLCHAIN_BIN/llvm-strip"

compile_abi() {
    local ABI="$1"
    local CXX="$2"
    local EXTRA_FLAGS="$3"
    local OUT_DIR="$JNILIBS_DIR/$ABI"
    local OUT_BIN="$OUT_DIR/libstockfish.so"

    if [[ ! -x "$CXX" ]]; then
        echo "ERROR: Compiler not found for $ABI: $CXX"
        exit 1
    fi

    mkdir -p "$OUT_DIR"
    echo "Compiling official Stockfish for $ABI..."
    (
        cd "$SRC_ROOT/src"
        # shellcheck disable=SC2086
        "$CXX" \
            -std=c++17 \
            -O3 \
            -DNDEBUG \
            -fno-exceptions \
            -Wall \
            -Wno-unused-command-line-argument \
            -fPIE -pie \
            -static-libstdc++ \
            $EXTRA_FLAGS \
            -I. \
            $CPP_FILES \
            -o "$OUT_BIN"
    )

    if [[ -x "$STRIP_BIN" ]]; then
        "$STRIP_BIN" --strip-unneeded "$OUT_BIN" || true
    fi

    if [[ ! -s "$OUT_BIN" ]]; then
        echo "ERROR: Failed to build $OUT_BIN"
        exit 1
    fi
    echo "Built $OUT_BIN ($(du -h "$OUT_BIN" | cut -f1))"
}

compile_abi \
    "arm64-v8a" \
    "$TOOLCHAIN_BIN/aarch64-linux-android24-clang++" \
    "-DIS_64BIT -DUSE_NEON=8 -DUSE_POPCNT -march=armv8-a"

compile_abi \
    "armeabi-v7a" \
    "$TOOLCHAIN_BIN/armv7a-linux-androideabi24-clang++" \
    "-DUSE_NEON -march=armv7-a -mfloat-abi=softfp -mfpu=neon"

compile_abi \
    "x86_64" \
    "$TOOLCHAIN_BIN/x86_64-linux-android24-clang++" \
    "-DIS_64BIT -DUSE_POPCNT -DUSE_SSE41 -msse4.1 -mpopcnt"

echo "All Stockfish Android binaries built successfully."
