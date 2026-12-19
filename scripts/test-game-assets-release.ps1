# 离线验证 APK、IPA 和双端 Web ZIP 的资源发布。加 -BuiltAssets 一并检查 app:build 实际生成的资源。
param([switch]$BuiltAssets)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'web-release-lib.ps1')
$release = Join-Path $PSScriptRoot 'release-game-assets.ps1'
$version = [IO.File]::ReadAllText((Join-Path $PSScriptRoot '..\VERSION')).Trim()
$temp = Join-Path ([IO.Path]::GetTempPath()) ('ihomy-game-assets-' + [Guid]::NewGuid().ToString('N'))
$manifest = Join-Path $temp 'manifest.json'
$mock = @{ ssh = 0; scp = 0; http = 0; missing = @() }
$gitBash = Join-Path (Split-Path (Split-Path (Get-Command git.exe).Source)) 'bin\bash.exe'
function ssh {
    $mock.ssh++
    if ($args[-1] -match 'for h in ' -and (Test-Path -LiteralPath $gitBash)) {
        & $gitBash -n -c $args[-1]
        if ($LASTEXITCODE -ne 0) { throw '远端批量校验脚本语法错误' }
    }
    $global:LASTEXITCODE = 0
    if ($args[-1] -match 'then echo') { return $mock.missing }
}
function scp {
    $mock.scp++
    $global:LASTEXITCODE = 0
    if ($args.Count -ne 4 -or $args[2] -cne $bin -or $args[3] -notmatch '/app/game-assets/\.upload-') {
        throw '上传的文件或目录有误'
    }
}
function curl.exe {
    $mock.http++
    $global:LASTEXITCODE = 0
    if (!$args[-1].EndsWith("/files/app/game-assets/$digest.bin")) { throw '回验路径有误' }
    return "HTTP/2 200`r`nContent-Length: 3`r`n"
}
function Assert-Rejected([scriptblock]$Action) {
    try { & $Action } catch { return }
    throw "输入应被拒绝 $Action"
}
function New-TestArchive([string]$Path, [string]$Entry) {
    $archive = [IO.Compression.ZipFile]::Open($Path, [IO.Compression.ZipArchiveMode]::Create)
    try { [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $manifest, $Entry) }
    finally { $archive.Dispose() }
}

try {
    [void][IO.Directory]::CreateDirectory($temp)
    [IO.File]::WriteAllBytes($manifest, [byte[]](1,2,3))
    $digest = Get-WebDigest $manifest
    $bin = Join-Path $temp "$digest.bin"
    [IO.File]::Copy($manifest, $bin)
    $row = @{ sha256 = $digest; bytes = 3; files = @() }
    $json = @{ version = $version; groups = @{ one = @($row); two = @($row) } } | ConvertTo-Json -Depth 6
    [IO.File]::WriteAllBytes($manifest, $WebUTF8.GetBytes($json))
    $entries = @{ apk = 'assets/public/game-assets.json'; ipa = 'Payload/App.app/public/game-assets.json'; zip = 'game-assets.json' }
    foreach ($ext in $entries.Keys) {
        $package = Join-Path $temp "check.$ext"
        New-TestArchive $package $entries[$ext]
        & $release -ArchivePath $package -AssetDir $temp -PackageOnly
    }
    [IO.File]::WriteAllBytes($manifest, $WebUTF8.GetBytes($json + ' '))
    Assert-Rejected { & $release -ArchivePath $package -AssetDir $temp }
    [IO.File]::WriteAllBytes($manifest, $WebUTF8.GetBytes($json.Replace($version, 'old')))
    $stale = Join-Path $temp 'old.zip'
    New-TestArchive $stale $entries.zip
    Assert-Rejected { & $release -ArchivePath $stale -AssetDir $temp }
    [IO.File]::WriteAllBytes($manifest, $WebUTF8.GetBytes($json))
    [IO.File]::WriteAllBytes($bin, [byte[]](3,2,1))
    Assert-Rejected { & $release -ArchivePath $package -AssetDir $temp }
    if ($mock.ssh -or $mock.scp -or $mock.http) { throw '仅打包或校验失败时不应联网' }
    & $release -ArchivePath $package -VerifyOnly
    if ($mock.ssh -or $mock.scp -or $mock.http -ne 1) { throw '只读回验不应上传，重复哈希只查一次' }
    [IO.File]::WriteAllBytes($bin, [byte[]](1,2,3))
    & $release -ArchivePath $package -AssetDir $temp
    if ($mock.scp -or !$mock.ssh) { throw '不应重复上传已有资源' }
    $mock.missing = @($digest)
    & $release -ArchivePath $package -AssetDir $temp
    if ($mock.scp -ne 1 -or $mock.http -ne 3) { throw '缺失的资源应上传并回验' }
    $mock.missing = @('../invalid')
    Assert-Rejected { & $release -ArchivePath $package -AssetDir $temp }
    if ($mock.scp -ne 1) { throw '禁止使用未知远端路径上传' }
    if ($BuiltAssets) {
        $manifest = (Get-Item -LiteralPath (Join-Path $PSScriptRoot '..\frontend\dist-game-assets\manifest.json')).FullName
        $sample = Join-Path $temp 'built.zip'
        New-TestArchive $sample $entries.zip
        & $release -ArchivePath $sample -PackageOnly
    }
} finally {
    Get-ChildItem -LiteralPath $temp -File | Remove-Item -Force
    Remove-Item -LiteralPath $temp -Force
}
Write-Host '游戏资源发布离线验证通过'
