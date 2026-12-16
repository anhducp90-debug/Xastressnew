# Trust the SmartCleaner SELF-SIGNED certificate on THIS machine (run PowerShell as Administrator).
# Afterwards Windows shows the publisher "SmartCleaner (Self-Signed)" as valid instead of "Unknown publisher".
# Only do this on machines you own: anyone holding the matching .pfx could sign programs this machine would trust.
param([string]$Cer = "$PSScriptRoot\SmartCleaner-SelfSigned.cer", [switch]$Remove)
$ErrorActionPreference = "Stop"
$cert = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2 $Cer
foreach ($store in "Root", "TrustedPublisher") {
    $s = New-Object System.Security.Cryptography.X509Certificates.X509Store $store, "LocalMachine"
    $s.Open("ReadWrite")
    if ($Remove) { $s.Remove($cert); Write-Host "Removed from LocalMachine\$store" }
    else { $s.Add($cert); Write-Host "Added to LocalMachine\$store" }
    $s.Close()
}
Write-Host "Thumbprint: $($cert.Thumbprint)"
