param(
    [string]$Device = "192.168.1.50:5555",
    [string]$PlaylistUrl = "http://192.168.1.1:5140/playlist.m3u",
    [switch]$SkipInstall
)

$ErrorActionPreference = "Stop"

# Auto-locate JDK 17 if not in current PATH
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    $candidates = @(
        $env:JAVA_HOME,
        (Join-Path $env:LOCALAPPDATA "Android\jdk-17*"),
        "C:\Program Files\Eclipse Adoptium\jdk-17*",
        "C:\Program Files\Java\jdk-17*",
        "C:\Program Files\Microsoft\jdk-17*"
    )
    foreach ($pat in $candidates) {
        if (-not $pat) { continue }
        $hit = Get-Item $pat -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($hit -and (Test-Path (Join-Path $hit.FullName "bin\java.exe"))) {
            $env:JAVA_HOME = $hit.FullName
            $env:Path = "$($hit.FullName)\bin;$env:Path"
            break
        }
    }
}

$sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$env:ANDROID_HOME = $sdkRoot
$tvDir = Split-Path -Parent $PSScriptRoot

$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = Join-Path $sdkRoot "platform-tools\adb.exe" }

# Detect TV ABI first so we only package 1 native ABI (~3 MB instead of 10+ MB)
$devAbi = ""
if (-not $SkipInstall -and $adb -and (Test-Path $adb)) {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $adb connect $Device | Out-Null
    $rawAbi = (& $adb -s $Device shell getprop ro.product.cpu.abi 2>$null)
    $ErrorActionPreference = $prevPref
    if ($rawAbi) {
        $cand = ($rawAbi -join "").Trim()
        if ($cand -eq "armeabi-v7a" -or $cand -eq "arm64-v8a") {
            $devAbi = $cand
        }
    }
}

Push-Location $tvDir
try {
    if ($devAbi) {
        Write-Host "[1/3] Building single-ABI ($devAbi) Debug APK..." -ForegroundColor Cyan
        & .\gradlew.bat :app:assembleDebug "-PdevAbi=$devAbi"
    } else {
        Write-Host "[1/3] Building Tvplayer Debug APK locally..." -ForegroundColor Cyan
        & .\gradlew.bat :app:assembleDebug
    }
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed." }
} finally {
    Pop-Location
}

$apk = Join-Path $tvDir "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apk)) { throw "APK not found: $apk" }
$apkSizeMB = [Math]::Round((Get-Item $apk).Length / 1MB, 2)
Write-Host "APK ready: $apkSizeMB MB" -ForegroundColor Green

if ($SkipInstall) {
    Write-Host "Built APK: $apk" -ForegroundColor Green
    exit 0
}

if (-not $adb -or -not (Test-Path $adb)) { throw "adb not found." }

function Try-FastLanInstall {
    param([string]$AdbPath, [string]$TargetDevice, [string]$ApkPath)

    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $tool = (& $AdbPath -s $TargetDevice shell "if command -v curl >/dev/null 2>&1; then echo curl; elif command -v wget >/dev/null 2>&1; then echo wget; elif command -v busybox >/dev/null 2>&1; then echo busybox; fi" 2>$null)
        $tool = ($tool -join "").Trim()
        if (-not $tool) { return $false }

        $tvIp = $TargetDevice.Split(":")[0]
        $prefix = ($tvIp.Split(".")[0..2] -join ".") + "."
        $localIp = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
            Where-Object { $_.IPAddress -like "$prefix*" } |
            Select-Object -First 1 -ExpandProperty IPAddress)
        if (-not $localIp) { return $false }

        $port = 18923
        $job = Start-Job -ScriptBlock {
            param($filePath, $listenPort)
            $bytes = [System.IO.File]::ReadAllBytes($filePath)
            $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any, $listenPort)
            $listener.Start()
            try {
                $deadline = (Get-Date).AddSeconds(20)
                while ((Get-Date) -lt $deadline) {
                    if ($listener.Pending()) {
                        $client = $listener.AcceptTcpClient()
                        try {
                            $stream = $client.GetStream()
                            $buf = New-Object byte[] 1024
                            if ($stream.DataAvailable) { [void]$stream.Read($buf, 0, $buf.Length) }
                            $header = "HTTP/1.1 200 OK`r`nContent-Type: application/vnd.android.package-archive`r`nContent-Length: $($bytes.Length)`r`nConnection: close`r`n`r`n"
                            $hBytes = [System.Text.Encoding]::ASCII.GetBytes($header)
                            $stream.Write($hBytes, 0, $hBytes.Length)
                            $stream.Write($bytes, 0, $bytes.Length)
                            $stream.Flush()
                        } finally {
                            $client.Close()
                        }
                        break
                    }
                    Start-Sleep -Milliseconds 50
                }
            } finally {
                $listener.Stop()
            }
        } -ArgumentList $ApkPath, $port

        Start-Sleep -Milliseconds 300
        $url = "http://${localIp}:${port}/app.apk"
        $remoteApk = "/data/local/tmp/tvplayer-fast.apk"
        Write-Host "Fast LAN pull via $tool from $url..." -ForegroundColor Cyan

        if ($tool -eq "curl") {
            & $AdbPath -s $TargetDevice shell "curl -fsS --connect-timeout 3 -o $remoteApk $url" | Out-Host
        } elseif ($tool -eq "wget") {
            & $AdbPath -s $TargetDevice shell "wget -T 3 -q -O $remoteApk $url" | Out-Host
        } else {
            & $AdbPath -s $TargetDevice shell "busybox wget -T 3 -q -O $remoteApk $url" | Out-Host
        }
        $dlOk = ($LASTEXITCODE -eq 0)

        Stop-Job $job -ErrorAction SilentlyContinue | Out-Null
        Remove-Job $job -Force -ErrorAction SilentlyContinue | Out-Null

        if (-not $dlOk) { return $false }

        $res = (& $AdbPath -s $TargetDevice shell "pm install -r -d $remoteApk && rm -f $remoteApk")
        $res | Out-Host
        if (($res -join "`n") -match "Success") { return $true }

        Write-Host "Signature mismatch? Trying uninstall + clean install..." -ForegroundColor Yellow
        & $AdbPath -s $TargetDevice uninstall com.iptv.tv | Out-Null
        $res2 = (& $AdbPath -s $TargetDevice shell "pm install -r $remoteApk && rm -f $remoteApk")
        $res2 | Out-Host
        return (($res2 -join "`n") -match "Success")
    } finally {
        $ErrorActionPreference = $prevPref
    }
}

Write-Host "[2/3] Installing to Xiaomi TV ($Device)..." -ForegroundColor Cyan
& $adb connect $Device | Out-Host

$installed = Try-FastLanInstall -AdbPath $adb -TargetDevice $Device -ApkPath $apk
if (-not $installed) {
    Write-Host "Using ADB install ($apkSizeMB MB)..." -ForegroundColor Yellow
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $adb -s $Device install -r -d $apk | Out-Host
    $instExit = $LASTEXITCODE
    if ($instExit -ne 0) {
        Write-Host "Signature mismatch? Trying uninstall + clean install..." -ForegroundColor Yellow
        & $adb -s $Device uninstall com.iptv.tv | Out-Null
        & $adb -s $Device install -r $apk | Out-Host
        $instExit = $LASTEXITCODE
    }
    $ErrorActionPreference = $prevPref
    if ($instExit -ne 0) { throw "ADB install failed." }
}

Write-Host "[3/3] Launching Tvplayer with playlist..." -ForegroundColor Cyan
& $adb -s $Device shell "am force-stop com.iptv.tv" | Out-Null
& $adb -s $Device shell "am start -n com.iptv.tv/.MainActivity --es playlist_url $PlaylistUrl --ez save_source true" | Out-Host
Write-Host "Done! Tvplayer is running on $Device." -ForegroundColor Green
