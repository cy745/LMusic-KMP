# Run on the clean Windows release runner after checking out the pinned sources.
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$patch = Resolve-Path 'docs/patches/desktop-native-window-atomic-resize.patch'
Push-Location .compose-port
try {
    git apply $patch
    python -X utf8 scripts/compose-fork/sync.py
    $env:PUBLISH_VERSION = '1.13.0-2'
    $tasks = @(
        ':compose:ui:ui:publishKotlinMultiplatformPublicationToMavenLocal'
        ':compose:ui:ui:publishMingwX64PublicationToMavenLocal'
        ':compose:desktop:native:desktop-native-window:publishKotlinMultiplatformPublicationToMavenLocal'
        ':compose:desktop:native:desktop-native-window:publishMingwX64PublicationToMavenLocal'
    )
    ./gradlew.bat --no-configuration-cache --max-workers=2 @tasks
} finally {
    Remove-Item Env:PUBLISH_VERSION -ErrorAction SilentlyContinue
    Pop-Location
}

# Bootstrap this project's Kotlin/Native compiler before the resource reader calls it.
$bootstrap = @(
    '-Plalilu.disable.ios.targets=true'
    '-Plalilu.enable.native.desktop=true'
    "-PnativeDesktopDir=$PWD/.native-desktop"
    ':windowsSdk:compileKotlinMingwX64'
)
./gradlew.bat --no-configuration-cache --max-workers=2 @bootstrap
$cache = "$HOME/.gradle/caches/modules-2/files-2.1/com.squareup.okio/okio-mingwx64/3.18.2"
$hash = '38820a61d9028dde0f91011bc649fb5d25f2892e'
$name = 'okio-mingwx64-3.18.2-sources.jar'
New-Item -ItemType Directory -Force "$cache/$hash" | Out-Null
# The reader checks the pinned SHA-256 before extracting sources.
Invoke-WebRequest "https://repo.maven.apache.org/maven2/com/squareup/okio/okio-mingwx64/3.18.2/$name" -OutFile "$cache/$hash/$name"
