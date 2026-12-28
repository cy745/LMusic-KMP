#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
bin=composeApp/build/bin/linuxX64/releaseExecutable
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
app="$root/opt/com.lalilu.lmusic"
mkdir -p "$root/DEBIAN" "$app" "$root/usr/share/applications"
chmod 755 "$root"
install -m755 "$bin/composeApp.kexe" "$app/LMusic"
cp "$bin/data.kres" "$app/"
cp -L build/native/lib/libtag_c.so.2 "$app/"
install -Dm644 composeApp/src/main/resources/icons/icon-desktop-512.png "$root/usr/share/icons/hicolor/512x512/apps/lmusic.png"
cat > "$root/usr/share/applications/lmusic.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=LMusic
Exec=/opt/com.lalilu.lmusic/LMusic
Icon=lmusic
Terminal=false
Categories=AudioVideo;Audio;Player;
EOF
cat > "$root/DEBIAN/control" <<EOF
Package: com.lalilu.lmusic
Version: ${VERSION/-/~}+$BUILD_ID
Architecture: amd64
Maintainer: LMusic <https://github.com/cy745/LMusic-KMP>
Depends: libc6, libcrypt1, libdbus-1-3, libstdc++6, libgcc-s1, zlib1g, libfontconfig1, libgl1, libx11-6, libcurl4 | libcurl4t64, libvlc5, vlc-plugin-base, xdg-utils
Description: LMusic local music player
EOF
ldd "$app/LMusic" | tee "$root/deps.txt"
if grep -q 'not found' "$root/deps.txt"; then exit 1; fi
rm "$root/deps.txt"
dpkg-deb --root-owner-group -Zxz --build "$root" "$1"
