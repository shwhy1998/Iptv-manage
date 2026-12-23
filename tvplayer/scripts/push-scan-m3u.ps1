param(
    [string]$Device = "192.168.1.50:5555",
    [string]$M3uFile = "",
    [int]$Port = 18925
)

$ErrorActionPreference = "Stop"

$tvDir = Split-Path -Parent $PSScriptRoot
if (-not $M3uFile) { $M3uFile = Join-Path $tvDir "multicast-clean.m3u" }
if (-not (Test-Path $M3uFile)) { throw "M3U file not found: $M3uFile" }

$sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = Join-Path $sdkRoot "platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "adb.exe not found at $adb" }

$tvIp = ($Device -split ":")[0]
$prefix = ($tvIp.Split(".")[0..2] -join ".") + "."
$localIp = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -like "$prefix*" } |
    Select-Object -First 1 -ExpandProperty IPAddress)
if (-not $localIp) { throw "Cannot find local IP in subnet $prefix*" }

$url = "http://${localIp}:${Port}/multicast-clean.m3u"
$bytes = [System.IO.File]::ReadAllBytes($M3uFile)

$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any, $Port)
$listener.Start()
Write-Host "Serving $M3uFile at $url" -ForegroundColor Cyan
Write-Host "Pushing playlist to TV ($Device)... (press Ctrl+C to stop after TV loads)" -ForegroundColor Yellow

try {
    & $adb connect $Device | Out-Null
    & $adb -s $Device shell "am start -n com.iptv.tv/.MainActivity --es playlist_url $url" | Out-Host

    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        if ($listener.Pending()) {
            $client = $listener.AcceptTcpClient()
            try {
                $stream = $client.GetStream()
                $buf = New-Object byte[] 1024
                if ($stream.DataAvailable) { [void]$stream.Read($buf, 0, $buf.Length) }
                $header = "HTTP/1.1 200 OK`r`nContent-Type: audio/x-mpegurl; charset=utf-8`r`nContent-Length: $($bytes.Length)`r`nConnection: close`r`n`r`n"
                $hBytes = [System.Text.Encoding]::ASCII.GetBytes($header)
                $stream.Write($hBytes, 0, $hBytes.Length)
                $stream.Write($bytes, 0, $bytes.Length)
                $stream.Flush()
                Write-Host "TV fetched multicast-clean.m3u! ($($bytes.Length) bytes)" -ForegroundColor Green
            } finally {
                $client.Close()
            }
        }
        Start-Sleep -Milliseconds 50
    }
} finally {
    $listener.Stop()
}
Write-Host "Server stopped. Restart Tvplayer later to return to your normal playlist." -ForegroundColor Gray
