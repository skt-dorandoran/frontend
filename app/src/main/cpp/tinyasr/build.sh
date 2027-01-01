#!/bin/sh
# 통화 자막에 쓰는 tinyasr 라이브러리를 원본 소스에서 다시 빌드해 lib 폴더에 넣는다.
# 준비물: Rust(rustup), NDK. 사용법: ANDROID_NDK_HOME=/경로/ndk/28.2.13676358 ./build.sh
set -eu
COMMIT=82df8aaa266baacd80f54f80459028dd24e55b31
here=$(cd "$(dirname "$0")" && pwd)
bin=$(echo "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

git init -q "$work"
git -C "$work" fetch -q --depth 1 https://github.com/dkaraush/tinyasr.git "$COMMIT"
git -C "$work" checkout -q FETCH_HEAD

build() { # <Rust 대상> <clang 대상> <ABI> [추가 옵션]
    rustup target add "$1"
    (
        cd "$work"
        export "CARGO_TARGET_$(echo "$1" | tr 'a-z-' 'A-Z_')_LINKER=$bin/${2}33-clang"
        RUSTFLAGS="-C strip=symbols -C link-arg=-Wl,-soname,libtinyasr.so --remap-path-prefix=$work=tinyasr ${4:-}" \
            cargo rustc --release --features c-api --target "$1" --crate-type cdylib
    )
    mkdir -p "$here/lib/$3"
    cp "$work/target/$1/release/libtinyasr.so" "$here/lib/$3/libtinyasr.so"
    chmod 644 "$here/lib/$3/libtinyasr.so"
}
build aarch64-linux-android aarch64-linux-android arm64-v8a
build x86_64-linux-android x86_64-linux-android x86_64
build armv7-linux-androideabi armv7a-linux-androideabi armeabi-v7a "-C target-feature=+neon"
cp "$work/include/tinyasr.h" "$here/tinyasr.h"
