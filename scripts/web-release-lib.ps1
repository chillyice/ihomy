# Windows PowerShell 5.1 / PowerShell 7，供 release-web.ps1 和本机离线测试共用。
$WebVersionPattern = '\AV(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,3})\z'
$WebUTF8 = [Text.UTF8Encoding]::new($false, $true)
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Read-WebJson([string]$Path) {
    $WebUTF8.GetString([IO.File]::ReadAllBytes($Path)) | ConvertFrom-Json -ErrorAction Stop
}

function Get-WebVersionNumber([string]$Version) {
    if ($Version -cnotmatch $WebVersionPattern) { throw "版本号格式无效 $Version" }
    return [int]$Matches[1] * 10000 + [int]$Matches[2]
}

function Get-WebDigest([string]$Path) {
    $stream = [IO.File]::OpenRead($Path)
    try {
        $sha = [Security.Cryptography.SHA256]::Create()
        try {
            return [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '').ToLowerInvariant()
        } finally { $sha.Dispose() }
    } finally { $stream.Dispose() }
}

# 文件缺失时，部分服务端把异常包装为 HTTP 200。这里只判定是否应进一步向源站核实。
function Test-WebManifestPossiblyMissing([int]$Status, $Body) {
    if ($Status -eq 404) { return $true }
    return ($Status -eq 200 -and $Body.code -eq 500 -and $Body.message -ceq '服务器内部错误' -and
        $Body.PSObject.Properties.Name -ccontains 'data' -and $null -eq $Body.data -and
        $Body.PSObject.Properties.Name -cnotcontains 'version' -and $Body.PSObject.Properties.Name -cnotcontains 'signature')
}

function Test-WebLink($Entry) {
    # OneDrive 的云文件也是 ReparsePoint。只阻止实际的符号链接和目录联接。
    return (($Entry.Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        ($Entry.LinkType -in @('SymbolicLink','Junction') -or $Entry.LinkTarget))
}

function New-WebZip([string]$Directory, [string]$Path) {
    $rootEntry = Get-Item -LiteralPath $Directory -Force
    if (Test-WebLink $rootEntry) { throw "不支持链接 $Directory" }
    $source = $rootEntry.FullName.TrimEnd('\', '/')
    if (-not [IO.Directory]::Exists($source)) { throw '找不到 Web 构建目录' }
    if ($Path.StartsWith($source + '\', [StringComparison]::OrdinalIgnoreCase)) { throw '产物目录不能放在 Web 构建目录内' }
    if (-not [IO.File]::Exists((Join-Path $source 'index.html'))) { throw 'Web 入口 index.html 缺失' }
    if ([IO.File]::Exists((Join-Path $source 'sw.js'))) { throw '请使用 app:build 产物，不可混用网页 PWA 产物' }

    $paths = [Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    $dirs = [Collections.Generic.Queue[string]]::new()
    $dirs.Enqueue($source)
    $bytes = 0L
    $count = 0
    $tmp = "$Path.$([Guid]::NewGuid().ToString('N')).tmp"
    try {
        # 明确使用 UTF-8 和正斜杠，避开不同 .NET 版本 CreateFromDirectory 的路径差异。
        $archive = [IO.Compression.ZipFile]::Open($tmp, [IO.Compression.ZipArchiveMode]::Create, [Text.Encoding]::UTF8)
        try {
            while ($dirs.Count) {
                $folder = $dirs.Dequeue()
                foreach ($entry in Get-ChildItem -LiteralPath $folder -Force) {
                    $name = $entry.FullName.Substring($source.Length + 1).Replace('\', '/')
                    if (Test-WebLink $entry) { throw "不支持链接 $name" }
                    if ($name -match '[\p{Cc}:\\]|(^|/)\.{1,2}(/|$)|^/|//|/$' -or
                        -not $paths.Add($name.Normalize())) { throw "无效或重复的资源路径 $name" }
                    if ($entry.PSIsContainer) { $dirs.Enqueue($entry.FullName); continue }
                    $count++
                    $bytes += $entry.Length
                    if ($count -gt 10000 -or $bytes -gt 256MB) { throw '资源超过 10000 项或 256 MiB 解压限制' }
                    if ($name -ceq 'index.html' -and !$entry.Length) { throw 'index.html 为空' }
                    [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                        $archive, $entry.FullName, $name, [IO.Compression.CompressionLevel]::Optimal)
                }
            }
        } finally { $archive.Dispose() }
        if ((Get-Item -LiteralPath $tmp).Length -gt 100MB) { throw '压缩包超过 100 MiB' }
        Move-Item -LiteralPath $tmp -Destination $Path -Force
    } finally {
        if ([IO.File]::Exists($tmp)) { Remove-Item -LiteralPath $tmp -Force }
    }
}

# 固定签名原文，换行只用 LF，末行无换行。notes 只供旧客户端显示，不参与安全决策。
function Get-WebManifestHash($Manifest) {
    foreach ($v in @($Manifest.version, $Manifest.minShell, $Manifest.minIOS)) {
        if ($v -isnot [string] -or $v -cnotmatch $WebVersionPattern) { throw '清单版本号无效' }
    }
    if ($Manifest.sha256 -isnot [string] -or $Manifest.sha256 -cnotmatch '\A[0-9a-f]{64}\z' -or
        ($Manifest.size -isnot [long] -and $Manifest.size -isnot [int]) -or
        $Manifest.size -le 0 -or $Manifest.size -gt 100MB) { throw '清单哈希或大小无效' }
    $lines = @('ihomy-web-v1', $Manifest.version, $Manifest.sha256,
        $Manifest.size.ToString([Globalization.CultureInfo]::InvariantCulture), $Manifest.minShell, $Manifest.minIOS)
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return ,$sha.ComputeHash($WebUTF8.GetBytes(($lines -join [char]10))) }
    finally { $sha.Dispose() }
}

# Windows CNG 的 ECDSA 签名是固定宽度的 r||s，iOS 和 Android 统一按 ASN.1 DER 传递。
function ConvertTo-WebSignature([byte[]]$Raw) {
    if ($Raw.Length -ne 64) { throw '需要 ECDSA P-256 签名' }
    [byte[]]$sequence = @()
    foreach ($start in @(0,32)) {
        $end = $start + 31
        while ($start -lt $end -and $Raw[$start] -eq 0) { $start++ }
        [byte[]]$integer = $Raw[$start..$end]
        if ($integer[0] -ge 128) { $integer = @(0) + $integer }
        $sequence += @(2, $integer.Length) + $integer
    }
    return [Convert]::ToBase64String(@(48, $sequence.Length) + $sequence)
}

function ConvertFrom-WebSignature([string]$Signature) {
    $raw = [byte[]]::new(64)
    $der = [Convert]::FromBase64String($Signature)
    if ($der.Length -gt 72 -or $der[0] -ne 48 -or $der[1] -ne $der.Length - 2) { throw '签名结构无效' }
    $pos = 2
    foreach ($end in @(32,64)) {
        $len = [int]$der[$pos + 1]
        if ($der[$pos] -ne 2 -or $len -lt 1 -or $len -gt 33 -or $pos + $len + 2 -gt $der.Length) { throw '签名整数无效' }
        $pos += 2
        $count = [Math]::Min(32, $len)
        [Array]::Copy($der, $pos + $len - $count, $raw, $end - $count, $count)
        $pos += $len
    }
    if ((ConvertTo-WebSignature $raw) -cne $Signature) { throw '签名编码无效' }
    return ,$raw
}

function Assert-WebManifest($Manifest, [string]$PublicKey) {
    $hash = Get-WebManifestHash $Manifest
    $signature = ConvertFrom-WebSignature $Manifest.signature
    $point = [Convert]::FromBase64String($PublicKey)
    if ($point.Length -ne 65 -or $point[0] -ne 4) { throw '发布公钥格式错误' }
    # BCRYPT_ECCKEY_BLOB = ECS1 + 32 (little-endian) + X + Y
    [byte[]]$blob = @(69,67,83,49,32,0,0,0) + $point[1..64]
    $key = [Security.Cryptography.CngKey]::Import($blob, [Security.Cryptography.CngKeyBlobFormat]::EccPublicBlob)
    try {
        $verifier = [Security.Cryptography.ECDsaCng]::new($key)
        try {
            if (!$verifier.VerifyHash($hash, $signature)) { throw 'Web 清单签名无效' }
        } finally { $verifier.Dispose() }
    } finally { $key.Dispose() }
}

function Set-WebSignature($Manifest, [string]$PublicKey) {
    # 发布私钥只由本机当前用户的 CNG 提供，不导出、不交给远端或客户端。
    $key = [Security.Cryptography.CngKey]::Open('ihomy.web.release.v1',
        [Security.Cryptography.CngProvider]::MicrosoftSoftwareKeyStorageProvider)
    try {
        $signer = [Security.Cryptography.ECDsaCng]::new($key)
        try {
            $Manifest.signature = ConvertTo-WebSignature $signer.SignHash((Get-WebManifestHash $Manifest))
        } finally { $signer.Dispose() }
    } finally { $key.Dispose() }
    Assert-WebManifest $Manifest $PublicKey
}
