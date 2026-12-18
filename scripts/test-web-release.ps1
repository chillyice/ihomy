# 离线自测。只用内存中的临时 P-256 密钥，不读取发布私钥、不构建、不上传。
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'web-release-lib.ps1')

$cloud = [pscustomobject]@{Attributes=[IO.FileAttributes]::ReparsePoint;LinkType=$null;LinkTarget=$null}
if (Test-WebLink $cloud) { throw '普通 OneDrive 文件不得误判为链接' }
foreach ($kind in @('Junction','SymbolicLink')) {
    $cloud.LinkType = $kind
    if (!(Test-WebLink $cloud)) { throw "应阻止链接 $kind" }
}

$missing = [pscustomobject]@{code=500; data=$null; message='服务器内部错误'}
if (!(Test-WebManifestPossiblyMissing 404 $null) -or !(Test-WebManifestPossiblyMissing 200 $missing)) {
    throw '首次发布应先核实源站状态'
}
Add-Member -InputObject $missing -NotePropertyName version -NotePropertyValue 'V19.0'
if ((Test-WebManifestPossiblyMissing 200 $missing) -or (Test-WebManifestPossiblyMissing 500 $null) -or
    (Test-WebManifestPossiblyMissing 200 ([pscustomobject]@{code=500}))) {
    throw '异常响应不得视为清单缺失'
}

function Assert-Rejected([scriptblock]$Action) {
    try { & $Action } catch { return }
    throw "预期被拒绝的输入却通过了 $Action"
}

$signer = [Security.Cryptography.ECDsaCng]::new(256)
try {
    $xy = $signer.Key.Export([Security.Cryptography.CngKeyBlobFormat]::EccPublicBlob)
    $public = [Convert]::ToBase64String(@(4) + $xy[8..71])
    $data = [ordered]@{
        version = 'V19.3'
        sha256 = 'a' * 64
        size = 123456L
        minShell = 'V18.99'
        minIOS = 'V19.0'
        signature = ''
    }
    $digest = Get-WebManifestHash $data
    $data.signature = ConvertTo-WebSignature $signer.SignHash($digest)
    $manifest = $data | ConvertTo-Json -Compress | ConvertFrom-Json
    Assert-WebManifest $manifest $public
    foreach ($field in @('version','minShell','minIOS','size','sha256','signature')) {
        $copy = $manifest.PSObject.Copy()
        $copy.$field = switch ($field) {
            'size' { 987654L }
            'sha256' { 'b' * 64 }
            'signature' { 'AAAA' }
            default { 'V19.2' }
        }
        Assert-Rejected { Assert-WebManifest $copy $public }
    }
    Assert-Rejected { Get-WebVersionNumber 'V18.02' }
    Assert-Rejected { Get-WebVersionNumber 'V10000.1' }
    if ((Get-WebVersionNumber 'V18.10') -le (Get-WebVersionNumber 'V18.9')) { throw '版本排序错误' }
    # 用独立实现检查 DER 与签名字节，避免同一编码器自签自验掩盖格式问题。
    $check = @'
const crypto = require("node:crypto")
const [point, sig] = process.argv.slice(2)
const bytes = Buffer.from(point, "base64")
const key = crypto.createPublicKey({ format: "jwk", key: { kty: "EC", crv: "P-256",
  x: bytes.subarray(1,33).toString("base64url"), y: bytes.subarray(33).toString("base64url") } })
const text = ["ihomy-web-v1","V19.3","a".repeat(64),"123456","V18.99","V19.0"].join("\n")
if (!crypto.verify("sha256", Buffer.from(text), key, Buffer.from(sig, "base64"))) process.exit(1)
'@
    $check | node - $public $data.signature
    if ($LASTEXITCODE -ne 0) { throw '独立签名验证失败' }
} finally { $signer.Dispose() }

$temp = Join-Path ([IO.Path]::GetTempPath()) ('ihomy-web-test-' + [Guid]::NewGuid().ToString('N'))
$source = Join-Path $temp 'site'
$assets = Join-Path $source '资源'
$index = Join-Path $source 'index.html'
$js = Join-Path $assets '文.js'
$sw = Join-Path $source 'sw.js'
$zip = Join-Path $temp 'test.zip'
try {
    [void][IO.Directory]::CreateDirectory($assets)
    [IO.File]::WriteAllBytes($js, $WebUTF8.GetBytes('console.log(1)'))
    Assert-Rejected { New-WebZip $source $zip }
    [IO.File]::WriteAllBytes($index, $WebUTF8.GetBytes('<html></html>'))
    New-WebZip $source $zip
    $archive = [IO.Compression.ZipFile]::OpenRead($zip)
    try {
        if ($archive.Entries.Count -ne 2 -or !$archive.GetEntry('index.html') -or !$archive.GetEntry('资源/文.js')) {
            throw '中文路径或根目录错误'
        }
    } finally { $archive.Dispose() }
    [IO.File]::WriteAllBytes($sw, [byte[]]::new(1))
    Assert-Rejected { New-WebZip $source $zip }
} finally {
    foreach ($item in @($sw, $js, $index, $zip, $assets, $source, $temp)) {
        if (Test-Path -LiteralPath $item) { Remove-Item -LiteralPath $item -Force }
    }
}
Write-Host 'Web 发布签名、篡改拒绝、版本格式和 ZIP 检查通过'
