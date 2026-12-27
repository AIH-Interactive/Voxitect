#!/bin/sh
set -eu
export LC_ALL=C

case "$(uname -m)" in
    x86_64) arch=x64 ;;
    aarch64) arch=arm64 ;;
    *) echo "Unsupported Linux machine" >&2; exit 1 ;;
esac
target=$1
glibc=OFF
case "$target" in
    "linux-$arch-glibc") test "$(getconf GNU_LIBC_VERSION)" = "glibc 2.34"; glibc=ON ;;
    "linux-$arch-musl") test -e "/lib/ld-musl-$(uname -m).so.1" ;;
    *) echo "Requested $target on a Linux $arch builder" >&2; exit 1 ;;
esac

cmake -S . -B "build/$target" -DCMAKE_BUILD_TYPE=Release -DVOXITECT_GLIBC="$glibc"
cmake --build "build/$target" --target imgui-java64 --parallel "${BUILD_JOBS:-3}"
cmake --install "build/$target" --strip --prefix "build/platforms/$target"
library="build/platforms/$target/libimgui-java64.so"
readelf -WhdV "$library"
case "$target" in
    *-musl) readelf -Wd "$library" | grep -F "libc.musl-$(uname -m).so.1" ;;
    *-glibc)
        readelf -Wd "$library" | grep -F '[libc.so.6]'
        readelf -WV "$library" | awk '
            $2 == "Name:" && $3 ~ /^(GLIBCXX_|CXXABI_|GLIBC_)/ {
                split($3, v, /[_.]/)
                if ($3 !~ /^GLIBC_2\.[0-9]+(\.[0-9]+)?$/ || v[3] + 0 > 34 || (v[3] == 34 && v[4] + 0 > 0)) {
                    print "Incompatible runtime symbol version: " $3 > "/dev/stderr"
                    exit 1
                }
            }'
        ;;
esac
sha256sum "$library"
