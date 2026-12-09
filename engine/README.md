# Stockfish Native Engine Build (`engine/`)

ChessX integrates the **official Stockfish 16 (`sf_16`)** UCI chess engine compiled natively for Android (`arm64-v8a`, `armeabi-v7a`, and `x86_64`).

## Why `libstockfish.so` in `jniLibs/`?

On Android 10+ (API 29+), SELinux restricts executing binaries placed inside writable app directories (`filesDir`). Packaging the compiled native PIE executable as `app/src/main/jniLibs/<abi>/libstockfish.so` with `useLegacyPackaging = true` causes Android's package installer to unpack it into `applicationInfo.nativeLibraryDir` with read+execute permissions, allowing `StockfishEngine.kt` to run authentic UCI over stdin/stdout safely on a background thread.

## Automatic Build (GitHub Actions)

The workflow `.github/workflows/android-build.yml` automatically installs Android NDK `27.1.12297006` and runs `bash engine/build_stockfish_android.sh` before compiling the APK.

## Local Build Instructions

1. Install **Android NDK** (via Android Studio -> SDK Manager -> SDK Tools -> NDK Side by side).
2. Export `ANDROID_NDK_HOME`:
   ```bash
   export ANDROID_NDK_HOME="$HOME/Android/Sdk/ndk/27.1.12297006"
   ```
3. Run:
   ```bash
   bash engine/build_stockfish_android.sh
   ```
4. Build the APK:
   ```bash
   ./gradlew assembleDebug
   ```
