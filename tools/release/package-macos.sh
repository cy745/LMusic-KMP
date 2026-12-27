#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dmg=$1
identity=${2:--}
bin=composeApp/build/bin/macosArm64/releaseExecutable
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
app="$root/LMusic.app"
contents="$app/Contents"
lib="$contents/Frameworks"
mkdir -p "$contents/MacOS" "$contents/Resources"
install -m755 "$bin/composeApp.kexe" "$contents/MacOS/LMusic"
cp "$bin/data.kres" "$contents/Resources/"
cp composeApp/src/main/resources/icons/icon-mac.icns "$contents/Resources/LMusic.icns"
if [[ -n "${3:-}" ]]; then
    cp -R "$3" "$lib"
else
    bash tools/release/prepare-macos-frameworks.sh "$lib" "$identity"
fi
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
python3 tools/release/sign_macos.py "$identity" "$app"
codesign --verify --deep --strict "$app"
ln -s /Applications "$root/Applications"
hdiutil create -ov -volname LMusic -srcfolder "$root" -format UDZO "$dmg"
