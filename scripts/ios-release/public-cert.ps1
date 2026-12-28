# Accept only the public DER .cer downloaded from Apple Developer.
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Certificate)
$ErrorActionPreference = 'Stop'
$file = Get-Item -LiteralPath $Certificate
if ($file.Extension -ine '.cer' -or $file.Length -gt 65536 -or $file.PSIsContainer) {
    throw 'Select a public Apple Distribution .cer file only.'
}
$raw = [IO.File]::ReadAllBytes($file.FullName)
if ([Security.Cryptography.X509Certificates.X509Certificate2]::GetCertContentType($raw) -ne 'Cert') {
    throw 'Expected a single public certificate.'
}
$cert = [Security.Cryptography.X509Certificates.X509Certificate2]::new($raw)
try {
    if ($cert.HasPrivateKey -or $cert.GetNameInfo('SimpleName', $false) -notlike 'Apple Distribution:*' -or
        $cert.Issuer -notmatch 'Apple Worldwide Developer Relations' -or
        $cert.NotBefore -gt (Get-Date) -or $cert.NotAfter -le (Get-Date)) {
        throw 'Check Apple Distribution certificate type, issuer and validity.'
    }
    # This is a format check only. Verify the team and signing identity separately.
    [PSCustomObject]@{
        Subject = $cert.Subject
        Expires = $cert.NotAfter
        PublicKeyHex = $cert.GetPublicKeyString()
        SHA1 = $cert.GetCertHashString()
    } | Format-List
} finally {
    $cert.Dispose()
}
