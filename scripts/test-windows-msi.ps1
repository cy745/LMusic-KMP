# LM-1. The default mode actually invokes msiexec, only on a disposable GitHub-hosted VM.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$MsiPath,
    [string]$UpgradeMsiPath,
    [switch]$InspectOnly
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$Family = '{D393693D-932A-368F-8F60-496253A4A739}'
$Installer = New-Object -ComObject WindowsInstaller.Installer

function Get-Rows($Database, [string]$Query) {
    $view = $Database.OpenView($Query)
    try {
        [void]$view.Execute()
        while ($row = $view.Fetch()) { $row }
    } finally { [void]$view.Close() }
}

function Get-LMusicPackage([string]$Path) {
    $full = (Get-Item -LiteralPath $Path).FullName
    $db = $Installer.OpenDatabase($full, 0)
    $props = @{}
    foreach ($row in Get-Rows $db 'SELECT Property, Value FROM Property') {
        $props[$row.StringData(1)] = $row.StringData(2)
    }
    if ($props.UpgradeCode -ne $Family -or $props.ProductName -ne 'LMusic') {
        throw "Unexpected product or upgrade family in $full"
    }
    # Replace ICE61's strict upper bound with the exact same-version snapshot policy.
    $rules = @(Get-Rows $db 'SELECT UpgradeCode, VersionMin, VersionMax, Attributes, ActionProperty FROM Upgrade')
    $replace = @($rules | Where-Object { $_.StringData(5) -eq 'WIX_UPGRADE_DETECTED' })
    $detect = @($rules | Where-Object { $_.StringData(5) -eq 'WIX_DOWNGRADE_DETECTED' })
    $conditions = @(Get-Rows $db 'SELECT `Condition` FROM LaunchCondition' | ForEach-Object { $_.StringData(1) })
    # 0x201 migrates features and includes VersionMax. 0x002 only detects newer installs.
    if ($rules.Count -ne 2 -or $replace.Count -ne 1 -or $detect.Count -ne 1 -or
        $replace[0].StringData(1) -ne $Family -or $detect[0].StringData(1) -ne $Family -or
        $replace[0].StringData(2) -or $replace[0].StringData(3) -ne $props.ProductVersion -or
        $replace[0].IntegerData(4) -ne 0x201 -or $detect[0].IntegerData(4) -ne 0x002 -or
        $detect[0].StringData(2) -ne $props.ProductVersion -or $detect[0].StringData(3) -or
        $conditions -notcontains 'NOT WIX_DOWNGRADE_DETECTED') {
        throw "Unsafe upgrade or downgrade policy in $full"
    }
    $tables = @(Get-Rows $db 'SELECT Name FROM _Tables' | ForEach-Object { $_.StringData(1) })
    if ($tables -contains 'RemoveFile' -or $tables -match 'RemoveFolderEx') {
        throw "Unexpected file removal table in $full"
    }
    foreach ($row in Get-Rows $db 'SELECT Action, Type, Source, Target FROM CustomAction') {
        $name = $row.StringData(1)
        if ($name -in 'CheckDirectory', 'RestoreParent') {
            if ($row.IntegerData(2) -ne 1 -or $row.StringData(3) -ne 'Guard' -or $row.StringData(4) -ne $name) {
                throw "Directory check is missing or can be ignored: $name"
            }
        } elseif ($name -notin 'WixUIValidatePath', 'WixUIPrintEula', 'SetARPINSTALLLOCATION') {
            throw "Unexpected custom action: $name"
        }
    }
    $sequence = @{}
    foreach ($row in Get-Rows $db 'SELECT Action, Sequence FROM InstallExecuteSequence') {
        $sequence[$row.StringData(1)] = $row.IntegerData(2)
    }
    if (!($sequence.RestoreParent -lt $sequence.CostInitialize -and
          $sequence.CostFinalize -lt $sequence.CheckDirectory -and
          $sequence.CheckDirectory -lt $sequence.InstallValidate -and
          $sequence.InstallValidate -lt $sequence.RemoveExistingProducts)) {
        throw 'Missing or incorrectly sequenced directory protection'
    }
    $components = @(Get-Rows $db 'SELECT Component, ComponentId FROM Component' |
        ForEach-Object { $_.StringData(1) + '=' + $_.StringData(2) } | Sort-Object)
    $files = @(Get-Rows $db 'SELECT FileName FROM File' | ForEach-Object { $_.StringData(1) })
    if ($files.Count -ne $components.Count -or !($files -match '(^|\|)com\.lalilu\.lmusic\.exe$')) {
        throw 'Expected one component per payload file, including the launcher'
    }
    Write-Host "$full -- $($props.ProductCode), $($files.Count) files"
    return @{ Path = $full; Code = $props.ProductCode; Version = $props.ProductVersion; Components = $components }
}

$first = Get-LMusicPackage $MsiPath
if ($UpgradeMsiPath) {
    $second = Get-LMusicPackage $UpgradeMsiPath
    if ($second.Code -eq $first.Code -or $second.Version -ne $first.Version -or
        (Compare-Object $first.Components $second.Components)) {
        throw 'Expected a new ProductCode, the same version and identical component codes'
    }
}
if ($InspectOnly) { return }
if (!$UpgradeMsiPath -or $env:GITHUB_ACTIONS -ne 'true' -or $env:LMUSIC_RUNNER_ENVIRONMENT -ne 'github-hosted') {
    throw 'Install tests require two builds and a disposable GitHub-hosted Windows runner. Use -InspectOnly locally.'
}

$uninstall = 'SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall'
foreach ($hive in 'HKLM:', 'HKCU:') {
    foreach ($key in $uninstall, 'SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall') {
        $base = Join-Path $hive $key
        if (Test-Path -LiteralPath $base) {
            foreach ($entry in Get-ChildItem -LiteralPath $base) {
                if ($entry.GetValue('DisplayName') -match 'LMusic' -or $entry.PSChildName -in $first.Code, $second.Code) {
                    throw "Existing installation detected at $entry"
                }
            }
        }
    }
}
$root = (New-Item -ItemType Directory -Path (Join-Path $env:RUNNER_TEMP "lmusic-$([guid]::NewGuid())")).FullName
Write-Host "Test files and verbose MSI logs in $root"
$parent = Join-Path $root 'empty parent'
$app = Join-Path $parent 'LMusic'
$sentinels = @{}
function Add-Sentinel([string]$Path) {
    $sentinels[$Path] = [guid]::NewGuid().ToString()
    New-Item -ItemType File -Path $Path -Value $sentinels[$Path] | Out-Null
}
function Invoke-TestMsi([string]$Name, [string]$Arguments, [int]$Expected = 0) {
    $log = Join-Path $root "$Name.log"
    $argsLine = "$Arguments /qn /norestart /l*v ""$log"""
    $process = Start-Process msiexec.exe -ArgumentList $argsLine -WindowStyle Hidden -PassThru -Wait
    Write-Host "$Name returned $($process.ExitCode), expected $Expected"
    if ($process.ExitCode -ne $Expected -or
        ($Expected -eq 1603 -and (Get-Content -LiteralPath $log -Raw) -notmatch 'LMUSIC_UNSAFE_DIRECTORY')) {
        Get-Content -LiteralPath $log -Tail 50
        throw "$Name returned $($process.ExitCode), expected $Expected. See $log"
    }
    foreach ($path in $sentinels.Keys) {
        if ([IO.File]::ReadAllText($path) -cne $sentinels[$path]) { throw "Changed sentinel $path" }
    }
    Write-Host "$Name preserved all $($sentinels.Count) sentinel files"
}
function Assert-Installed($Package, [string]$Location) {
    $key = Get-Item -LiteralPath "HKLM:\$uninstall\$($Package.Code)"
    $launcher = Join-Path $Location 'com.lalilu.lmusic.exe'
    if ($key.GetValue('InstallLocation').TrimEnd('\') -ne $Location -or !(Test-Path -LiteralPath $launcher -PathType Leaf)) {
        throw "Unexpected installation location. Refusing to uninstall $($Package.Code)"
    }
    $vlc = Join-Path $Location 'app\resources\vlc'
    foreach ($name in 'libvlc.dll', 'libvlccore.dll', 'plugins\access\libhttp_plugin.dll',
             'plugins\access\libhttps_plugin.dll', 'plugins\access\libimem_plugin.dll') {
        $file = Get-Item -LiteralPath (Join-Path $vlc $name)
        if ($file.PSIsContainer -or !$file.Length) { throw "Invalid VLC file $name" }
    }
    Write-Host "Verified VLC runtime and access plugins in $vlc"
}

$defaultApp = Join-Path ([Environment]::GetFolderPath('ProgramFiles')) 'LMusic'
if (Test-Path -LiteralPath $defaultApp) { throw 'Default LMusic directory already exists' }
Add-Sentinel (Join-Path $root 'outside.txt')
$occupied = (New-Item -ItemType Directory -Path (Join-Path $root 'with-file')).FullName
Add-Sentinel (Join-Path $occupied 'personal.txt')
$nested = (New-Item -ItemType Directory -Path (Join-Path $root 'with-child')).FullName
$child = New-Item -ItemType Directory -Path (Join-Path $nested 'empty-child')
foreach ($path in $occupied, $nested) {
    Invoke-TestMsi "reject-$(Split-Path $path -Leaf)" "/i ""$($first.Path)"" INSTALLDIR=""$path""" 1603
    if ((Test-Path -LiteralPath (Join-Path $path 'LMusic')) -or !(Test-Path -LiteralPath $child.FullName) -or
        (Test-Path -LiteralPath "HKLM:\$uninstall\$($first.Code)")) { throw 'Rejected install changed disk or registry' }
}

New-Item -ItemType Directory -Path $parent | Out-Null
Invoke-TestMsi 'install' "/i ""$($first.Path)"" INSTALLDIR=""$parent"""
Assert-Installed $first $app
Add-Sentinel (Join-Path $parent 'parent.txt')
Add-Sentinel (Join-Path $app 'personal.txt')
Add-Sentinel (Join-Path $app 'app\personal.txt')
Add-Sentinel (Join-Path $app 'app\resources\vlc\plugins\access\personal.txt')
$redirect = (New-Item -ItemType Directory -Path (Join-Path $root 'redirect')).FullName
Invoke-TestMsi 'reject-upgrade-redirect' "/i ""$($second.Path)"" INSTALLDIR=""$redirect""" 1603
Assert-Installed $first $app
if ((Test-Path -LiteralPath (Join-Path $redirect 'LMusic')) -or (Test-Path -LiteralPath "HKLM:\$uninstall\$($second.Code)")) {
    throw 'Rejected upgrade changed the installation'
}
# Do not pass INSTALLDIR. The upgrade and uninstall must recover the original custom path.
Invoke-TestMsi 'upgrade' "/i ""$($second.Path)"""
Assert-Installed $second $app
if (Test-Path -LiteralPath "HKLM:\$uninstall\$($first.Code)") { throw 'Old product still registered' }
Invoke-TestMsi 'uninstall' "/x $($second.Code)"
if (Test-Path -LiteralPath "HKLM:\$uninstall\$($second.Code)") { throw 'Product still registered' }
foreach ($file in Get-ChildItem -LiteralPath $parent -Recurse -Force -File) {
    if (!$sentinels.ContainsKey($file.FullName)) { throw "Unexpected leftover $file" }
}

# Simulate only the old product's registration on this disposable runner. No legacy binaries,
# file components, upgrade actions or uninstaller are used. The VM owns this temporary fixture.
$legacy = (New-Item -ItemType Directory -Path (Join-Path $root 'legacy')).FullName
$inside = (New-Item -ItemType Directory -Path (Join-Path $legacy 'empty')).FullName
$stub = [guid]::NewGuid().ToString('B').ToUpperInvariant()
$wix = Join-Path $PSScriptRoot '..\composeApp\build\tmp\packageLMusicMsi\wix'
@"
<Wix xmlns="http://schemas.microsoft.com/wix/2006/wi">
  <Product Id="$stub" Name="LM-1 registration fixture" Manufacturer="LMusic tests" Language="1033"
           Version="1.0.0" UpgradeCode="{65B349C7-43D5-3CD8-A072-57E4811AB896}">
    <Package InstallerVersion="500" InstallScope="perMachine" Platform="x64"/>
    <Property Id="ARPINSTALLLOCATION" Value="$legacy"/>
    <Directory Id="TARGETDIR" Name="SourceDir">
      <Directory Id="ProgramFiles64Folder">
        <Component Id="Marker" Win64="yes" Guid="*">
          <RegistryValue Root="HKLM" Key="Software\LMusicTest\$stub" Value="fixture" Type="string" KeyPath="yes"/>
        </Component>
      </Directory>
    </Directory>
    <Feature Id="Test" Level="1"><ComponentRef Id="Marker"/></Feature>
  </Product>
</Wix>
"@ | Set-Content -Encoding UTF8 -LiteralPath "$root\fixture.wxs"
& "$wix\candle.exe" -nologo -arch x64 -out "$root\fixture.wixobj" "$root\fixture.wxs"
if ($LASTEXITCODE) { throw 'Fixture compilation failed' }
& "$wix\light.exe" -nologo -out "$root\fixture.msi" "$root\fixture.wixobj"
if ($LASTEXITCODE) { throw 'Fixture linking failed' }
Invoke-TestMsi 'register-fixture' "/i ""$root\fixture.msi"""
function Assert-Fixture {
    if ((Get-Item -LiteralPath "HKLM:\$uninstall\$stub").GetValue('InstallLocation').TrimEnd('\') -ne $legacy) {
        throw 'Missing or changed legacy registration fixture'
    }
}
Assert-Fixture
Invoke-TestMsi 'reject-legacy-overlap' "/i ""$($first.Path)"" INSTALLDIR=""$inside""" 1603
if ((Test-Path -LiteralPath (Join-Path $inside 'LMusic')) -or (Test-Path -LiteralPath "HKLM:\$uninstall\$($first.Code)")) {
    throw 'Rejected overlapping install changed disk or registry'
}

# The default Program Files parent is non-empty by design. Its LMusic child must be new.
if (Test-Path -LiteralPath $defaultApp) { throw 'Custom install wrote to the default location' }
Invoke-TestMsi 'install-default' "/i ""$($second.Path)"""
Assert-Installed $second $defaultApp
Invoke-TestMsi 'uninstall-default' "/x $($second.Code)"
Assert-Fixture
if ((Test-Path -LiteralPath "HKLM:\$uninstall\$($second.Code)") -or (Test-Path -LiteralPath $defaultApp)) {
    throw 'Default installation left files or a registration behind'
}
Write-Host 'LM-1 passed. All personal files survived upgrade and uninstall.'
