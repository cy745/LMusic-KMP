param([Parameter(Mandatory=$true)][string]$ZipPath)
$ErrorActionPreference = 'Stop'

# Exercise the actual distribution with no launcher arguments, a Unicode path
# and a different working directory. Never target an installed Player by name.
$root = Join-Path ([IO.Path]::GetTempPath()) ("lmusic-portable-" + [guid]::NewGuid())
$app = Join-Path $root ("LMusic " + [char]0x4FBF + [char]0x643A + " " + [char]0x5E94 + [char]0x7528)
$stderr = Join-Path $root 'stderr.log'
$otherStderr = Join-Path $root 'second.log'
$player = $null
$other = $null
try {
    Expand-Archive -LiteralPath $ZipPath -DestinationPath $app
    $player = Start-Process -FilePath (Join-Path $app 'Player.exe') -WorkingDirectory $root `
        -WindowStyle Hidden -RedirectStandardError $stderr -PassThru
    # Two near-simultaneous launches must never open two writers on one profile.
    $other = Start-Process -FilePath (Join-Path $app 'Player.exe') -WorkingDirectory $root `
        -WindowStyle Hidden -RedirectStandardError $otherStderr -PassThru
    $deadline = [DateTime]::UtcNow.AddSeconds(45)
    while (!$player.HasExited -and !$other.HasExited) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Duplicate portable instance did not exit' }
        Start-Sleep -Milliseconds 100
    }
    if ($player.HasExited) { $player, $other = $other, $player }
    if ($other.ExitCode -ne 0) { throw "Duplicate launch failed ($($other.ExitCode))" }
    do {
        if ($player.WaitForExit(500)) { throw "Player exited during startup ($($player.ExitCode))" }
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Incomplete portable profile in the Unicode application directory' }
    } until ((Test-Path "$app/data/db/native/*.db" -PathType Leaf) -and
        (Test-Path -LiteralPath "$app/data/settings.json" -PathType Leaf) -and
        (Test-Path -LiteralPath "$app/data/desktop-cache/plan-b-catalog" -PathType Container) -and
        (Test-Path -LiteralPath "$app/data/desktop-cache/plan-b-content" -PathType Container))
    if ($player.WaitForExit(3000)) { throw "Player exited after database creation ($($player.ExitCode))" }
    if (Get-ChildItem -LiteralPath $root -Directory -Force | Where-Object { $_.FullName -ne $app }) {
        throw 'Profile leaked outside the portable application directory'
    }
    Write-Output "Portable startup passed for $ZipPath"
} catch {
    if (Test-Path -LiteralPath $stderr) { Get-Content -LiteralPath $stderr -Tail 40 }
    if (Test-Path -LiteralPath $otherStderr) { Get-Content -LiteralPath $otherStderr -Tail 40 }
    throw
} finally {
    foreach ($process in @($player, $other)) {
        if ($process -and !$process.HasExited) {
            $null = $process.CloseMainWindow()
            if (!$process.WaitForExit(3000)) { $process.Kill(); $process.WaitForExit() }
        }
    }
    if ((Test-Path -LiteralPath $root) -and (Resolve-Path -LiteralPath $root).Path -eq $root) {
        Remove-Item -LiteralPath $root -Recurse -Force
    }
}
