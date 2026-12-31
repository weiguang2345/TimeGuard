# Windows PowerShell 5.1+ or PowerShell 7, JDK 17/21 and Android SDK build-tools 35.
[CmdletBinding()]
param([string]$Apk,[string]$Store,[string]$Sdk)
$ErrorActionPreference = 'Stop'
if (!$Sdk) { $Sdk=$env:ANDROID_SDK_ROOT }
if (!$Sdk) { $Sdk=$env:ANDROID_HOME }
if (!$Sdk) { $Sdk=Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$tools=Join-Path $Sdk 'build-tools\35.0.0'
$signer=Join-Path $tools 'apksigner.bat'
$align=Join-Path $tools 'zipalign.exe'
$aapt=Join-Path $tools 'aapt.exe'
foreach ($tool in @($signer,$align,$aapt)) {
  if (!(Test-Path -LiteralPath $tool)) {throw "Missing $tool"}
}
if (!$Apk) { $Apk=Join-Path $PSScriptRoot 'TimeGuard-v2.1.1-unsigned.apk' }
if (!$Store) { $Store=(Read-Host 'Path to timeguard.p12').Trim('"') }
$Apk=(Resolve-Path -LiteralPath $Apk).Path
$Store=(Resolve-Path -LiteralPath $Store).Path
$out=Join-Path (Split-Path $Apk) 'TimeGuard-v2.1.1-local-signed.apk'
if (Test-Path -LiteralPath $out) {throw 'Output exists. Move it first.'}
$info=& $aapt dump badging $Apk
if ($LASTEXITCODE -ne 0 -or $info[0] -notlike "*name='app.timeguard.android' versionCode='211' versionName='2.1.1'*") {throw 'Unexpected package or version'}
& $align -c 4 $Apk
if ($LASTEXITCODE -ne 0) {throw 'Alignment check failed'}
$temp=Join-Path (Split-Path $Apk) (([guid]::NewGuid().ToString())+'.apk')
try {
  # apksigner reads the password directly from its console.
  & $signer sign --ks $Store --ks-type PKCS12 --ks-key-alias timeguard --v4-signing-enabled false --out $temp $Apk
  if ($LASTEXITCODE -ne 0) {throw 'Signing failed'}
  $v=& $signer verify --verbose --print-certs $temp
  if ($LASTEXITCODE -ne 0 -or !($v -match '^Signer #1 certificate SHA-256 digest: 8058d6acf55a6fcbb15085a6a6cd1f7c6896138109274d848c58937ebfe32168$')) { throw 'Wrong signer or invalid signature' }
  $v
  Move-Item -LiteralPath $temp -Destination $out
  Get-FileHash -Algorithm SHA256 -LiteralPath $out
} finally {
  if (Test-Path -LiteralPath $temp) {Remove-Item -LiteralPath $temp}
}
