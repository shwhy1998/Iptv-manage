param(
    [Parameter(Mandatory = $true)]
    [string]$Device,
    [string]$PlaylistUrl = "",
    [string]$ApkPath = "",
    [switch]$RefreshOnly,
    [switch]$NoSave
)

$ErrorActionPreference = "Stop"

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "未找到 adb 命令，请先安装 Android platform-tools 并加入 PATH。"
}

$adb = Resolve-Adb
$target = if ($Device -match ":") { $Device } else { "${Device}:5555" }

Write-Host "[1/3] 连接电视 ADB: $target" -ForegroundColor Cyan
& $adb connect $target | Out-Host
$state = (& $adb -s $target get-state 2>&1) -join ""
if ($state -notmatch "device") {
    throw "ADB 连接未就绪 ($state)。请确认电视已开启 ADB 调试并在屏幕点击允许授权。"
}

if ($ApkPath -ne "") {
    if (-not (Test-Path $ApkPath)) {
        throw "未找到 APK 文件: $ApkPath"
    }
    Write-Host "[2/3] 推送并安装 APK: $ApkPath" -ForegroundColor Cyan
    & $adb -s $target install -r -d $ApkPath | Out-Host
} else {
    Write-Host "[2/3] 跳过 APK 安装（未传 -ApkPath）" -ForegroundColor DarkGray
}

$component = "com.iptv.tv/.MainActivity"
$amArgs = @("-s", $target, "shell", "am", "start", "-n", $component)

if ($PlaylistUrl -ne "") {
    $saveFlag = if ($NoSave) { "false" } else { "true" }
    Write-Host "[3/3] 推送直播源并唤醒 Tvplayer: $PlaylistUrl" -ForegroundColor Cyan
    $amArgs += @("--es", "playlist_url", $PlaylistUrl, "--ez", "save_source", $saveFlag, "--ez", "auto_refresh", "true")
} elseif ($RefreshOnly) {
    Write-Host "[3/3] 发送远程刷新指令到 Tvplayer" -ForegroundColor Cyan
    $amArgs += @("--ez", "refresh_now", "true")
} else {
    Write-Host "[3/3] 唤醒 Tvplayer" -ForegroundColor Cyan
}

& $adb @amArgs | Out-Host
Write-Host "完成！" -ForegroundColor Green
