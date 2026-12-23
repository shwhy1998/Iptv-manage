$ErrorActionPreference = "Stop"

$androidBase = Join-Path $env:LOCALAPPDATA "Android"
New-Item -ItemType Directory -Force -Path $androidBase | Out-Null

Write-Host "[1/4] Checking / downloading portable JDK 17 (no admin needed)..." -ForegroundColor Cyan
$javaHome = $env:JAVA_HOME
if (-not $javaHome -or -not (Test-Path (Join-Path $javaHome "bin\java.exe"))) {
    $candidates = @(
        (Join-Path $androidBase "jdk-17*"),
        "C:\Program Files\Eclipse Adoptium\jdk-17*",
        "C:\Program Files\Java\jdk-17*",
        "C:\Program Files\Microsoft\jdk-17*"
    )
    foreach ($pat in $candidates) {
        $hit = Get-Item $pat -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($hit -and (Test-Path (Join-Path $hit.FullName "bin\java.exe"))) {
            $javaHome = $hit.FullName
            break
        }
    }
}

if (-not $javaHome) {
    $jdkZip = Join-Path $env:TEMP "temurin-jdk17.zip"
    $jdkExtract = Join-Path $env:TEMP "temurin-jdk17-extract"
    if (Test-Path $jdkExtract) { Remove-Item -Recurse -Force $jdkExtract }
    Write-Host "Downloading Eclipse Temurin JDK 17 ZIP..." -ForegroundColor Cyan
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest -Uri "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse" -OutFile $jdkZip
    Expand-Archive -Path $jdkZip -DestinationPath $jdkExtract -Force
    $inner = Get-ChildItem -Directory $jdkExtract | Select-Object -First 1
    $targetJdk = Join-Path $androidBase "jdk-17"
    if (Test-Path $targetJdk) { Remove-Item -Recurse -Force $targetJdk }
    Move-Item -Path $inner.FullName -Destination $targetJdk
    Remove-Item -Force $jdkZip -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $jdkExtract -ErrorAction SilentlyContinue
    $javaHome = $targetJdk
}

$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"
[Environment]::SetEnvironmentVariable("JAVA_HOME", $javaHome, "User")
Write-Host "JAVA_HOME = $javaHome" -ForegroundColor Green

Write-Host "[2/4] Preparing Android SDK directory..." -ForegroundColor Cyan
$sdkRoot = Join-Path $androidBase "Sdk"
$cmdlineDir = Join-Path $sdkRoot "cmdline-tools\latest"
$sdkMgr = Join-Path $cmdlineDir "bin\sdkmanager.bat"

function Download-WithResume {
    param(
        [string]$Url,
        [string]$OutFile
    )
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
        for ($try = 1; $try -le 5; $try++) {
            if ($curl) {
                & curl.exe -fL --retry 5 --retry-delay 3 --connect-timeout 20 -C - -o $OutFile $Url
                if ($LASTEXITCODE -eq 0 -and (Test-Path $OutFile) -and ((Get-Item $OutFile).Length -gt 1024)) {
                    return
                }
                if ($LASTEXITCODE -eq 33 -and (Test-Path $OutFile)) {
                    Remove-Item -Force $OutFile -ErrorAction SilentlyContinue
                }
            } else {
                [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
                Invoke-WebRequest -UseBasicParsing -Uri $Url -OutFile $OutFile
                if ((Test-Path $OutFile) -and ((Get-Item $OutFile).Length -gt 1024)) {
                    return
                }
            }
            Write-Host "Download interrupted (attempt $try/5), retrying..." -ForegroundColor Yellow
            Start-Sleep -Seconds 2
        }
        throw "Failed to download $Url after 5 attempts."
    } finally {
        $ErrorActionPreference = $prevPref
    }
}

if (-not (Test-Path $sdkMgr)) {
    New-Item -ItemType Directory -Force -Path (Join-Path $sdkRoot "cmdline-tools") | Out-Null
    $zipPath = Join-Path $env:TEMP "android-cmdline-tools.zip"
    $extractTmp = Join-Path $env:TEMP "android-cmdline-extract"
    if (Test-Path $extractTmp) { Remove-Item -Recurse -Force $extractTmp }
    Write-Host "Downloading Android command-line tools (with curl resume)..." -ForegroundColor Cyan
    Download-WithResume -Url "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" -OutFile $zipPath
    Expand-Archive -Path $zipPath -DestinationPath $extractTmp -Force
    if (Test-Path $cmdlineDir) { Remove-Item -Recurse -Force $cmdlineDir }
    Move-Item -Path (Join-Path $extractTmp "cmdline-tools") -Destination $cmdlineDir
    Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $extractTmp -ErrorAction SilentlyContinue
}

$env:ANDROID_HOME = $sdkRoot
[Environment]::SetEnvironmentVariable("ANDROID_HOME", $sdkRoot, "User")

Write-Host "[3/4] Installing Android SDK 36, Build-Tools 36.0.0 and platform-tools..." -ForegroundColor Cyan
$prevPref = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$yesLines = ("y`n" * 20)
$yesLines | & $sdkMgr --sdk_root="$sdkRoot" --licenses | Out-Null
& $sdkMgr --sdk_root="$sdkRoot" "platform-tools" "platforms;android-36" "build-tools;36.0.0"
$sdkExit = $LASTEXITCODE
$ErrorActionPreference = $prevPref
if ($sdkExit -ne 0) {
    throw "sdkmanager exited with code $sdkExit"
}

Write-Host "[4/4] Writing tvplayer/local.properties..." -ForegroundColor Cyan
$tvDir = Split-Path -Parent $PSScriptRoot
$escapedSdk = $sdkRoot.Replace("\", "\\").Replace(":", "\:")
[System.IO.File]::WriteAllText((Join-Path $tvDir "local.properties"), "sdk.dir=$escapedSdk`n", [System.Text.Encoding]::ASCII)

Write-Host "Done! Local Android build environment is ready." -ForegroundColor Green
Write-Host "Next: powershell -ExecutionPolicy Bypass -File .\tvplayer\scripts\build-and-push.ps1" -ForegroundColor Yellow
