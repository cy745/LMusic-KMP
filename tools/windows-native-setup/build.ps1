# Build local assets only. Snapshot CI overrides the archived build via LMUSIC_SNAPSHOT_BUILD.
param([Parameter(Mandatory=$true)][string]$Version,
      [Parameter(ValueFromRemainingArguments)] [string[]]$GradleOptions)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/../..").Path
$notes = "$project/CHANGELOG.md"
python -X utf8 "$PSScriptRoot/release.py" $Version --metadata $notes | Out-Null
if ($LASTEXITCODE) { throw 'Check version and CHANGELOG.md' }
python -B "$PSScriptRoot/player_okio.py"
if ($LASTEXITCODE) { throw 'Windows resource reader build failed' }
$repo = (Resolve-Path "$project/build/release/reader/framework").Path
& "$project/gradlew.bat" -p $project --no-configuration-cache --max-workers=3 @GradleOptions `
    '-Dorg.gradle.jvmargs=-Xmx5g' '-Pkotlin.daemon.jvmargs=-Xmx3g' `
    '-Plalilu.enable.native.desktop=true' '-Plalilu.disable.ios.targets=true' `
    "-Plmusic.windows.reader=$repo" "-Plmusic.windows.version=$Version" `
    :windowsSetup:packageWindowsInstaller
if ($LASTEXITCODE) { throw 'Windows packaging failed' }
$output = "$project/build/release/$Version"
python -X utf8 "$PSScriptRoot/release.py" $Version --changelog $notes `
    --input "$PSScriptRoot/build/native-desktop/windows" --output $output
if ($LASTEXITCODE) { throw 'Release asset validation failed' }
Get-ChildItem -LiteralPath $output
