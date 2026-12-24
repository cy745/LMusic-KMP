# Build local assets only. The version and internal build are declared in CHANGELOG.md.
param([Parameter(Mandatory=$true)][string]$Version,
      [string]$NativeDesktopDir = "$PSScriptRoot/../../../native-desktop",
      [Parameter(ValueFromRemainingArguments)] [string[]]$GradleOptions)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/../..").Path
if (!(Test-Path -LiteralPath "$NativeDesktopDir/windows/sdk/build.gradle.kts" -PathType Leaf)) {
    throw "Windows SDK missing in $NativeDesktopDir. Use -NativeDesktopDir to specify the native-desktop repository."
}
$framework = (Resolve-Path -LiteralPath $NativeDesktopDir).Path
$notes = "$project/CHANGELOG.md"
python -X utf8 "$PSScriptRoot/release.py" $Version --metadata $notes | Out-Null
if ($LASTEXITCODE) { throw 'Check version and CHANGELOG.md' }
Push-Location -LiteralPath $framework
try {
    python -B windows/reader/reader.py
    if ($LASTEXITCODE) { throw 'Windows resource reader build failed' }
    $repo = (Resolve-Path build/release/reader/framework).Path
} finally { Pop-Location }
& "$project/gradlew.bat" -p $project --no-configuration-cache --max-workers=3 @GradleOptions `
    '-Dorg.gradle.jvmargs=-Xmx5g' '-Pkotlin.daemon.jvmargs=-Xmx3g' `
    '-Plalilu.enable.native.desktop=true' '-Plalilu.disable.ios.targets=true' `
    "-Plmusic.windows.reader=$repo" "-Plmusic.windows.version=$Version" `
    "-PnativeDesktopDir=$framework" :windowsSetup:packageWindowsInstaller
if ($LASTEXITCODE) { throw 'Windows packaging failed' }
$output = "$project/build/release/$Version"
python -X utf8 "$PSScriptRoot/release.py" $Version --changelog $notes `
    --input "$PSScriptRoot/build/native-desktop/windows" --output $output
if ($LASTEXITCODE) { throw 'Release asset validation failed' }
Get-ChildItem -LiteralPath $output
