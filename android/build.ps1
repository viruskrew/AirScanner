param(
    [string]$Sdk = (Join-Path $env:LOCALAPPDATA 'Android\Sdk'),
    [string]$BuildDirectory = (Join-Path ([IO.Path]::GetTempPath()) 'airscanner-build'),
    [string]$Output = (Join-Path $PSScriptRoot 'dist\AirScanner-debug.apk')
)
$ErrorActionPreference = "Stop"
function Invoke-BuildTool {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program failed with exit code $LASTEXITCODE" }
}
$tools = Join-Path $Sdk 'build-tools\35.0.0'
$jar = Join-Path $Sdk 'platforms\android-35\android.jar'
$env:JAVA_HOME = Split-Path (Split-Path (Get-Command javac.exe).Source)
$runDirectory = Join-Path $BuildDirectory ([guid]::NewGuid().ToString('N'))
$classes = Join-Path $runDirectory 'classes'
$dex = Join-Path $runDirectory 'dex'
New-Item -ItemType Directory -Force -Path $classes,$dex | Out-Null
$unsigned = Join-Path $runDirectory 'unsigned.apk'
$aligned = Join-Path $runDirectory 'aligned.apk'
$resources = Join-Path $runDirectory 'resources.zip'
$keyDirectory = Join-Path $env:LOCALAPPDATA 'AirScanner'
New-Item -ItemType Directory -Force -Path $keyDirectory | Out-Null
$keystore = Join-Path $keyDirectory 'debug.keystore'
$apk = [IO.Path]::GetFullPath($Output, (Get-Location).Path)
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $apk) | Out-Null

Invoke-BuildTool javac @('--release','11','-encoding','UTF-8','-cp',$jar,'-d',$classes,
    (Join-Path $PSScriptRoot 'RadarActivity.java'), (Join-Path $PSScriptRoot 'LiveDetector.java'))
$classFiles = @(Get-ChildItem -LiteralPath $classes -Recurse -Filter '*.class' | ForEach-Object FullName)
Invoke-BuildTool "$tools\d8.bat" (@('--lib',$jar,'--min-api','26','--output',$dex) + $classFiles)
Invoke-BuildTool "$tools\aapt2.exe" @('compile','--dir',(Join-Path $PSScriptRoot 'res'),'-o',$resources)
Invoke-BuildTool "$tools\aapt2.exe" @('link','-o',$unsigned,'-I',$jar,'--manifest',
    (Join-Path $PSScriptRoot 'AndroidManifest.xml'),'-A',(Join-Path $PSScriptRoot 'assets'),$resources)
Push-Location $dex
try { Invoke-BuildTool "$tools\aapt.exe" @('add',$unsigned,'classes.dex') } finally { Pop-Location }
Invoke-BuildTool "$tools\zipalign.exe" @('-f','4',$unsigned,$aligned)
if (-not (Test-Path -LiteralPath $keystore)) {
    Invoke-BuildTool keytool @('-genkeypair','-keystore',$keystore,'-storepass','android','-keypass','android',
        '-alias','airscanner','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=AirScanner Debug')
}
Invoke-BuildTool "$tools\apksigner.bat" @('sign','--ks',$keystore,'--ks-pass','pass:android',
    '--out',$apk,$aligned)
Invoke-BuildTool "$tools\apksigner.bat" @('verify','--verbose',$apk)
Get-Item -LiteralPath $apk
