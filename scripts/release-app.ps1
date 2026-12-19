# ihomy Android 客户端发版:构建 → 校验 → 上传 → 回验,一条命令跑完。
#
# 口径:接口 /api/public/app/latest 以 uploads/app 里实际存在的最高版本包为准(AndroidReleaseService),
# 所以本脚本只要把包按 ihomy-V<主>.<次>.apk 传上去就生效——不用改 external.yml、不用重启后端,
# 也就不会出现「网页发了新版本、客户端还提示上次版本」的断层。
#
# 用法(仓库根):
#   powershell -ExecutionPolicy Bypass -File scripts/release-app.ps1
#   powershell -ExecutionPolicy Bypass -File scripts/release-app.ps1 -SkipBuild   # 复用 APK 与对应的 frontend/dist-game-assets
#   powershell -ExecutionPolicy Bypass -File scripts/release-app.ps1 -VerifyOnly  # 用本地 APK 只读回验，不构建、不上传
#   powershell -ExecutionPolicy Bypass -File scripts/release-app.ps1 -SkipWebRestore  # 不恢复网页 dist(一般别用)
#
# 注意:app 模式构建会覆盖 frontend/dist(抹掉 PWA 产物),脚本结束默认重新 npm run build 复原,
# 免得之后用 deploy.ps1 -SkipBuild 把「无 Service Worker 的网页」发上线。
param(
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

# 覆盖安装必须是同一个签名(换签名老用户装不上),与历史包对齐
$ExpectedCertSha256 = '93634d1b24e4a1ec1d9f4b8863f5feb8134d3a2233b9ffd276cf573ea4dd1c98'

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$frontend = Join-Path $root 'frontend'
$android = Join-Path $frontend 'android'
$version = [IO.File]::ReadAllText((Join-Path $root 'VERSION')).Trim()
if ($version -cnotmatch '\AV[0-9]+\.[0-9]+\z') { throw 'VERSION 格式无效' }
$apk = Join-Path $android 'app\build\outputs\apk\release\app-release.apk'

function Step($text) { Write-Host "==> $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "!!  $text" -ForegroundColor Red; exit 1 }

if ($VerifyOnly -and ($SkipBuild -or $SkipWebRestore)) { Fail '-VerifyOnly 单独使用，不执行构建和上传' }
Step "目标版本 $version"

if (-not $VerifyOnly) {
    $originalJavaHome = $env:JAVA_HOME
    try {
        if (-not $SkipBuild) {
            Step '前端按壳模式构建 + cap sync(会覆盖 frontend/dist)'
            Push-Location $frontend
            try {
                npm run app:sync
                if ($LASTEXITCODE -ne 0) { throw 'app:sync 失败' }
            } finally { Pop-Location }

            Step '打包 release APK'
            Push-Location $android
            try {
                $env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
                .\gradlew.bat :app:assembleRelease
                if ($LASTEXITCODE -ne 0) { throw 'assembleRelease 失败' }
            } finally { Pop-Location }
        }
    } finally {
        $env:JAVA_HOME = $originalJavaHome
        # 即使 Android 构建中止也要恢复 PWA。恢复失败时不继续上传。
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

if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { Fail "找不到安装包:$apk(先去掉 -SkipBuild 构建一次)" }

Step '校验版本号与签名'
$buildTools = Get-ChildItem (Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools') -Directory |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $buildTools) { Fail '找不到 Android build-tools(SDK 未安装?)' }
$aapt = Join-Path $buildTools.FullName 'aapt2.exe'
if (-not (Test-Path $aapt)) { $aapt = Join-Path $buildTools.FullName 'aapt.exe' }
$apksigner = Join-Path $buildTools.FullName 'apksigner.bat'

$badging = & $aapt dump badging $apk
if ($LASTEXITCODE -ne 0) { Fail '读取 APK 元数据失败' }
$nameLine = $badging | Select-String -Pattern "versionName='([^']+)'" | Select-Object -First 1
if (-not $nameLine) { Fail '读不到 APK versionName' }
$apkVersion = $nameLine.Matches[0].Groups[1].Value
if ($apkVersion -ne $version) { Fail "APK 版本 $apkVersion 与 VERSION($version)不一致(是不是 -SkipBuild 复用了旧产物?)" }

$signature = & $apksigner verify --print-certs $apk
if ($LASTEXITCODE -ne 0) { Fail 'APK 验签失败' }
$certLine = $signature | Select-String -Pattern 'SHA-256 digest: (\w+)' | Select-Object -First 1
if (-not $certLine) { Fail 'apksigner 未输出证书指纹' }
$cert = $certLine.Matches[0].Groups[1].Value
if ($cert -ne $ExpectedCertSha256) { Fail "签名指纹不匹配:$cert(覆盖安装会失败)" }

$size = (Get-Item $apk).Length
Write-Host ("    版本 {0} / 签名 OK / {1} MB" -f $apkVersion, [math]::Round($size / 1MB, 1))

$apkName = "ihomy-$version.apk"
# APK 一经切换就能被客户端发现，必须先保证所有独立资源均可下载。
& (Join-Path $PSScriptRoot 'release-game-assets.ps1') -ArchivePath $apk -VerifyOnly:$VerifyOnly `
    -RemoteHost $RemoteHost -RemoteUser $RemoteUser -SshPort $SshPort -UploadDir $UploadDir -SiteUrl $SiteUrl
if (-not $VerifyOnly) {
    $remotePath = "$UploadDir/app/$apkName"
    $staged = "$UploadDir/app/.$apkName-$([guid]::NewGuid().ToString('N')).tmp"
    Step "上传到 ${RemoteHost}:$remotePath"
    ssh -p $SshPort "${RemoteUser}@${RemoteHost}" "mkdir -p $UploadDir/app && cd $UploadDir/app && test x`$(pwd -P) = x$UploadDir/app"
    if ($LASTEXITCODE -ne 0) { Fail '上传目录不可用' }
    scp -P $SshPort $apk "${RemoteUser}@${RemoteHost}:$staged"
    if ($LASTEXITCODE -ne 0) { Fail 'scp 上传失败' }
    ssh -p $SshPort "${RemoteUser}@${RemoteHost}" "test `$(stat -c %s $staged) = $size && chown ihomy:ihomy $staged && chmod 644 $staged && mv -T $staged $remotePath"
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
    if ($response.data.version -ceq $version) { $latest = $response; break }
}
if (-not $latest) { Fail "未确认 $version，检查缓存和服务后用 -VerifyOnly 只读复查" }
if ($latest.data.url -cne "/files/app/$apkName") { Fail '接口返回的 APK 路径不匹配' }

$head = (curl.exe -fsSI -m 30 "$SiteUrl/files/app/$apkName" | Out-String)
if ($LASTEXITCODE -ne 0 -or $head -notmatch '(?m)^HTTP/\S+ 200(?:\s|$)') { Fail '安装包直链不是 200' }
if ($head -notmatch "(?im)^Content-Length:[ `t]*$size[ `t]*`r?$") { Fail '直链 Content-Length 与本地大小不一致' }

Write-Host '    客户端启动时会收到更新提示，更新说明按需配置。'
Write-Host ('    min-supported-version = {0}' -f $latest.data.minSupported)

Step "完成:$version 的安装包已可被客户端检查到"
