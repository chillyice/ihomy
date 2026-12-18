# ihomy Android 客户端小更新(Web 资源包)发版:构建 → 打包 → 校验 → 上传 → 回验。
#
# 只改前端页面/样式/资源时跑本脚本:生成壳模式 web 包(zip)和同名旁车 json,传到
# /opt/ihomy/uploads/app/web/。客户端(支持热更的新壳)发现 APK 已是最新而 web 版本更新时,
# 在应用内下载、校验并热加载,不装 APK、不弹系统安装器。
# 改了 android/**、原生插件、权限或依赖时仍用 scripts/release-app.ps1 发大更新。
#
# 用法(仓库根):
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -Notes "修了首页天气卡片"
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -MinShell V17.99
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -SkipBuild   # 复用已构建产物,只校验+上传
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -VerifyOnly  # 用本地产物只读回验,不构建、不上传
#   powershell -ExecutionPolicy Bypass -File scripts/release-web.ps1 -SkipWebRestore  # 不恢复网页 dist(一般别用)
#
# 注意:app 模式构建会覆盖 frontend/dist(抹掉 PWA 产物),脚本结束默认重新 npm run build 复原,
# 免得之后用 deploy.ps1 -SkipBuild 把「无 Service Worker 的网页」发上线。
param(
    [string]$MinShell = '',
    [string]$Notes = '',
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

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$frontend = Join-Path $root 'frontend'
$dist = Join-Path $frontend 'dist'
$version = [IO.File]::ReadAllText((Join-Path $root 'VERSION')).Trim()
if ($version -cnotmatch '\AV[0-9]+\.[0-9]+\z') { throw 'VERSION 格式无效' }

function Step($text) { Write-Host "==> $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "!!  $text" -ForegroundColor Red; exit 1 }

function Get-LatestApkVersion {
    $raw = curl.exe -fsS -m 10 "$SiteUrl/api/public/app/latest"
    if ($LASTEXITCODE -ne 0 -or -not $raw) { return '' }
    try {
        $r = ($raw -join "`n") | ConvertFrom-Json -ErrorAction Stop
        return [string]$r.data.version
    } catch {
        return ''
    }
}

if ($MinShell -and $MinShell -cnotmatch '\AV[0-9]+\.[0-9]+\z') {
    Fail '-MinShell 格式无效,应为 V<主>.<次>'
}
if ($VerifyOnly -and ($SkipBuild -or $SkipWebRestore)) { Fail '-VerifyOnly 单独使用，不执行构建和上传' }
Step "目标版本 $version"

$outDir = Join-Path $frontend 'android\app\build\outputs\web'
$zipName = "ihomy-web-$version.zip"
$jsonName = "ihomy-web-$version.json"
$zip = Join-Path $outDir $zipName
$sidecar = Join-Path $outDir $jsonName

# minShell 默认取服务器当前最新 APK 版本(发小更新前那个壳应已具备热更能力,高于它的壳都能加载本包)
if (-not $VerifyOnly -and -not $MinShell) {
    Step '读取服务器当前最新 APK 版本作为 minShell'
    $MinShell = Get-LatestApkVersion
    if ($MinShell -cnotmatch '\AV[0-9]+\.[0-9]+\z') {
        Fail '无法从 /api/public/app/latest 获取最新 APK 版本；请用 -MinShell V<主>.<次> 指定'
    }
}
if ($MinShell) { Write-Host "    minShell = $MinShell" }

if (-not $VerifyOnly) {
    try {
        if (-not $SkipBuild) {
            Step '前端按壳模式构建(会覆盖 frontend/dist)'
            Push-Location $frontend
            try {
                npm run app:build
                if ($LASTEXITCODE -ne 0) { throw 'app:build 失败' }
            } finally { Pop-Location }

            if (-not (Test-Path -LiteralPath (Join-Path $dist 'index.html') -PathType Leaf)) {
                throw "找不到 $dist\index.html,app:build 产物不完整"
            }
            Step '打包 Web 资源包 zip'
            if (-not (Test-Path -LiteralPath $outDir -PathType Container)) {
                New-Item -ItemType Directory -Path $outDir -Force | Out-Null
            }
            if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            [System.IO.Compression.ZipFile]::CreateFromDirectory(
                $dist, $zip, [System.IO.Compression.CompressionLevel]::Optimal, $false)
            if (-not (Test-Path -LiteralPath $zip -PathType Leaf)) { throw '打包 Web 资源包 zip 失败' }
        }
    } finally {
        # 即使 Web 构建中止也要恢复 PWA。恢复失败时不继续上传。
        if (-not $SkipWebRestore) {
            Step '恢复网页构建(壳模式构建覆盖了 frontend/dist,复原 PWA 产物)'
            Push-Location $frontend
            try {
                npm run build
                if ($LASTEXITCODE -ne 0) { Fail '网页构建失败' }
            } finally { Pop-Location }
        }
    }
}

if (-not (Test-Path -LiteralPath $zip -PathType Leaf)) { Fail "找不到 Web 资源包:$zip(先去掉 -SkipBuild 构建一次)" }

# 校验 zip 根目录有入口页,并计算体积/SHA-256(回验以本地实际产物为准)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($zip)
try {
    $hasIndex = $false
    foreach ($entry in $archive.Entries) {
        if ($entry.FullName -ceq 'index.html') { $hasIndex = $true; break }
    }
    if (-not $hasIndex) { Fail 'Web 资源包根目录缺少 index.html' }
} finally {
    $archive.Dispose()
}
$size = (Get-Item -LiteralPath $zip).Length
$sha = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLowerInvariant()

if ($VerifyOnly -and -not $MinShell -and (Test-Path -LiteralPath $sidecar -PathType Leaf)) {
    try {
        $side = [IO.File]::ReadAllText($sidecar) | ConvertFrom-Json -ErrorAction Stop
        if ($side.version -ceq $version -and $side.minShell) { $MinShell = [string]$side.minShell }
    } catch {
        # 本地旁车读不到就不比对 minShell,其余字段仍回验
    }
}

Write-Host ("    版本 {0} / {1} MB / sha256 {2}" -f $version, [math]::Round($size / 1MB, 1), $sha)

if (-not $VerifyOnly) {
    # 用本地实际产物重写旁车 json(UTF-8 无 BOM),再上传
    $sidecarObj = [ordered]@{
        version = $version
        sha256 = $sha
        size = [long]$size
        minShell = $MinShell
        notes = $Notes
    }
    $json = $sidecarObj | ConvertTo-Json -Compress
    [IO.File]::WriteAllText($sidecar, $json, (New-Object System.Text.UTF8Encoding($false)))
    $jsonSize = (Get-Item -LiteralPath $sidecar).Length

    $remoteDir = "$UploadDir/app/web"
    $remoteZip = "$remoteDir/$zipName"
    $remoteJson = "$remoteDir/$jsonName"
    $guid = [guid]::NewGuid().ToString('N')
    $stagedZip = "$remoteDir/.$zipName-$guid.zip.tmp"
    $stagedJson = "$remoteDir/.$jsonName-$guid.json.tmp"
    Step "上传到 ${RemoteHost}:$remoteDir"
    ssh -p $SshPort "${RemoteUser}@${RemoteHost}" "mkdir -p $remoteDir && cd $remoteDir && test x`$(pwd -P) = x$remoteDir"
    if ($LASTEXITCODE -ne 0) { Fail '上传目录不可用' }
    scp -P $SshPort $zip "${RemoteUser}@${RemoteHost}:$stagedZip"
    if ($LASTEXITCODE -ne 0) { Fail 'scp 上传 zip 失败' }
    scp -P $SshPort $sidecar "${RemoteUser}@${RemoteHost}:$stagedJson"
    if ($LASTEXITCODE -ne 0) { Fail 'scp 上传旁车 json 失败' }
    # 先落旁车再落 zip:目录里一旦出现新 zip,它的校验信息就已经就位
    ssh -p $SshPort "${RemoteUser}@${RemoteHost}" "test `$(stat -c %s $stagedZip) = $size && test `$(stat -c %s $stagedJson) = $jsonSize && chown ihomy:ihomy $stagedZip $stagedJson && chmod 644 $stagedZip $stagedJson && mv -T $stagedJson $remoteJson && mv -T $stagedZip $remoteZip"
    if ($LASTEXITCODE -ne 0) { Fail '远程文件大小校验或切换失败，请核实上传目录' }
}

Step '回验更新接口与下载地址'
# latest 缓存 60 秒。轮询只读接口，任何失败都不重新进入上传阶段。
$latest = $null
for ($attempt = 1; $attempt -le 13; $attempt++) {
    if ($attempt -gt 1) { Start-Sleep -Seconds 5 }
    $latestRaw = curl.exe -fsS -m 10 "$SiteUrl/api/public/app/latest"
    if ($LASTEXITCODE -ne 0 -or -not $latestRaw) { continue }
    try { $response = ($latestRaw -join "`n") | ConvertFrom-Json -ErrorAction Stop }
    catch { continue }
    if ($null -eq $response.data.web) { continue }
    if ($response.data.web.version -cne $version) { continue }
    if ($response.data.web.sha256 -cne $sha) { continue }
    if ([long]$response.data.web.size -ne [long]$size) { continue }
    if ($MinShell -and $response.data.web.minShell -cne $MinShell) { continue }
    $latest = $response
    break
}
if (-not $latest) { Fail "未确认 $version 的 Web 资源包，检查缓存和服务后用 -VerifyOnly 只读复查" }
if ($latest.data.web.url -cne "/files/app/web/$zipName") { Fail '接口返回的 Web 资源包路径不匹配' }

$head = (curl.exe -fsSI -m 30 "$SiteUrl/files/app/web/$zipName" | Out-String)
if ($LASTEXITCODE -ne 0 -or $head -notmatch '(?m)^HTTP/\S+ 200(?:\s|$)') { Fail 'Web 资源包直链不是 200' }
if ($head -notmatch "(?im)^Content-Length:[ `t]*$size[ `t]*`r?$") { Fail '直链 Content-Length 与本地大小不一致' }

Write-Host ('    客户端(壳版本 >= {0})会在应用内下载并热加载,无需重装 APK。' -f $latest.data.web.minShell)
Write-Host ('    当前最新 APK 版本 = {0}' -f $latest.data.version)

Step "完成:$version 的 Web 资源包已可被客户端检查到"
