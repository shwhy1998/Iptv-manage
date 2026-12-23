param(
    [string]$Device = "192.168.1.50:5555",
    [int]$DebugPort = 18924,
    [int]$MaxSizeMB = 15
)

$ErrorActionPreference = "Continue"

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb.exe not found. Run setup-android-env.ps1 first."
}

$adb = Resolve-Adb
$tvIp = ($Device -split ":")[0]
$rootDir = Split-Path -Parent $PSScriptRoot
$liveLog = Join-Path $rootDir "tv-live.log"
$oldLog = Join-Path $rootDir "tv-live.old.log"
$cmdFile = Join-Path $rootDir "tv-cmd.txt"
$respFile = Join-Path $rootDir "tv-resp.txt"
$maxBytes = $MaxSizeMB * 1024 * 1024

Write-Host "==========================================" -ForegroundColor Cyan
Write-Host " Tvplayer Log + Live Debug Bridge" -ForegroundColor Cyan
Write-Host " Target : $Device (Debug HTTP :$DebugPort)" -ForegroundColor Gray
Write-Host " Output : $liveLog" -ForegroundColor Gray
Write-Host " Bridge : tv-cmd.txt -> tv-resp.txt" -ForegroundColor Gray
Write-Host " Press Ctrl+C to stop." -ForegroundColor Yellow
Write-Host "==========================================" -ForegroundColor Cyan

if (Test-Path $liveLog) {
    Move-Item -Force $liveLog $oldLog -ErrorAction SilentlyContinue
}

function Process-DebugCommand {
    if (-not (Test-Path $cmdFile)) { return }
    $reqPath = (Get-Content -Path $cmdFile -Raw -Encoding UTF8 -ErrorAction SilentlyContinue)
    Remove-Item -Force $cmdFile -ErrorAction SilentlyContinue
    if ([string]::IsNullOrWhiteSpace($reqPath)) { return }
    $reqPath = $reqPath.Trim()
    if (-not $reqPath.StartsWith("/")) { $reqPath = "/" + $reqPath }
    $url = "http://${tvIp}:${DebugPort}${reqPath}"
    try {
        $wc = New-Object System.Net.WebClient
        $wc.Encoding = [System.Text.Encoding]::UTF8
        $body = $wc.DownloadString($url)
        [System.IO.File]::WriteAllText($respFile, $body, [System.Text.Encoding]::UTF8)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Debug API OK: $reqPath" -ForegroundColor Cyan
    } catch {
        $err = "ERROR: $($_.Exception.Message)"
        [System.IO.File]::WriteAllText($respFile, $err, [System.Text.Encoding]::UTF8)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Debug API FAIL: $reqPath ($($_.Exception.Message))" -ForegroundColor Yellow
    }
}

while ($true) {
    Process-DebugCommand
    Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Connecting to $Device ..." -ForegroundColor Cyan
    & $adb connect $Device | Out-Host

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $adb
    $psi.Arguments = "-s $Device logcat -v time -b main -b system -b crash HCDN_LOG:S *:V"
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true

    $proc = New-Object System.Diagnostics.Process
    $proc.StartInfo = $psi

    $fs = $null
    $writer = $null
    try {
        [void]$proc.Start()
        $fs = New-Object System.IO.FileStream($liveLog, [System.IO.FileMode]::Append, [System.IO.FileAccess]::Write, [System.IO.FileShare]::ReadWrite)
        $writer = New-Object System.IO.StreamWriter($fs, [System.Text.Encoding]::UTF8)
        $writer.AutoFlush = $true
        $writer.WriteLine("=== STREAM STARTED: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') ($Device) ===")
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Recording logs & watching tv-cmd.txt ..." -ForegroundColor Green

        $lines = 0
        $readTask = $proc.StandardOutput.ReadLineAsync()
        while ($true) {
            if ($readTask.Wait(250)) {
                $line = $readTask.Result
                if ($null -eq $line) { break }
                $writer.WriteLine($line)
                $lines++
                if (($lines % 500) -eq 0 -and $fs.Length -gt $maxBytes) {
                    $writer.Dispose()
                    $fs.Dispose()
                    Move-Item -Force $liveLog $oldLog -ErrorAction SilentlyContinue
                    $fs = New-Object System.IO.FileStream($liveLog, [System.IO.FileMode]::Append, [System.IO.FileAccess]::Write, [System.IO.FileShare]::ReadWrite)
                    $writer = New-Object System.IO.StreamWriter($fs, [System.Text.Encoding]::UTF8)
                    $writer.AutoFlush = $true
                    $writer.WriteLine("=== LOG ROTATED: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') ===")
                }
                $readTask = $proc.StandardOutput.ReadLineAsync()
            }
            Process-DebugCommand
            if ($proc.HasExited -and $readTask.IsCompleted) { break }
        }
    } catch {
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Stream error: $($_.Exception.Message)" -ForegroundColor Yellow
    } finally {
        if ($writer) { $writer.Dispose() }
        if ($fs) { $fs.Dispose() }
        if ($proc -and -not $proc.HasExited) {
            try { $proc.Kill() } catch {}
        }
        if ($proc) { $proc.Dispose() }
    }

    Write-Host "[$(Get-Date -Format 'HH:mm:ss')] ADB disconnected, reconnecting in 3s..." -ForegroundColor Yellow
    for ($i = 0; $i -lt 6; $i++) {
        Process-DebugCommand
        Start-Sleep -Milliseconds 500
    }
}
