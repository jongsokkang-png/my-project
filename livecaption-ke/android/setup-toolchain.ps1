$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$T = Join-Path $env:LOCALAPPDATA 'AndroidBuildTools'
New-Item -ItemType Directory -Force $T | Out-Null
$dl = Join-Path $T '_downloads'
New-Item -ItemType Directory -Force $dl | Out-Null

function Get-Zip($url, $name, $dest) {
    $zip = Join-Path $dl $name
    if (-not (Test-Path $zip)) { Write-Host "download $url"; Invoke-WebRequest -UseBasicParsing $url -OutFile $zip }
    if (-not (Test-Path $dest)) { Write-Host "extract $name"; Expand-Archive $zip -DestinationPath $dest -Force }
}

Get-Zip 'https://aka.ms/download-jdk/microsoft-jdk-17-windows-x64.zip' 'jdk17.zip' "$T\jdk"
Get-Zip 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' 'gradle.zip' "$T\gradle"
Get-Zip 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip' 'cmdline.zip' "$T\cmdline-tmp"

$sdk = "$T\sdk"
if (-not (Test-Path "$sdk\cmdline-tools\latest")) {
    New-Item -ItemType Directory -Force "$sdk\cmdline-tools" | Out-Null
    Move-Item "$T\cmdline-tmp\cmdline-tools" "$sdk\cmdline-tools\latest"
}
$jdk = (Get-ChildItem "$T\jdk" -Directory | Select-Object -First 1).FullName
$env:JAVA_HOME = $jdk
$env:ANDROID_HOME = $sdk
$sm = "$sdk\cmdline-tools\latest\bin\sdkmanager.bat"
$yes = ('y' + [Environment]::NewLine) * 30
$yes | & $sm --sdk_root=$sdk --licenses | Out-Null
& $sm --sdk_root=$sdk 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0' | Select-Object -Last 3
Write-Host "JDK=$jdk"
Write-Host "GRADLE=$((Get-ChildItem "$T\gradle" -Directory | Select-Object -First 1).FullName)"
Write-Host "SDK=$sdk"
