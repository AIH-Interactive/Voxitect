#!/bin/sh
set -eu

case "$(uname -m)" in
    x86_64) target=linux-x64 ;;
    aarch64) target=linux-arm64 ;;
    *) echo "Unsupported Linux machine" >&2; exit 1 ;;
esac
if [ "$target" != "$1" ]; then
    echo "Requested $1 on a $target builder" >&2
    exit 1
fi

cmake -S . -B "build/$target" -DCMAKE_BUILD_TYPE=Release
cmake --build "build/$target" --target imgui-java64 --parallel "${BUILD_JOBS:-3}"
cmake --install "build/$target" --strip --prefix "build/platforms/$target"
readelf -d "build/platforms/$target/libimgui-java64.so" | grep -F 'libc.musl-'
