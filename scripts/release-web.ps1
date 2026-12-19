# iOS 与 Android 共用的 Web 资源发布。仅发布已具备原生能力的页面、样式与资源。
# 新增原生能力时先发对应安装包，再在 scripts/web-release.json 提升相应系统的最低版本。
# 发布签名使用本机当前用户的 CNG 密钥 ihomy.web.release.v1。
#
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -Notes "修复首页天气显示"
#   -PackageOnly                                 只构建、本机签名和验证，完全不发布
#   -PackageOnly -DistDir <app产物> -OutputDir <输出目录>  复用壳资源及同级 dist-game-assets，不运行 npm
#   -SkipBuild                                   复用已签名产物与对应的 frontend/dist-game-assets
#   -VerifyOnly                                  以本地产物只读回验，不上传
#   -MinShell V18.3 -MinIOS V18.2                本次提高一个或两个系统的最低壳版本
#   -SkipWebRestore                              app:build 完成后不恢复 PWA 产物
param(
    [string]$MinShell = '',
    [string]$MinIOS = '',
    [string]$Notes = '',
    [switch]$PackageOnly,
    [string]$DistDir,
    [string]$OutputDir,
    [switch]$SkipBuild,
    [switch]$SkipWebRestore,
    [switch]$VerifyOnly,
    [ValidatePattern('\A[a-z0-9][a-z0-9.-]*\z')][string]$RemoteHost = 'ihomy.top',
    [ValidateRange(1,65535)][int]$SshPort = 19068,
    [ValidatePattern('\A[a-z_][a-z0-9_-]*\z')][string]$RemoteUser = 'root',
    [ValidatePattern('\A(/[a-z0-9_-][a-z0-9_.-]*)+\z')][string]$UploadDir = '/opt/ihomy/uploads',
    [string]$SiteUrl = 'https://ihomy.top'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'web-release-lib.ps1')

function Read-PublishedManifest([switch]$AllowInitial) {
    $tmp = [IO.Path]::GetTempFileName()
    try {
        $url = "$SiteUrl/files/app/web/latest.json?check=$([Guid]::NewGuid().ToString('N'))"
        $status = curl.exe -sS -m 15 -o $tmp -w '%{http_code}' --max-filesize 65536 $url
        if ($LASTEXITCODE -ne 0) { throw '读取线上 Web 清单失败' }
        $latest = if ($status -eq '200') { Read-WebJson $tmp }
        if ($AllowInitial -and (Test-WebManifestPossiblyMissing $status $latest)) {
            # 缺文件与故障可能返回同样的 JSON，只有源站确认从未发布才能跳过验签。
            ssh -p $SshPort $target "test ! -e $remoteLatest && test ! -L $remoteLatest"
            if ($LASTEXITCODE -ne 0) { throw '无法确认源站清单缺失，请检查线上签名清单或连接' }
            return $null
        }
        if ($status -ne '200') { throw "读取线上 Web 清单失败 HTTP $status" }
        Assert-WebManifest $latest $config.publicKey
        Add-Member -InputObject $latest -NotePropertyName transportHash -NotePropertyValue (Get-WebDigest $tmp)
        return $latest
    } finally { Remove-Item -LiteralPath $tmp -Force }
}

function Get-ShellFloor([string]$Field, [string]$Requested) {
    $base = $config.$Field
    if ($previous -and (Get-WebVersionNumber $previous.$Field) -gt (Get-WebVersionNumber $base)) {
        $base = $previous.$Field
    }
    if ($Requested) {
        if ((Get-WebVersionNumber $Requested) -lt (Get-WebVersionNumber $base)) { throw "$Field 不能低于 $base" }
        $base = $Requested
    }
    if ((Get-WebVersionNumber $base) -gt $versionNumber) { throw "$Field 不能高于当前版本" }
    return $base
}

if (($DistDir -or $OutputDir) -and !$PackageOnly) { throw '-DistDir 和 -OutputDir 仅用于 -PackageOnly' }
if (($VerifyOnly -and ($PackageOnly -or $SkipBuild -or $SkipWebRestore)) -or ($PackageOnly -and $SkipBuild)) {
    throw '-PackageOnly、-VerifyOnly 和 -SkipBuild 请分别使用'
}
if (($VerifyOnly -or $SkipBuild) -and $Notes) { throw '复用已签名产物时不能修改发行说明' }
if ($Notes.Length -gt 1000) { throw '发行说明不能超过 1000 字符' }

$root = Split-Path -Parent $PSScriptRoot
$frontend = Join-Path $root 'frontend'
$version = [IO.File]::ReadAllText((Join-Path $root 'VERSION')).Trim()
$versionNumber = Get-WebVersionNumber $version
$config = Read-WebJson (Join-Path $PSScriptRoot 'web-release.json')
$outDir = Join-Path $frontend 'android\app\build\outputs\web'
if ($OutputDir) { $outDir = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDir) }
$zipName = "ihomy-web-$version.zip"
$jsonName = "ihomy-web-$version.json"
$zip = Join-Path $outDir $zipName
$sidecar = Join-Path $outDir $jsonName
$latestFile = Join-Path $outDir 'latest.json'
$target = "$RemoteUser@$RemoteHost"
$remoteDir = "$UploadDir/app/web"
$remoteLatest = "$remoteDir/latest.json"
$previous = $null
if (!$PackageOnly -and !$VerifyOnly) {
    $previous = Read-PublishedManifest -AllowInitial
    if ($previous -and (Get-WebVersionNumber $previous.version) -gt $versionNumber) { throw '拒绝覆盖更新的线上版本' }
}
$androidFloor = Get-ShellFloor minShell $MinShell
$iosFloor = Get-ShellFloor minIOS $MinIOS

if (!$VerifyOnly -and !$SkipBuild) {
    [void][IO.Directory]::CreateDirectory($outDir)
    if ($DistDir) {
        New-WebZip $DistDir $zip
    } else {
        Push-Location $frontend
        try {
            try {
                npm run app:build
                if ($LASTEXITCODE -ne 0) { throw 'app:build 失败' }
                New-WebZip (Join-Path $frontend 'dist') $zip
            } finally {
                # 避免之后 deploy.ps1 -SkipBuild 误发无 Service Worker 的网页。
                if (!$SkipWebRestore) {
                    npm run build
                    if ($LASTEXITCODE -ne 0) { throw '恢复 PWA 产物失败' }
                }
            }
        } finally { Pop-Location }
    }
    # 先核对外置资源，再生成可复用的签名，避免留下缺包的同版本产物。
    $assetRoot = if ($DistDir) { (Get-Item -LiteralPath $DistDir).Parent.FullName } else { $frontend }
    & (Join-Path $PSScriptRoot 'release-game-assets.ps1') -ArchivePath $zip -PackageOnly `
        -AssetDir (Join-Path $assetRoot 'dist-game-assets')
    $manifest = [ordered]@{
        version = $version
        sha256 = Get-WebDigest $zip
        size = (Get-Item -LiteralPath $zip).Length
        minShell = $androidFloor
        minIOS = $iosFloor
        notes = $Notes
        signature = ''
    }
    Set-WebSignature $manifest $config.publicKey
    $encoded = $WebUTF8.GetBytes(($manifest | ConvertTo-Json -Compress))
    [IO.File]::WriteAllBytes($sidecar, $encoded)
    [IO.File]::WriteAllBytes($latestFile, $encoded)
}

$manifest = Read-WebJson $sidecar
Assert-WebManifest $manifest $config.publicKey
$size = (Get-Item -LiteralPath $zip).Length
$sha = Get-WebDigest $zip
if ($manifest.version -cne $version -or $manifest.sha256 -cne $sha -or $manifest.size -ne $size) {
    throw 'ZIP 与签名清单不一致，请重新打包'
}
if ((Get-WebVersionNumber $manifest.minShell) -lt (Get-WebVersionNumber $androidFloor) -or
    (Get-WebVersionNumber $manifest.minIOS) -lt (Get-WebVersionNumber $iosFloor)) {
    throw '已签名清单的最低壳版本过低，请重新打包'
}
Write-Host ("Web {0}，Android 最低 {1}，iOS 最低 {2}，{3} 字节，SHA-256 {4}" -f
    $version, $manifest.minShell, $manifest.minIOS, $size, $sha)
if ($PackageOnly) {
    Write-Host "已在 $outDir 生成并验证 ZIP 与签名清单，未上传。"
    return
}

if ($previous -and $previous.version -ceq $version -and $previous.sha256 -cne $sha) {
    throw '已有不同内容的同版本包，请提高 VERSION 后发布'
}
& (Join-Path $PSScriptRoot 'release-game-assets.ps1') -ArchivePath $zip -VerifyOnly:$VerifyOnly `
    -RemoteHost $RemoteHost -RemoteUser $RemoteUser -SshPort $SshPort -UploadDir $UploadDir -SiteUrl $SiteUrl
if (!$VerifyOnly) {
    $remoteZip = "$remoteDir/$zipName"
    $remoteJson = "$remoteDir/$jsonName"
    $guid = [guid]::NewGuid().ToString('N')
    $stagedZip = "$remoteDir/.$zipName-$guid.tmp"
    $stagedJson = "$remoteDir/.$jsonName-$guid.tmp"
    $stagedLatest = "$remoteDir/.latest-$guid.tmp"
    $jsonHash = Get-WebDigest $sidecar
    ssh -p $SshPort $target "mkdir -p $remoteDir && cd $remoteDir && test x`$(pwd -P) = x$remoteDir"
    if ($LASTEXITCODE -ne 0) { throw '上传目录不可用' }
    scp -P $SshPort $zip "$target`:$stagedZip"
    if ($LASTEXITCODE -ne 0) { throw 'scp 上传 ZIP 失败' }
    scp -P $SshPort $sidecar "$target`:$stagedJson"
    if ($LASTEXITCODE -ne 0) { throw 'scp 上传清单失败' }

    # 只有远端内容校验通过、版本化 ZIP 与旁车均已落盘后，才原子切换两端共用的入口。
    $unchanged = if ($previous) {
        "echo '$($previous.transportHash)  $remoteLatest' | sha256sum -c -"
    } else {
        "test ! -e $remoteLatest && test ! -L $remoteLatest"
    }
    $commands = @(
        "cd $remoteDir",
        "echo '$sha  $stagedZip' | sha256sum -c -",
        "echo '$jsonHash  $stagedJson' | sha256sum -c -",
        # 在目录锁内再次核实读到的线上状态，避免并发覆盖其他发布。
        "exec 9<. && flock -x 9",
        $unchanged,
        "chown ihomy:ihomy $stagedZip $stagedJson",
        "chmod 644 $stagedZip $stagedJson",
        "ln $stagedJson $stagedLatest",
        "mv -T $stagedJson $remoteJson",
        "mv -T $stagedZip $remoteZip",
        "mv -T $stagedLatest $remoteLatest"
    )
    ssh -p $SshPort $target ($commands -join ' && ')
    if ($LASTEXITCODE -ne 0) { throw '远程文件哈希校验或切换失败，请核实上传目录' }
}

$live = Read-PublishedManifest
if (!$live -or $live.signature -cne $manifest.signature) { throw '未确认已发布的双端签名清单' }
$head = (curl.exe -fsSI -m 30 "$SiteUrl/files/app/web/$zipName" | Out-String)
if ($LASTEXITCODE -ne 0 -or $head -notmatch '(?m)^HTTP/\S+ 200(?:\s|$)') { throw 'Web 资源包直链不是 200' }
if ($head -notmatch "(?im)^Content-Length:[ `t]*$size[ `t]*`r?$") { throw '直链 Content-Length 与本地大小不一致' }

# 老版 Android 的 /public/app/latest 有 60 秒缓存，回验只读，不重复上传。
for ($attempt = 1; $attempt -le 13; $attempt++) {
    if ($attempt -gt 1) { Start-Sleep -Seconds 5 }
    $raw = curl.exe -fsS -m 10 "$SiteUrl/api/public/app/latest"
    if ($LASTEXITCODE -ne 0 -or !$raw) { continue }
    try { $web = (($raw -join "`n") | ConvertFrom-Json -ErrorAction Stop).data.web }
    catch { continue }
    if ($web.version -ceq $version -and $web.sha256 -ceq $sha -and [long]$web.size -eq $size -and
        $web.minShell -ceq $manifest.minShell -and $web.url -ceq "/files/app/web/$zipName") {
        Write-Host "双端 Web 包 $version 及兼容接口已回验。" -ForegroundColor Green
        return
    }
}
throw '签名清单和 ZIP 已可用，但旧版 Android 接口未确认，请核实服务器后用 -VerifyOnly 只读复查'
