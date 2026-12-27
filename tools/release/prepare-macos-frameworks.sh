#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
lib=$1
identity=$2
vlc=composeApp/build/vlc/macos/vlc
mkdir -p "$lib/plugins"
cp -L build/native/lib/libtag{,_c}.2.dylib "$lib/"
for src in "$vlc"/libvlc*.dylib "$vlc"/plugins/*.dylib; do
    dst="$lib/${src#"$vlc"/}"
    case " $(lipo -archs "$src") " in
        " arm64 ") cp "$src" "$dst" ;;
        *" arm64 "*) lipo "$src" -thin arm64 -output "$dst" ;;
        *) [[ "$src" == "$vlc"/plugins/* ]] || exit 1 ;;
    esac
done
python3 tools/release/sign_macos.py "$identity" "$lib"/*.dylib "$lib"/plugins/*.dylib
