#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dmg=$1
identity=${2:--}
sign=(--force --sign "$identity")
if [[ "$identity" != - ]]; then sign+=(--timestamp --options runtime); fi
bin=composeApp/build/bin/macosArm64/releaseExecutable
vlc=composeApp/build/vlc/macos/vlc
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
app="$root/LMusic.app"
contents="$app/Contents"
lib="$contents/Frameworks"
mkdir -p "$lib/plugins" "$contents/MacOS" "$contents/Resources"
install -m755 "$bin/composeApp.kexe" "$contents/MacOS/LMusic"
cp "$bin/data.kres" "$contents/Resources/"
cp composeApp/src/main/resources/icons/icon-mac.icns "$contents/Resources/LMusic.icns"
cp -L build/native/lib/libtag{,_c}.2.dylib "$lib/"
for src in "$vlc"/libvlc*.dylib "$vlc"/plugins/*.dylib; do
    dst="$lib/${src#"$vlc"/}"
    case " $(lipo -archs "$src") " in
        " arm64 ") cp "$src" "$dst" ;;
        *" arm64 "*) lipo "$src" -thin arm64 -output "$dst" ;;
        *) [[ "$src" == "$vlc"/plugins/* ]] || exit 1 ;;
    esac
done
cat > "$contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>com.lalilu.lmusic</string>
<key>CFBundleName</key><string>LMusic</string>
<key>CFBundleExecutable</key><string>LMusic</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleIconFile</key><string>LMusic.icns</string>
<key>CFBundleShortVersionString</key><string>${VERSION%%-*}</string>
<key>CFBundleVersion</key><string>$BUILD_ID</string>
<key>LSApplicationCategoryType</key><string>public.app-category.music</string>
<key>NSHighResolutionCapable</key><true/>
<key>NSMusicUsageDescription</key><string>读取你选择的音乐文件夹。</string>
<key>NSLocalNetworkUsageDescription</key><string>访问你配置的局域网音乐服务。</string>
</dict></plist>
EOF
plutil -lint "$contents/Info.plist"
for file in "$lib"/*.dylib "$lib"/plugins/*.dylib; do
    codesign "${sign[@]}" "$file"
done
codesign "${sign[@]}" "$app"
codesign --verify --deep --strict "$app"
ln -s /Applications "$root/Applications"
hdiutil create -ov -volname LMusic -srcfolder "$root" -format UDZO "$dmg"
