param(
    [string]$Router = "192.168.1.1",
    [string]$SshUser = "root",
    [string]$Iface = "eth1.85",
    [int]$RtpPort = 33988,
    [string]$Prefix = "233.18.204",
    [int]$Start = 1,
    [int]$End = 254,
    [int]$Port = 5140,
    [int]$ProbeSeconds = 2,
    [int]$MinBytes = 65536,
    [int]$Concurrency = 1,
    [string]$OutDir = ""
)

$ErrorActionPreference = "Continue"

if (-not $OutDir) {
    $OutDir = Split-Path -Parent $PSScriptRoot
}
$csvPath = Join-Path $OutDir "multicast-scan.csv"
$m3uPath = Join-Path $OutDir "multicast-clean.m3u"

Write-Host "==============================================" -ForegroundColor Cyan
Write-Host " ImmortalWrt Multicast Scanner + Cleaner" -ForegroundColor Cyan
Write-Host " Router   : ${SshUser}@${Router} (iface: ${Iface})" -ForegroundColor Gray
Write-Host " Range    : ${Prefix}.${Start}-${End}:${Port}" -ForegroundColor Gray
Write-Host " Via      : http://${Router}:${RtpPort}/rtp/<ip>:<port>" -ForegroundColor Gray
Write-Host " Probe    : ${ProbeSeconds}s, min ${MinBytes} bytes, jobs=${Concurrency}" -ForegroundColor Gray
Write-Host "==============================================" -ForegroundColor Cyan

# Step 1: Quick SSH check on ImmortalWrt eth1.85 interface
if (Get-Command ssh -ErrorAction SilentlyContinue) {
    Write-Host "[1/3] Checking $Iface on $Router via SSH..." -ForegroundColor Yellow
    $sshCmd = "ip -4 addr show $Iface 2>/dev/null | head -n 4; echo '---'; ip route show 2>/dev/null | grep -E '224\.|233\.|239\.|$Iface' | head -n 6"
    $sshOut = (& ssh -o BatchMode=yes -o ConnectTimeout=5 "${SshUser}@${Router}" $sshCmd 2>&1) -join "`n"
    if ($LASTEXITCODE -eq 0 -and $sshOut) {
        Write-Host $sshOut -ForegroundColor DarkGray
    } else {
        Write-Host "SSH check skipped or failed (continuing via rtp2httpd): $sshOut" -ForegroundColor DarkYellow
    }
} else {
    Write-Host "[1/3] ssh.exe not found, skipping interface check." -ForegroundColor DarkYellow
}

# Step 2: Scan via rtp2httpd with TS sync byte & bitrate validation
$ffprobe = (Get-Command ffprobe -ErrorAction SilentlyContinue).Source
if ($ffprobe) {
    Write-Host "[2/3] ffprobe detected ($ffprobe): will extract resolution/codec/audio." -ForegroundColor Green
} else {
    Write-Host "[2/3] ffprobe not installed on PC: will validate MPEG-TS 0x47 sync + bitrate." -ForegroundColor Gray
}

$ips = $Start..$End
$totalCount = $ips.Count
$hits = New-Object System.Collections.Generic.List[object]

# Parallel runspace pool (compatible with PowerShell 5.1)
$pool = [runspacefactory]::CreateRunspacePool(1, $Concurrency)
$pool.Open()
$jobs = New-Object System.Collections.Generic.List[object]

$scriptBlock = {
    param($addr, $url, $secs, $minB, $ffprobePath)
    function Test-TsSync([byte[]]$buf, [int]$len) {
        if ($len -lt 564) { return $false }
        $limit = [Math]::Min($len - 376, 1880)
        for ($i = 0; $i -lt $limit; $i++) {
            if ($buf[$i] -eq 0x47 -and $buf[$i + 188] -eq 0x47 -and $buf[$i + 376] -eq 0x47) {
                return $true
            }
        }
        return $false
    }
    $result = [PSCustomObject]@{
        Address    = $addr
        Url        = $url
        Ok         = $false
        Bytes      = 0
        KBs        = 0
        Tier       = ""
        Resolution = ""
        Fps        = ""
        VideoCodec = ""
        AudioCodec = ""
        AudioInfo  = ""
        Error      = ""
    }
    $tmp = [System.IO.Path]::GetTempFileName()
    try {
        $req = [System.Net.HttpWebRequest]::Create($url)
        $req.Method = "GET"
        $req.Timeout = 2500
        $req.ReadWriteTimeout = 2500
        $req.AllowAutoRedirect = $true
        $resp = $req.GetResponse()
        $stream = $resp.GetResponseStream()
        $fs = [System.IO.File]::Create($tmp)
        $buf = New-Object byte[] 65536
        $sw = [System.Diagnostics.Stopwatch]::StartNew()
        $maxBytes = 2 * 1024 * 1024
        $total = 0
        try {
            while ($sw.Elapsed.TotalSeconds -lt $secs -and $total -lt $maxBytes) {
                $n = $stream.Read($buf, 0, $buf.Length)
                if ($n -le 0) { break }
                $fs.Write($buf, 0, $n)
                $total += $n
            }
        } finally {
            $fs.Close()
            $stream.Close()
            $resp.Close()
        }
        $sw.Stop()
        $elapsed = [Math]::Max(0.2, $sw.Elapsed.TotalSeconds)
        $result.Bytes = $total
        $result.KBs = [Math]::Round(($total / 1024.0) / $elapsed, 1)
        if ($total -lt $minB) {
            $result.Error = "too_small"
            return $result
        }
        $headLen = [Math]::Min(4096, $total)
        $head = New-Object byte[] $headLen
        $rfs = [System.IO.File]::OpenRead($tmp)
        try { [void]$rfs.Read($head, 0, $headLen) } finally { $rfs.Close() }
        if (-not (Test-TsSync $head $headLen)) {
            $result.Error = "not_mpegts"
            return $result
        }
        $result.Ok = $true
        if ($result.KBs -ge 1800) { $result.Tier = "4K-candidate" }
        elseif ($result.KBs -ge 550) { $result.Tier = "HD" }
        else { $result.Tier = "SD" }
        if ($ffprobePath) {
            $jsonRaw = (& $ffprobePath -v error -print_format json -show_streams -analyzeduration 1500000 -probesize 1500000 $tmp 2>$null) -join "`n"
            if ($jsonRaw) {
                try {
                    $obj = $jsonRaw | ConvertFrom-Json
                    foreach ($s in $obj.streams) {
                        if ($s.codec_type -eq "video" -and -not $result.VideoCodec) {
                            $result.VideoCodec = "$($s.codec_name)"
                            if ($s.width -and $s.height) {
                                $result.Resolution = "$($s.width)x$($s.height)"
                                if ([int]$s.height -ge 2000) { $result.Tier = "4K" }
                                elseif ([int]$s.height -ge 1000) { $result.Tier = "1080P" }
                                elseif ([int]$s.height -ge 700) { $result.Tier = "720P" }
                                else { $result.Tier = "SD" }
                            }
                            if ($s.r_frame_rate -and $s.r_frame_rate -match "^(\d+)/(\d+)$") {
                                $den = [double]$Matches[2]
                                if ($den -gt 0) { $result.Fps = [Math]::Round([double]$Matches[1] / $den, 1).ToString() }
                            }
                        } elseif ($s.codec_type -eq "audio" -and -not $result.AudioCodec) {
                            $result.AudioCodec = "$($s.codec_name)"
                            $ch = if ($s.channels) { "$($s.channels)ch" } else { "" }
                            $sr = if ($s.sample_rate) { "$($s.sample_rate)Hz" } else { "" }
                            $result.AudioInfo = ("$ch $sr").Trim()
                        }
                    }
                } catch {}
            }
        }
    } catch {
        $result.Error = $_.Exception.Message -replace "`r|`n", " "
    } finally {
        if (Test-Path $tmp) { Remove-Item -Force $tmp -ErrorAction SilentlyContinue }
    }
    return $result
}

foreach ($oct in $ips) {
    $addr = "${Prefix}.${oct}:${Port}"
    $url = "http://${Router}:${RtpPort}/rtp/${addr}"
    $ps = [powershell]::Create().AddScript($scriptBlock).AddArgument($addr).AddArgument($url).AddArgument($ProbeSeconds).AddArgument($MinBytes).AddArgument($ffprobe)
    $ps.RunspacePool = $pool
    $jobs.Add(@{ Ps = $ps; Handle = $ps.BeginInvoke(); Addr = $addr })
}

$done = 0
foreach ($j in $jobs) {
    $done++
    $rawRes = $j.Ps.EndInvoke($j.Handle)
    $j.Ps.Dispose()
    $res = if ($rawRes -and $rawRes.Count -gt 0) { $rawRes[0] } else { $null }
    if ($res -and $res.Ok) {
        $hits.Add($res)
        $meta = if ($res.Resolution) { "$($res.Resolution) $($res.Fps)fps $($res.VideoCodec)/$($res.AudioCodec)" } else { "$($res.KBs) KB/s" }
        Write-Host ("[HIT {0}/{1}] {2}  [{3}]  {4}" -f $done, $totalCount, $res.Address, $res.Tier, $meta) -ForegroundColor Green
    } else {
        if ($done % 25 -eq 0 -or $done -eq $totalCount) {
            Write-Host ("[... {0}/{1}] scanned, {2} valid streams found so far" -f $done, $totalCount, $hits.Count) -ForegroundColor DarkGray
        }
    }
}
$pool.Close()
$pool.Dispose()

# Step 3: Clean, deduplicate, sort (4K first, then bitrate desc) and export
$clean = $hits |
    Group-Object Address | ForEach-Object { $_.Group | Select-Object -First 1 } |
    Sort-Object @{ Expression = {
        if ($_.Tier -like "4K*") { 0 } elseif ($_.Tier -eq "1080P" -or $_.Tier -eq "HD") { 1 } else { 2 }
    } }, @{ Expression = { -$_.KBs } }, Address

$clean | Export-Csv -Path $csvPath -NoTypeInformation -Encoding UTF8

$m3uLines = New-Object System.Collections.Generic.List[string]
$m3uLines.Add("#EXTM3U")
foreach ($c in $clean) {
    $tag = if ($c.Resolution) { "$($c.Tier) $($c.Resolution) $($c.VideoCodec)/$($c.AudioCodec)" } else { "$($c.Tier) $($c.KBs)KB/s" }
    $group = if ($c.Tier -like "4K*") { "4K" } elseif ($c.Tier -eq "1080P" -or $c.Tier -eq "HD") { "HD" } else { "SD" }
    $m3uLines.Add("#EXTINF:-1 group-title=`"$group`",[$tag] $($c.Address)")
    $m3uLines.Add($c.Url)
}
$m3uLines -join "`r`n" | Set-Content -Path $m3uPath -Encoding UTF8

Write-Host ""
Write-Host "==============================================" -ForegroundColor Cyan
Write-Host " [3/3] Done! Clean streams: $($clean.Count)" -ForegroundColor Green
Write-Host " CSV : $csvPath" -ForegroundColor Gray
Write-Host " M3U : $m3uPath" -ForegroundColor Gray
Write-Host "==============================================" -ForegroundColor Cyan
