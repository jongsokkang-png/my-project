# LiveCaption KE 빌드 스크립트 (.NET Framework 4.x 기본 내장 컴파일러 사용, 별도 SDK 불필요)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$fw = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
$wpf = "$fw\WPF"
$out = Join-Path $root 'dist'
New-Item -ItemType Directory -Force $out | Out-Null

# 아이콘 생성
$ico = Join-Path $root 'src\app.ico'
if (-not (Test-Path $ico)) {
    Add-Type -AssemblyName System.Drawing
    $bmp = New-Object System.Drawing.Bitmap 256, 256
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.TextRenderingHint = 'AntiAliasGridFit'
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $r = 48; $path.AddArc(8, 8, $r, $r, 180, 90); $path.AddArc(248 - $r, 8, $r, $r, 270, 90); $path.AddArc(248 - $r, 248 - $r, $r, $r, 0, 90); $path.AddArc(8, 248 - $r, $r, $r, 90, 90); $path.CloseFigure()
    $g.FillPath((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 28, 32, 44))), $path)
    $f1 = New-Object System.Drawing.Font('Segoe UI', 64, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    $f2 = New-Object System.Drawing.Font('Malgun Gothic', 64, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    $g.DrawString('EN', $f1, [System.Drawing.Brushes]::White, 34, 36)
    $g.DrawString('한', $f2, (New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 255, 222, 90))), 120, 120)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(120, 255, 255, 255))), 34, 122, 80, 6)
    $ms = New-Object IO.MemoryStream; $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png); $png = $ms.ToArray()
    $fs = [IO.File]::Create($ico); $bw = New-Object IO.BinaryWriter $fs
    $bw.Write([UInt16]0); $bw.Write([UInt16]1); $bw.Write([UInt16]1)
    $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0)
    $bw.Write([UInt16]1); $bw.Write([UInt16]32); $bw.Write([UInt32]$png.Length); $bw.Write([UInt32]22)
    $bw.Write($png); $bw.Close()
}

$refs = @(
    'PresentationCore.dll', 'PresentationFramework.dll', 'WindowsBase.dll', 'System.Xaml.dll',
    'UIAutomationClient.dll', 'UIAutomationTypes.dll', 'System.Net.Http.dll', 'System.Web.Extensions.dll',
    'System.dll', 'System.Core.dll'
) | ForEach-Object {
    $p = if (Test-Path "$wpf\$_") { "$wpf\$_" } else { "$fw\$_" }
    "/r:$p"
}

$srcs = Get-ChildItem (Join-Path $root 'src') -Filter *.cs | ForEach-Object { $_.FullName }
& "$fw\csc.exe" /nologo /target:winexe /platform:anycpu /optimize+ /codepage:65001 `
    "/out:$out\LiveCaptionKE.exe" "/win32icon:$ico" $refs $srcs
if ($LASTEXITCODE -ne 0) { throw "빌드 실패" }
Write-Host "빌드 완료: $out\LiveCaptionKE.exe"
