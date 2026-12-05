<#
.SYNOPSIS
    测量 Desktop 端的启动耗时与内存占用，输出可对比的 JSON + 表格。

.DESCRIPTION
    JVM 版和 Kotlin/Native 版共用这一把尺子，结果才能直接对比。

    指标：
      WindowMs   进程启动 -> 顶层窗口出现（可见、带标题）
      PaintMs    进程启动 -> 首帧画出来（PrintWindow 抓到非纯色内容）
      Rss5/15/30 第 5/15/30 秒的工作集（MB）
      PeakRss    采样窗口内工作集峰值（MB）
      CpuSec     第 30 秒累计 CPU 时间（秒）
      Threads    结束时线程数

    两种启动方式：
      -Exe <path>          直接跑可执行文件（打包产物 / 原生 exe）
      -CommandFile <path>  文件里存一整行命令行（第一段是可执行文件，后面是参数）

.PARAMETER Runs
    跑几轮。第 1 轮记为 cold，其余为 warm，汇总给 warm 的中位数。

.PARAMETER SampleSeconds
    每轮从启动起采样多少秒。

.EXAMPLE
    .\scripts\measure-desktop-startup.ps1 -Exe composeApp/dist/LMusic.exe
    .\scripts\measure-desktop-startup.ps1 -CommandFile build\run-cmdline.txt -OutFile build\baseline-jvm.json
#>
[CmdletBinding(DefaultParameterSetName = 'Exe')]
param(
    [Parameter(ParameterSetName = 'Exe')]
    [string]$Exe = "composeApp/build/compose/binaries/main/app/com.lalilu.lmusic/com.lalilu.lmusic.exe",

    [Parameter(ParameterSetName = 'Cmd')]
    [string]$CommandFile,

    [string]$WindowClass = "",

    [int]$Runs = 5,
    [int]$SampleSeconds = 30,
    [int]$WindowTimeoutSeconds = 90,
    [string]$OutFile = "build/desktop-baseline.json"
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

Add-Type -AssemblyName System.Drawing

if (-not ("MeasureWin32" -as [type])) {
    Add-Type @"
using System;
using System.Text;
using System.Collections.Generic;
using System.Runtime.InteropServices;

public class MeasureWin32 {
    public delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr l);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, uint nFlags);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowTextW(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetClassName(IntPtr h, StringBuilder s, int n);
    public struct RECT { public int Left; public int Top; public int Right; public int Bottom; }

    // 找到该进程第一个"可见且带标题"的顶层窗口，没有就返回 Zero。
    // classFilter 非空时只认这个窗口类，用来跳过控制台窗口之类。
    public static IntPtr FindVisibleWindow(uint targetPid, string classFilter) {
        IntPtr found = IntPtr.Zero;
        EnumWindows((h, l) => {
            uint pid;
            GetWindowThreadProcessId(h, out pid);
            if (pid != targetPid) return true;
            if (!IsWindowVisible(h)) return true;
            var cls = new StringBuilder(256);
            GetClassName(h, cls, 256);
            if (!string.IsNullOrEmpty(classFilter) && cls.ToString() != classFilter) return true;
            var sb = new StringBuilder(512);
            GetWindowTextW(h, sb, 512);
            if (sb.Length == 0) return true;
            found = h;
            return false;
        }, IntPtr.Zero);
        return found;
    }
}
"@
}

# 首帧判定：PrintWindow 抓一张降采样到 32x32，颜色种类太少就当还没画出来。
function Test-Painted {
    param([IntPtr]$Hwnd)

    if ($Hwnd -eq [IntPtr]::Zero -or $Hwnd -eq $null) { return $false }

    $rect = New-Object MeasureWin32+RECT
    if (-not [MeasureWin32]::GetWindowRect($Hwnd, [ref]$rect)) { return $false }
    $w = $rect.Right - $rect.Left
    $h = $rect.Bottom - $rect.Top
    if ($w -lt 64 -or $h -lt 64) { return $false }

    $bmp = New-Object System.Drawing.Bitmap($w, $h)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $hdc = $g.GetHdc()
    $ok = [MeasureWin32]::PrintWindow($Hwnd, $hdc, 2)
    $g.ReleaseHdc($hdc)
    $g.Dispose()
    if (-not $ok) { $bmp.Dispose(); return $false }

    $small = New-Object System.Drawing.Bitmap($bmp, 32, 32)
    $bmp.Dispose()

    $seen = @{}
    for ($x = 0; $x -lt 32; $x += 2) {
        for ($y = 0; $y -lt 32; $y += 2) {
            $c = $small.GetPixel($x, $y)
            $seen["$($c.R),$($c.G),$($c.B)"] = 1
        }
    }
    $small.Dispose()
    return ($seen.Count -ge 4)
}

function Get-Median {
    param([double[]]$Values)
    $vals = @($Values | Where-Object { $_ -ne $null -and -not [double]::IsNaN($_) })
    if ($vals.Count -eq 0) { return $null }
    $sorted = @($vals | Sort-Object)
    $n = $sorted.Count
    if ($n % 2 -eq 1) { return [double]$sorted[[int](($n - 1) / 2)] }
    return ([double]$sorted[$n / 2 - 1] + [double]$sorted[$n / 2]) / 2
}

# ---- 解析被测目标 ----
if ($PSCmdlet.ParameterSetName -eq 'Cmd') {
    if (-not (Test-Path $CommandFile)) { throw "找不到命令行文件: $CommandFile" }
    $line = (Get-Content $CommandFile -Raw).Trim()
    if (-not $line) { throw "命令行文件是空的: $CommandFile" }
    $m = [regex]::Match($line, '^(?:"([^"]+)"|(\S+))\s*(.*)$', 'Singleline')
    $targetExe = if ($m.Groups[1].Success) { $m.Groups[1].Value } else { $m.Groups[2].Value }
    $targetArgs = $m.Groups[3].Value
    $workDir = (Get-Location).Path
    $mode = "cmdline"
    $label = "命令行: $(Split-Path $targetExe -Leaf)"
} else {
    if (-not (Test-Path $Exe)) { throw "找不到可执行文件: $Exe`n先跑: .\gradlew.bat :composeApp:createDistributable" }
    $targetExe = (Resolve-Path $Exe).Path
    $targetArgs = $null
    $workDir = Split-Path $targetExe -Parent
    $mode = "exe"
    $label = $targetExe
}

$exeLeaf = [System.IO.Path]::GetFileNameWithoutExtension($targetExe)
Write-Host "被测    : $label"
Write-Host "模式    : $mode"
Write-Host "轮次    : $Runs"
Write-Host "采样    : ${SampleSeconds}s / 轮"
Write-Host ""

$results = @()

for ($run = 1; $run -le $Runs; $run++) {
    # 清掉上一轮
    Get-CimInstance Win32_Process -Filter "Name='$exeLeaf.exe'" -ErrorAction SilentlyContinue |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 1000

    $stdoutPath = Join-Path $env:TEMP "measure-$exeLeaf-$run-out.txt"
    $stderrPath = Join-Path $env:TEMP "measure-$exeLeaf-$run-err.txt"

    $sw = [System.Diagnostics.Stopwatch]::StartNew()

    $proc = if ($mode -eq 'cmdline') {
        Start-Process -FilePath $targetExe -ArgumentList $targetArgs -WorkingDirectory $workDir -PassThru `
            -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
    } else {
        Start-Process -FilePath $targetExe -WorkingDirectory $workDir -PassThru `
            -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
    }

    $windowMs = [double]::NaN
    $paintMs = [double]::NaN
    $hwnd = [IntPtr]::Zero
    $crashed = $false

    # 找窗口：jpackage 会先起一个转发进程，所以按进程名找所有实例里第一个有窗口的。
    while ($sw.Elapsed.TotalSeconds -lt $WindowTimeoutSeconds) {
        $cands = @(Get-CimInstance Win32_Process -Filter "Name='$exeLeaf.exe'" -ErrorAction SilentlyContinue)
        if ($cands.Count -eq 0 -and $proc.HasExited) { break }
        foreach ($c in $cands) {
            $h2 = [MeasureWin32]::FindVisibleWindow([uint32]$c.ProcessId, $WindowClass)
            if ($h2 -ne [IntPtr]::Zero) {
                $hwnd = $h2
                $windowMs = $sw.Elapsed.TotalMilliseconds
                break
            }
        }
        if ($hwnd -ne [IntPtr]::Zero) { break }
        Start-Sleep -Milliseconds 10
    }

    # 等首帧
    if ($hwnd -ne [IntPtr]::Zero) {
        while ($sw.Elapsed.TotalSeconds -lt $WindowTimeoutSeconds) {
            if (Test-Painted -Hwnd $hwnd) { $paintMs = $sw.Elapsed.TotalMilliseconds; break }
            Start-Sleep -Milliseconds 40
        }
    }

    # 采样内存 / CPU（取工作集最大的那个进程，也就是真正的应用进程）
    $at = @{}
    $peak = 0.0
    $finalRss = 0.0
    $lastCpu = $null
    $lastThreads = 0
    while ($sw.Elapsed.TotalSeconds -lt $SampleSeconds) {
        $live = Get-CimInstance Win32_Process -Filter "Name='$exeLeaf.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.ProcessId } | Select-Object ProcessId, @{n = 'Ws'; e = { $_.WorkingSetSize } }, ThreadCount
        if (-not $live) { $crashed = $true; break }
        $main = $live | Sort-Object Ws -Descending | Select-Object -First 1
        $mb = $main.Ws / 1MB
        if ($mb -gt $peak) { $peak = $mb }
        $finalRss = $mb
        $lastThreads = $main.ThreadCount
        $sec = [int][math]::Floor($sw.Elapsed.TotalSeconds)
        if (-not $at.ContainsKey($sec)) {
            $p = Get-Process -Id $main.ProcessId -ErrorAction SilentlyContinue
            $at[$sec] = @{
                Rss = $mb
                Cpu = if ($p) { $p.TotalProcessorTime.TotalSeconds } else { $null }
            }
            if ($at[$sec].Cpu -ne $null) { $lastCpu = $at[$sec].Cpu }
        }
        Start-Sleep -Milliseconds 250
    }

    $crashed = $crashed -or ($hwnd -eq [IntPtr]::Zero)

    # 收尾
    Get-CimInstance Win32_Process -Filter "Name='$exeLeaf.exe'" -ErrorAction SilentlyContinue |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    try { if (-not $proc.HasExited) { $proc.Kill() } } catch { }
    Start-Sleep -Milliseconds 1000

    $row = [pscustomobject]@{
        Run       = $run
        Kind      = if ($run -eq 1) { "cold" } else { "warm" }
        Crashed   = $crashed
        WindowMs  = if ([double]::IsNaN($windowMs)) { $null } else { [math]::Round($windowMs, 0) }
        PaintMs   = if ([double]::IsNaN($paintMs)) { $null } else { [math]::Round($paintMs, 0) }
        Rss5Mb    = if ($at.ContainsKey(5)) { [math]::Round($at[5].Rss, 0) } else { $null }
        Rss15Mb   = if ($at.ContainsKey(15)) { [math]::Round($at[15].Rss, 0) } else { $null }
        Rss30Mb   = if ($at.ContainsKey(30)) { [math]::Round($at[30].Rss, 0) } else { $null }
        RssFinalMb= [math]::Round($finalRss, 0)
        PeakRssMb = [math]::Round($peak, 0)
        CpuSec    = if ($lastCpu -ne $null) { [math]::Round($lastCpu, 2) } else { $null }
        Threads   = $lastThreads
        Stderr    = $stderrPath
    }
    $results += $row
    Write-Host ("Run {0} [{1}] window={2}ms paint={3}ms rss30={4}MB peak={5}MB cpu={6}s thr={7}" -f `
            $row.Run, $row.Kind, $row.WindowMs, $row.PaintMs, $row.Rss30Mb, $row.PeakRssMb, $row.CpuSec, $row.Threads)
}

$warm = @($results | Where-Object { $_.Kind -eq "warm" })
$okWarm = @($warm | Where-Object { -not $_.Crashed })

$summary = [pscustomobject]@{
    Target         = $label
    Mode           = $mode
    Runs           = $Runs
    WarmOkRuns     = $okWarm.Count
    SampleSeconds  = $SampleSeconds
    MeasuredAt     = (Get-Date).ToString("o")
    ColdWindowMs   = ($results | Where-Object Kind -eq "cold").WindowMs
    MedianWindowMs = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.WindowMs), 0) } else { $null }
    MedianPaintMs  = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.PaintMs), 0) } else { $null }
    MedianRss5Mb   = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.Rss5Mb), 0) } else { $null }
    MedianRss15Mb  = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.Rss15Mb), 0) } else { $null }
    MedianRss30Mb  = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.Rss30Mb), 0) } else { $null }
    MedianRssFinalMb = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.RssFinalMb), 0) } else { $null }
    MedianPeakRssMb= if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.PeakRssMb), 0) } else { $null }
    MedianCpuSec   = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.CpuSec), 2) } else { $null }
    MedianThreads  = if ($okWarm.Count) { [math]::Round((Get-Median -Values $okWarm.Threads), 0) } else { $null }
}

Write-Host ""
Write-Host "============ 汇总（热启动中位数，有效 $($okWarm.Count)/$($warm.Count) 轮）============" -ForegroundColor Cyan
$summary | Select-Object MedianWindowMs, MedianPaintMs, MedianRss5Mb, MedianRss15Mb, MedianRssFinalMb, MedianPeakRssMb, MedianCpuSec, MedianThreads |
    Format-List | Out-String | Write-Host

$outPath = if ([System.IO.Path]::IsPathRooted($OutFile)) { $OutFile } else { [System.IO.Path]::Combine((Get-Location).Path, $OutFile) }
$dir = [System.IO.Path]::GetDirectoryName($outPath)
if ($dir -and -not [System.IO.Directory]::Exists($dir)) { [void][System.IO.Directory]::CreateDirectory($dir) }
[pscustomobject]@{ Summary = $summary; Runs = $results } | ConvertTo-Json -Depth 6 | Set-Content -Path $outPath -Encoding utf8
Write-Host "结果已写入: $outPath" -ForegroundColor Green
