# APK 和双端 Web 包共用。iOS 单独发版时，先下载同一次 CI 的 IPA 和游戏资源工件并解压工件。
# powershell -ExecutionPolicy Bypass -File scripts/release-game-assets.ps1 -ArchivePath .\ihomy.ipa -AssetDir .\dist-game-assets
# 加 -PackageOnly 只核对本地文件，加 -VerifyOnly 只用包内清单回验线上直链。
param(
    [Parameter(Mandatory)][string]$ArchivePath,
    [string]$AssetDir = (Join-Path $PSScriptRoot '..\frontend\dist-game-assets'),
    [switch]$PackageOnly,
    [switch]$VerifyOnly,
    [ValidatePattern('\A[a-z0-9][a-z0-9.-]*\z')][string]$RemoteHost = 'ihomy.top',
    [ValidateRange(1,65535)][int]$SshPort = 19068,
    [ValidatePattern('\A[a-z_][a-z0-9_-]*\z')][string]$RemoteUser = 'root',
    [ValidatePattern('\A(/[a-z0-9_-][a-z0-9_.-]*)+\z')][string]$UploadDir = '/opt/ihomy/uploads',
    [string]$SiteUrl = 'https://ihomy.top'
)

$ErrorActionPreference = 'Stop'
if ($PackageOnly -and $VerifyOnly) { throw '-PackageOnly 与 -VerifyOnly 不能同时使用' }
. (Join-Path $PSScriptRoot 'web-release-lib.ps1')
$version = [IO.File]::ReadAllText((Join-Path $PSScriptRoot '..\VERSION')).Trim()
$pattern = switch ([IO.Path]::GetExtension($ArchivePath)) {
    '.ipa' { '\APayload/[^/]+\.app/public/game-assets\.json\z' }
    '.apk' { '\Aassets/public/game-assets\.json\z' }
    '.zip' { '\Agame-assets\.json\z' }
    default { throw '只支持 APK、IPA 或双端 Web ZIP' }
}

# 用安装包中的清单绑定资源，避免同版本多次构建后 -SkipBuild 混用另一份产物。
$archive = [IO.Compression.ZipFile]::OpenRead((Get-Item -LiteralPath $ArchivePath).FullName)
try {
    $entries = @($archive.Entries | Where-Object { $_.FullName -cmatch $pattern })
    if ($entries.Count -ne 1 -or $entries[0].Length -gt 4MB) { throw '包内游戏资源清单缺失、重复或过大' }
    $stream = $entries[0].Open()
    try {
        $buffer = [IO.MemoryStream]::new()
        try { $stream.CopyTo($buffer); $bytes = $buffer.ToArray() } finally { $buffer.Dispose() }
    } finally { $stream.Dispose() }
} finally { $archive.Dispose() }

$manifest = $WebUTF8.GetString($bytes) | ConvertFrom-Json -ErrorAction Stop
if ($manifest.version -isnot [string] -or $manifest.version -cne $version -or $manifest.groups -isnot [pscustomobject]) {
    throw "游戏资源版本或分组无效，当前 VERSION 为 $version"
}
if (!$VerifyOnly) {
    $dir = Get-Item -LiteralPath $AssetDir
    $sidecar = Get-Item -LiteralPath (Join-Path $dir.FullName 'manifest.json')
    if ((Test-WebLink $dir) -or (Test-WebLink $sidecar) -or
        ![Linq.Enumerable]::SequenceEqual($bytes, [IO.File]::ReadAllBytes($sidecar.FullName))) {
        throw '游戏资源清单与安装包不一致，请使用同一次构建的产物'
    }
}
$packs = @{}
foreach ($group in $manifest.groups.PSObject.Properties) {
    if ($group.Value -isnot [array] -or !$group.Value.Count) { throw '游戏资源分组无效' }
    foreach ($pack in $group.Value) {
        $hash = $pack.sha256
        if ($hash -isnot [string] -or $hash -cnotmatch '\A[0-9a-f]{64}\z' -or
            ($pack.bytes -isnot [long] -and $pack.bytes -isnot [int]) -or $pack.bytes -le 0 -or
            ($packs.ContainsKey($hash) -and $packs[$hash] -ne $pack.bytes)) { throw '游戏资源哈希或大小无效' }
        $packs[$hash] = $pack.bytes
    }
}
if (!$packs.Count) { throw '游戏资源清单为空' }
if (!$VerifyOnly) {
    foreach ($hash in $packs.Keys) {
        $file = Get-Item -LiteralPath (Join-Path $dir.FullName "$hash.bin")
        if ((Test-WebLink $file) -or $file.Length -ne $packs[$hash] -or (Get-WebDigest $file.FullName) -cne $hash) {
            throw "游戏资源校验失败 $hash.bin"
        }
    }
    Write-Host "已核对 $version 的 $($packs.Count) 个游戏资源包"
    if ($PackageOnly) { return }

    # 仅上传缺失或损坏的内容。旧安装包仍在使用的哈希永久保留。
    $target = "$RemoteUser@$RemoteHost"
    $remote = "$UploadDir/app/game-assets"
    $stage = '.upload-' + [guid]::NewGuid().ToString('N')
    $enter = "cd $remote && test x`$(pwd -P) = x$remote || exit 1"
    $probe = @(
        "mkdir -p $remote || exit 1", $enter,
        "for h in $($packs.Keys -join ' '); do",
        'if test -L $h.bin || ! test -f $h.bin || ! printf ''%s  %s\n'' $h $h.bin | sha256sum --status -c -; then echo $h; fi; done'
    )
    $missing = @(ssh -p $SshPort $target ($probe -join "`n"))
    if ($LASTEXITCODE -ne 0) { throw '无法核对远端游戏资源' }
    if ($missing.Count) {
        [string[]]$files = foreach ($hash in $missing) {
            if ($hash -cnotmatch '\A[0-9a-f]{64}\z' -or !$packs.ContainsKey($hash)) { throw '远端游戏资源响应无效' }
            Join-Path $dir.FullName "$hash.bin"
        }
        ssh -p $SshPort $target "$enter; mkdir -m 700 $stage"
        if ($LASTEXITCODE -ne 0) { throw '无法创建游戏资源临时目录' }
        scp -P $SshPort @files "${target}:$remote/$stage/"
        if ($LASTEXITCODE -ne 0) { throw '游戏资源上传失败' }
        $publish = @(
            'set -e', $enter, "for h in $($missing -join ' '); do",
            "f=$stage/`$h.bin",
            'test -f $f && test ! -L $f || exit 1',
            'printf ''%s  %s\n'' $h $f | sha256sum --status -c -',
            'chown ihomy:ihomy $f && chmod 644 $f && mv -T $f $h.bin || exit 1',
            'done', "rmdir $stage"
        )
        ssh -p $SshPort $target ($publish -join "`n")
        if ($LASTEXITCODE -ne 0) { throw '远端游戏资源校验或切换失败' }
    }
}

foreach ($hash in $packs.Keys) {
    $head = (curl.exe -fsSI -m 30 "$SiteUrl/files/app/game-assets/$hash.bin" | Out-String)
    if ($LASTEXITCODE -ne 0 -or $head -notmatch '(?m)^HTTP/\S+ 200(?:\s|$)' -or
        $head -notmatch "(?im)^Content-Length:[ `t]*$($packs[$hash])[ `t]*`r?$") {
        throw "游戏资源直链回验失败 $hash.bin"
    }
}
Write-Host "已回验 $($packs.Count) 个游戏资源包"
