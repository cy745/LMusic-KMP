#!/usr/bin/env bash
# Apply the same desktop runtime requirements to Release and Snapshot packages.
set -euo pipefail
[[ $# == 1 && -s "$1" ]]
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
root="$work/package"
dpkg-deb -R "$1" "$root"
# Debian sorts ~beta before stable, then compares the numeric build suffix.
version="${VERSION/-beta./~beta.}+${BUILD_ID}"
sed -i "s/^Version: .*/Version: $version/" "$root/DEBIAN/control"
app="$root/opt/com.lalilu.lmusic/lib/app"
java --class-path "$app/*" tools/release/CheckDesktop.java

# xdg-desktop-menu requires both directories even on minimal Debian installations.
mkdir -p "$root/usr/share/desktop-directories" "$root/usr/share/applications"
sed -i '/^Depends:/s/$/, libvlc5, libvlccore9, vlc-plugin-base/' "$root/DEBIAN/control"
grep -q '^Depends: .*vlc-plugin-base' "$root/DEBIAN/control"
mkdir -p "$app/resources/vlc"
for library in libvlc.so.5 libvlccore.so.9 vlc/plugins; do
    ln -s "/usr/lib/x86_64-linux-gnu/$library" "$app/resources/vlc/"
done
dpkg-deb --root-owner-group --build "$root" "$1"
[[ $(dpkg-deb -f "$1" Version) == "$version" ]]
