$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$JavaSrc = Join-Path $RootDir "java"
$BedrockSrc = Join-Path $RootDir "bedrock"
$DistDir = Join-Path $RootDir "dist"

if (-not (Test-Path $DistDir)) {
    New-Item -ItemType Directory -Path $DistDir | Out-Null
}

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

function New-CleanZip {
    param(
        [string]$SourceDir,
        [string]$OutputZip
    )
    if (Test-Path $OutputZip) {
        Remove-Item -Force $OutputZip
    }
    $zip = [System.IO.Compression.ZipFile]::Open($OutputZip, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        $basePath = (Resolve-Path $SourceDir).Path.TrimEnd('\', '/')
        $files = Get-ChildItem -Path $SourceDir -Recurse -File
        foreach ($file in $files) {
            $rel = $file.FullName.Substring($basePath.Length + 1).Replace('\', '/')
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip,
                $file.FullName,
                $rel,
                [System.IO.Compression.CompressionLevel]::Optimal
            ) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }
}

$JavaZip = Join-Path $DistDir "SFUtilityBridge-Pack.zip"
New-CleanZip -SourceDir $JavaSrc -OutputZip $JavaZip
$JavaSha1 = (Get-FileHash -Path $JavaZip -Algorithm SHA1).Hash.ToLowerInvariant()

Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host " Java Resource Pack Built Successfully!" -ForegroundColor Green
Write-Host " File : $JavaZip" -ForegroundColor White
Write-Host " SHA-1: $JavaSha1" -ForegroundColor Yellow
Write-Host "==========================================" -ForegroundColor Cyan

if (Test-Path $BedrockSrc) {
    $BedrockPack = Join-Path $DistDir "SFUtilityBridge-Pack-Bedrock.mcpack"
    New-CleanZip -SourceDir $BedrockSrc -OutputZip $BedrockPack
    Write-Host " Bedrock Pack: $BedrockPack" -ForegroundColor Green
    Write-Host " (Copy into plugins/Geyser-Spigot/packs/)" -ForegroundColor Gray
}
