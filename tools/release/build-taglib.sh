#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
src=${TAGLIB_SRC:-"$PWD/build/taglib-src"}
rev=6b2630e588ba9601b2796e3a85f9f694144c754f
if [[ ! -d "$src" ]]; then
    git init -q "$src"
    git -C "$src" fetch --depth=1 https://github.com/cy745/taglib.git "$rev"
    git -C "$src" checkout -q --detach FETCH_HEAD
    git -C "$src" submodule update --init --depth=1 3rdparty/utfcpp
fi
[[ $(git -C "$src" rev-parse HEAD) == "$rev" ]]
[[ $(git -C "$src/3rdparty/utfcpp" rev-parse HEAD) == df857efc5bbc2aa84012d865f7d7e9cccdc08562 ]]
rpath='$ORIGIN'
shared=OFF
if [[ $(uname -s) == Darwin ]]; then rpath=@loader_path; shared=ON; fi
cmake -S "$src" -B build/taglib -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=$shared -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DBUILD_TESTING=OFF -DBUILD_BINDINGS=ON -DCMAKE_INSTALL_LIBDIR=lib \
    -DCMAKE_INSTALL_PREFIX="$PWD/build/native" -DCMAKE_INSTALL_RPATH="$rpath"
cmake --build build/taglib --parallel 5
cmake --install build/taglib
if [[ $(uname -s) == Darwin ]]; then
    lib="$PWD/build/native/lib"
    install_name_tool -id @rpath/libtag.2.dylib "$lib/libtag.2.dylib"
    install_name_tool -id @rpath/libtag_c.2.dylib -change "$lib/libtag.2.dylib" @rpath/libtag.2.dylib "$lib/libtag_c.2.dylib"
    codesign --force -s - "$lib/libtag.2.dylib"
    codesign --force -s - "$lib/libtag_c.2.dylib"
else
    # VLC's metadata plugin can use a different TagLib ABI. Keep all C++ symbols private.
    lib="$PWD/build/native/lib"
    echo '{ global: taglib_*; local: *; };' > build/taglib.map
    c++ -shared -Wl,-soname,libtag_c.so.2 -Wl,--version-script=build/taglib.map -Wl,-z,defs \
        -Wl,--whole-archive "$lib/libtag_c.a" -Wl,--no-whole-archive "$lib/libtag.a" -lz \
        -o "$lib/libtag_c.so.2"
    ln -sf libtag_c.so.2 "$lib/libtag_c.so"
    # Kotlin/Native uses its own sysroot. Expose only the host fontconfig SONAME.
    fontconfig=$(ldconfig -p | awk '/libfontconfig.so.1 .*x86-64/ && !found {print $NF; found=1}')
    test -f "$fontconfig"
    ln -sf "$fontconfig" build/native/lib/libfontconfig.so
fi
