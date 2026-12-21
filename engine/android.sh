#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ndk="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
out=../android/app/src/main/jniLibs
build() {
    local target="$1" abi="$2" compiler="$3" key
    key="CARGO_TARGET_${target^^}_LINKER"
    export "${key//-/_}=$bin/${compiler}26-clang"
    export "CC_${target//-/_}=$bin/${compiler}26-clang"
    export "AR_${target//-/_}=$bin/llvm-ar"
    rustup target add "$target"
    cargo build --release --target "$target"
    install -Dm644 "target/$target/release/libjustdrop.so" "$out/$abi/libjustdrop.so"
}
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
build aarch64-linux-android arm64-v8a aarch64-linux-android
build armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi
build x86_64-linux-android x86_64 x86_64-linux-android
build i686-linux-android x86 i686-linux-android
