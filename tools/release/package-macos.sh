#!/usr/bin/env bash
set -euo pipefail
test "$(uname -m)" = arm64
./gradlew :composeApp:vlcSetup --no-configuration-cache
# Signing and packaging change plugin timestamps, invalidating VLC's build-time cache.
rm -f lplayer/src/jvmMain/assets/macos/vlc/plugins/plugins.dat
./gradlew "$@" --no-configuration-cache
# jpackage can succeed even when Finder failed to create the Applications alias.
volume=$(mktemp -d)
trap 'rmdir "$volume"' EXIT
hdiutil attach composeApp/build/compose/binaries/main-release/dmg/*.dmg -readonly -nobrowse -quiet -mountpoint "$volume"
trap 'hdiutil detach "$volume" -quiet && rmdir "$volume"' EXIT
app="$volume/com.lalilu.lmusic.app/Contents/app"
java --class-path "$app/*" tools/release/CheckDesktop.java
test -s "$app/resources/vlc/libvlc.dylib"
test -d "$app/resources/vlc/plugins"
test -e "$volume/Applications" || { echo "DMG is missing the Applications shortcut" >&2; exit 1; }
