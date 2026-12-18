# Run from the Gradle task's private temporary directory, with Payload.wxs and License.rtf.
param(
    [Parameter(Mandatory)][string]$Image,
    [Parameter(Mandatory)][string]$Version,
    [Parameter(Mandatory)][string]$Output
)
$ErrorActionPreference = 'Stop'
# Gradle may inherit PowerShell 7's module path. Load the matching Windows PowerShell modules.
$env:PSModulePath = "$PSHOME\Modules"
$env:TEMP = $env:TMP = [IO.Directory]::CreateDirectory((Join-Path $PWD 'temp')).FullName
$archive = Join-Path $PWD 'wix314-binaries.zip'
$sha256 = '6AC824E1642D6F7277D0ED7EA09411A508F6116BA6FAE0AA5F2C7DAA2FF43D31'
if (!(Test-Path -LiteralPath $archive) -or (Get-FileHash -LiteralPath $archive).Hash -ne $sha256) {
    $uri = 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip'
    curl.exe --fail --location --retry 3 --output $archive $uri
    if ($LASTEXITCODE -or (Get-FileHash -LiteralPath $archive).Hash -ne $sha256) {
        throw 'Cannot verify WiX 3.14.1 binaries'
    }
}
Expand-Archive -LiteralPath $archive -DestinationPath .\wix -Force

$vswhere = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Microsoft Visual Studio\Installer\vswhere.exe'
$vs = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (!$vs) { throw 'Install Visual Studio C++ x64 build tools and a Windows SDK.' }
$env:LMUSIC_VCVARS = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'
$env:LMUSIC_GUARD = Join-Path $PSScriptRoot 'DirectoryGuard.cpp'
cmd.exe /d /c 'call "%LMUSIC_VCVARS%" >nul && cl /nologo /std:c++17 /EHsc /W4 /WX /O2 /MT /LD "%LMUSIC_GUARD%" msi.lib /link /OUT:DirectoryGuard.dll'
if ($LASTEXITCODE) { throw 'Cannot compile the install directory guard' }

& .\wix\candle.exe -nologo -wx -arch x64 "-dVersion=$Version" "$PSScriptRoot\Product.wxs" .\Payload.wxs
if ($LASTEXITCODE) { throw 'Cannot compile the WiX sources' }
# ICE61 rejects the intentional inclusive upper bound for same-version snapshots.
# test-windows-msi.ps1 checks both Upgrade rows and the downgrade launch condition.
& .\wix\light.exe -nologo -wx -sice:ICE61 -ext WixUIExtension -cultures:en-us -loc "$PSScriptRoot\Strings.wxl" -b $Image -out .\LMusic.msi .\Product.wixobj .\Payload.wixobj
if ($LASTEXITCODE) { throw 'Cannot link or validate the MSI' }
[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($Output)) | Out-Null
Copy-Item -LiteralPath .\LMusic.msi -Destination $Output -Force
