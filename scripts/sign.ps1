# Sign SmartCleaner.exe on Windows with signtool (Windows SDK).
#   ./scripts/sign.ps1 -Pfx C:\keys\cert.pfx -Password (Read-Host -AsSecureString)
#   ./scripts/sign.ps1 -Thumbprint <SHA1>   # certificate already in the store (incl. EV tokens/HSM)
param(
    [string]$Exe = "dist\SmartCleaner.exe",
    [string]$Pfx,
    [SecureString]$Password,
    [string]$Thumbprint,
    [string]$TimestampUrl = "http://timestamp.digicert.com"
)
$ErrorActionPreference = "Stop"
$signtool = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\*\x64\signtool.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending | Select-Object -First 1
if (-not $signtool) { throw "signtool.exe not found – install the Windows SDK (Signing Tools)." }
$common = @("sign", "/fd", "sha256", "/tr", $TimestampUrl, "/td", "sha256", "/d", "SmartCleaner")
if ($Thumbprint) {
    & $signtool.FullName @common /sha1 $Thumbprint $Exe
} elseif ($Pfx) {
    $plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($Password))
    & $signtool.FullName @common /f $Pfx /p $plain $Exe
} else { throw "Pass -Pfx/-Password or -Thumbprint." }
if ($LASTEXITCODE -ne 0) { throw "signtool failed ($LASTEXITCODE)" }
Get-AuthenticodeSignature $Exe | Format-List Status, StatusMessage, SignerCertificate, TimeStamperCertificate
