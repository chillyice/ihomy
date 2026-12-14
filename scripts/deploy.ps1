<#
.SYNOPSIS
  ihomy 一键部署流水线(本地构建 → scp 上传 → 远程重启)
.DESCRIPTION
  在 Windows 本地编译后端 jar + 前端 dist,scp 上传到 Linux 服务器,远程重启 systemd 服务。
  服务器默认:ihomy.top,SSH 端口 19068,root 登录(已在服务器配置 SSH 公钥免密)。
  jar 内嵌的 application.yml 为共同基线(端口/URL/mybatis/jwt/logging)。
  测试/生产差异配置(MySQL/Redis 密码、上传路径、验证码、天气凭证)放外挂文件 external.yml,
  通过环境变量 IHOMY_CONFIG_PATH 指向,ExternalConfigLoader 以最高优先级加载。
  默认不覆盖服务器外挂文件;需上传时用 -UploadExternal。
.PARAMETER BackendOnly
  仅部署后端(跳过前端构建与上传)
.PARAMETER FrontendOnly
  仅部署前端(跳过后端构建与上传)
.PARAMETER SkipBuild
  跳过本地构建,直接用现有 target/ihomy-backend.jar 与 frontend/dist 部署
.PARAMETER UploadExternal
  上传外挂配置文件到服务器(默认不上传,避免覆盖生产配置)
  上传时自动备份服务器旧文件为 external.yml.bak,再原子替换
  需配合 -ExternalConfig 指定本地 external.yml 路径
.PARAMETER ExternalConfig
  本地外挂配置文件路径(配合 -UploadExternal 使用)
  默认:backend/src/main/resources/external.yml(若存在)
.PARAMETER Server
  服务器地址(默认 ihomy.top)
.PARAMETER Port
  SSH 端口(默认 19068)
.PARAMETER User
  SSH 登录用户(默认 root,需配置公钥免密)
.PARAMETER RemoteRoot
  服务器项目根目录，须为无空格的绝对路径(默认 /opt/ihomy)
.EXAMPLE
  .\scripts\deploy.ps1                  # 全量部署(不动外挂配置)
  .\scripts\deploy.ps1 -BackendOnly     # 只更后端
  .\scripts\deploy.ps1 -SkipBuild       # 跳过构建直接部署(已 build 过)
  .\scripts\deploy.ps1 -UploadExternal  # 上传外挂配置(首次部署或配置变更时)
  .\scripts\deploy.ps1 -UploadExternal -ExternalConfig D:\path\to\external.yml
#>
[CmdletBinding()]
param(
  [switch]$BackendOnly,
  [switch]$FrontendOnly,
  [switch]$SkipBuild,
  [switch]$UploadExternal,
  [string]$ExternalConfig,
  [ValidatePattern('\A[a-z0-9][a-z0-9.-]*\z')][string]$Server = 'ihomy.top',
  [ValidateRange(1,65535)][int]$Port = 19068,
  [ValidatePattern('\A[a-z_][a-z0-9_-]*\z')][string]$User = 'root',
  [ValidatePattern('\A(/[a-z0-9_-][a-z0-9_.-]*)+\z')][string]$RemoteRoot = '/opt/ihomy'
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root 'backend'
$Frontend = Join-Path $Root 'frontend'
$runId = [guid]::NewGuid().ToString('N')
$distTar = Join-Path $env:TEMP "ihomy-frontend-$runId.tar.gz"

function Write-Step($msg) { Write-Host "`n==> $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "    [OK] $msg" -ForegroundColor Green }
function Write-Warn($msg) { Write-Host "    [!!] $msg" -ForegroundColor Yellow }
function Remove-LocalArchive {
  if (-not $BackendOnly) { Remove-Item -LiteralPath $distTar -Force -ErrorAction SilentlyContinue }
}
function Die($msg) {
  Remove-LocalArchive
  Write-Host "    [ERR] $msg" -ForegroundColor Red
  exit 1
}
trap { Remove-LocalArchive; throw $_ }

# 通过 base64 把 bash 脚本传到远程执行,避免 PowerShell 管道 CRLF/编码问题
function Invoke-RemoteBash($script) {
  $lf = $script -replace "`r`n", "`n"
  $b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($lf))
  & ssh @sshOpts "$User@$Server" "echo '$b64' | base64 -d | bash 2>&1"
}

# SSH/SCP 公共参数
$sshOpts = @('-p', "$Port", '-o', 'ConnectTimeout=15', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=accept-new')

# ---------- 前置检查 ----------
Write-Step '前置检查'
if ($FrontendOnly -and $BackendOnly) { Die '-FrontendOnly 与 -BackendOnly 不能同时使用' }
if ($FrontendOnly -and $UploadExternal) { Die '仅部署前端不能同时覆盖后端配置' }
Write-Ok "本次部署标识 $runId"
if (-not $FrontendOnly -and -not $SkipBuild) {
  if (-not $env:JAVA_HOME) {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if (-not $javaCmd) { Die '未找到 java，请安装 JDK 21 并配置 JAVA_HOME' }
    $env:JAVA_HOME = (Get-Item -LiteralPath $javaCmd.Source).Directory.Parent.FullName
  }
  if (-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { Die 'JAVA_HOME 无效' }
  Write-Ok "JAVA_HOME: $env:JAVA_HOME"
}

# 工具
foreach ($t in 'ssh','scp') {
  if (-not (Get-Command $t -ErrorAction SilentlyContinue)) { Die "未找到 $t,Windows 10+ 自带 OpenSSH" }
}
Write-Ok 'ssh / scp 可用'

# tar 固定用 Windows 自带 bsdtar:从 Git Bash 调起本脚本时 PATH 里 GNU tar 优先,
# 它会把 C:\ 路径的冒号解析成远程主机名("Cannot connect to C")导致打包 dist 失败
$tarExe = Join-Path $env:SystemRoot 'System32\tar.exe'
if (-not $BackendOnly -and -not (Test-Path -LiteralPath $tarExe)) { Die "未找到 Windows 自带 tar: $tarExe" }

# ---------- 构建后端 ----------
if (-not $FrontendOnly) {
  Write-Step '构建后端 (mvnw clean package)'

  if ($SkipBuild) {
    & (Join-Path $PSScriptRoot 'clean-build-target.ps1') -CheckOnly
    if ($LASTEXITCODE -ne 0) { Die '后端构建目录检查失败' }
  } else {
    # 清理器只处理本仓产物。锁定时核对具体文件和进程的启动路径，部署不负责停止本地服务。
    # OneDrive 会给 target 盖 ReadOnly+ReparsePoint,mvn clean 的普通删除会失败(踩坑速查 §1.14)
    & (Join-Path $PSScriptRoot 'clean-build-target.ps1') -Path (Join-Path $Backend 'target')
    if ($LASTEXITCODE -ne 0) { Die '清理 backend\target 失败,部署中止' }
    # mvnw.cmd 在当前目录找 .mvn/wrapper,必须先切到 backend 目录
    Push-Location -LiteralPath $Backend
    try {
      & '.\mvnw.cmd' -B -q clean package -DskipTests
      if ($LASTEXITCODE -ne 0) { Die '后端构建失败' }
    } finally { Pop-Location }
  }

  $jar = Join-Path $Backend 'target\ihomy-backend.jar'
  if (-not (Test-Path -LiteralPath $jar -PathType Leaf) -or (Get-Item -LiteralPath $jar).Length -eq 0) { Die '后端 jar 缺失或为空' }
  if (-not (Test-Path -LiteralPath (Join-Path $Root 'VERSION') -PathType Leaf)) { Die '缺少 VERSION' }
  $jarSize = [math]::Round((Get-Item -LiteralPath $jar).Length / 1MB, 1)
  Write-Ok "后端 jar 就绪 ($jarSize MB)"
}

# ---------- 构建前端 ----------
if (-not $BackendOnly) {
  Write-Step '构建前端 (npm run build)'

  if (-not $SkipBuild) {
    if (-not (Test-Path (Join-Path $Frontend 'node_modules'))) {
      & npm install --prefix $Frontend --no-audit --no-fund
      if ($LASTEXITCODE -ne 0) { Die '前端依赖安装失败' }
    }
    # PowerShell 5.1 下 native 命令往 stderr 写一行(如 rolldown 的无害 warning)就会被
    # $ErrorActionPreference='Stop' 当成终止错误,所以这一段临时放宽并显式看退出码
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
      & npm run build --prefix $Frontend 2>&1 | ForEach-Object { Write-Host $_ }
    } finally {
      $ErrorActionPreference = $prevEap
    }
    if ($LASTEXITCODE -ne 0) { Die '前端构建失败' }
  }

  $dist = Join-Path $Frontend 'dist'
  foreach ($asset in 'index.html','sw.js') {
    $file = Join-Path $dist $asset
    if (-not (Test-Path -LiteralPath $file -PathType Leaf) -or (Get-Item -LiteralPath $file).Length -eq 0) {
      Die "dist 缺少有效的 $asset，请先运行 npm run build 恢复网页构建"
    }
  }

  # 打包 dist 为 tar.gz(单文件传输比 scp -r 快很多)
  & $tarExe --format=ustar -czf $distTar -C $dist '.'
  if ($LASTEXITCODE -ne 0) { Die '打包 dist 失败' }
  $tarSize = [math]::Round((Get-Item $distTar).Length / 1MB, 1)
  Write-Ok "前端 dist 打包完成 ($tarSize MB)"
}

# 本地产物通过检查后才连接服务器。
Write-Step "测试 SSH 连接 $User@${Server}:$Port"
& ssh @sshOpts "$User@$Server" 'echo ok' | Out-Null
if ($LASTEXITCODE -ne 0) { Die 'SSH 免密登录失败，请检查连接和公钥配置' }
Write-Ok 'SSH 连接正常'

# ---------- 上传外挂配置(可选)----------
if ($UploadExternal) {
  Write-Step '上传外挂配置文件 external.yml'

  # 确定本地 external.yml 路径
  if (-not $ExternalConfig) {
    $ExternalConfig = Join-Path $Backend 'src\main\resources\external.yml'
  }
  if (-not (Test-Path -LiteralPath $ExternalConfig -PathType Leaf)) {
    Die "外挂配置文件不存在: $ExternalConfig(用 -ExternalConfig 指定路径,或从 external.yml.template 复制填写)"
  }
  $ExternalConfig = (Resolve-Path -LiteralPath $ExternalConfig).ProviderPath
  Write-Ok "本地外挂配置: $ExternalConfig"

  # 服务器路径
  $remoteConfigDir = "$RemoteRoot/config"
  $remoteExternalNew = "$remoteConfigDir/external.yml.new-$runId"
  $remoteExternal = "$remoteConfigDir/external.yml"

  # 确保 config 目录存在
  & ssh @sshOpts "$User@$Server" "mkdir -p $remoteConfigDir && cd $remoteConfigDir && test x`$(pwd -P) = x$remoteConfigDir"
  if ($LASTEXITCODE -ne 0) { Die '远程 mkdir config 失败' }

  # 上传到 .new(原子替换)
  & scp -P $Port $ExternalConfig "${User}@${Server}:$remoteExternalNew"
  if ($LASTEXITCODE -ne 0) { Die '上传 external.yml 失败' }
  Write-Ok 'external.yml 上传完成'

  # 远程:备份旧文件 → 替换;确保 systemd unit 有 IHOMY_CONFIG_PATH
  $externalScript = @"
set -e
cd $remoteConfigDir
[ "`$(pwd -P)" = '$remoteConfigDir' ]
# 备份旧文件(若存在)
if [ -f external.yml ]; then
  [ ! -L external.yml ] && [ ! -L external.yml.bak ] || exit 1
  cp -p external.yml external.yml.bak
  echo 'BACKED_UP'
fi
chown ihomy:ihomy external.yml.new-$runId
chmod 640 external.yml.new-$runId
mv -T external.yml.new-$runId external.yml

# 检查 systemd unit 是否已设 IHOMY_CONFIG_PATH
UNIT_FILE=/etc/systemd/system/ihomy-backend.service
if [ -f "`$UNIT_FILE" ] && ! grep -q 'IHOMY_CONFIG_PATH' "`$UNIT_FILE"; then
  # 在 [Service] 段追加 Environment 行(若已有则不动)
  sed -i '/^\[Service\]/a Environment=IHOMY_CONFIG_PATH=$remoteExternal' "`$UNIT_FILE"
  systemctl daemon-reload
  echo 'UNIT_UPDATED'
fi
echo 'DONE'
"@

  $result = Invoke-RemoteBash $externalScript
  if ($LASTEXITCODE -ne 0 -or -not ($result -match '^DONE$')) {
    Die '外挂配置部署失败'
  }
  if ($result -match 'BACKED_UP') { Write-Ok '已备份旧 external.yml → external.yml.bak' }
  if ($result -match 'UNIT_UPDATED') { Write-Ok '已为 systemd unit 添加 IHOMY_CONFIG_PATH 环境变量' }
  Write-Ok "外挂配置已部署到 $remoteExternal(重启后端后生效)"
}

# ---------- 数据库迁移 ----------
if (-not $FrontendOnly) {
  $migrationsFile = Join-Path $Backend 'src\main\resources\migrations.sql'
  if (Test-Path -LiteralPath $migrationsFile -PathType Leaf) {
    $migContent = [IO.File]::ReadAllText($migrationsFile, [Text.Encoding]::UTF8)
    # 跳过只有注释/空行的文件(至少有一条非注释非空行才执行)
    $hasSql = $false
    foreach ($l in $migContent -split "`n") {
      $t = $l.Trim()
      if ($t -and -not $t.StartsWith('--')) { $hasSql = $true; break }
    }
    if ($hasSql) {
      Write-Step '执行数据库迁移脚本(migrations.sql)'
      $remoteSql = "/tmp/ihomy-migrations-$runId.sql"
      & scp -P $Port $migrationsFile "${User}@${Server}:$remoteSql"
      if ($LASTEXITCODE -ne 0) { Die '上传 migrations.sql 失败' }
      # EXIT 清理不覆盖 mysql 的退出码。source 还可能在返回 0 时输出 ERROR。
      $migrationScript = @"
set -e
trap 'rm -f -- $remoteSql' EXIT
mysql -uroot --default-character-set=utf8mb4 ihomy -e 'source $remoteSql'
echo MIGRATED
"@
      $migResult = Invoke-RemoteBash $migrationScript
      if ($LASTEXITCODE -ne 0 -or -not ($migResult -match '^MIGRATED$') -or ($migResult -match '\bERROR\b')) {
        Die '数据库迁移失败或状态不明，已停止后续部署。请在服务器核实迁移结果，避免暴露 SQL 数据'
      }
      Write-Ok '数据库迁移完成'
    } else {
      Write-Step '数据库迁移(migrations.sql 无可执行语句,跳过)'
    }
  }
}

# ---------- 部署后端 ----------
if (-not $FrontendOnly) {
  Write-Step '部署后端:上传 jar'
  $remoteTarget = "$RemoteRoot/backend/target"
  $remoteJarNew = "$remoteTarget/ihomy-backend.jar.new-$runId"

  # 确保 target 目录存在
  & ssh @sshOpts "$User@$Server" "mkdir -p $remoteTarget && cd $remoteTarget && test x`$(pwd -P) = x$remoteTarget"
  if ($LASTEXITCODE -ne 0) { Die '远程 mkdir target 失败' }

  # 上传到 .new 文件(不直接覆盖,原子替换)
  & scp -P $Port $jar "${User}@${Server}:$remoteJarNew"
  if ($LASTEXITCODE -ne 0) { Die '上传 jar 失败' }
  Write-Ok 'jar 上传完成'

  # 上传仓库根 VERSION:后端 HealthController 读 WorkingDirectory(/opt/ihomy/backend)的 ../VERSION,
  # 即 $RemoteRoot/VERSION。不传则 /ops/health 与运维页「服务器状态」的版本号恒为 unknown。
  & scp -P $Port (Join-Path $Root 'VERSION') "${User}@${Server}:$RemoteRoot/VERSION.new-$runId"
  if ($LASTEXITCODE -ne 0) { Die '上传 VERSION 失败' }
  Write-Ok 'VERSION 已暂存'

  Write-Step '部署后端:替换 jar + 重启'
  # jar 内嵌的 application.yml 为共同基线(端口/URL/mybatis/jwt/logging)
  # 测试/生产差异配置由外挂文件 external.yml 覆盖(IHOMY_CONFIG_PATH 指向)
  # 回滚与切换在同一个远程进程内执行，只有本次实际替换后才可能恢复。
  $deployScript = @"
set -e
cd $remoteTarget
[ "`$(pwd -P)" = '$remoteTarget' ]
[ -s ihomy-backend.jar.new-$runId ] && [ -s ../../VERSION.new-$runId ] || exit 1
[ ! -L ihomy-backend.jar ] && [ ! -L ../../VERSION ] || exit 1
chown ihomy:ihomy ihomy-backend.jar.new-$runId
if [ -f ihomy-backend.jar ]; then
  cp -p ihomy-backend.jar ihomy-backend.jar.bak-$runId
fi
if [ -f ../../VERSION ]; then
  cp -p ../../VERSION ../../VERSION.bak-$runId
fi

restore_backend() {
  if [ -f ihomy-backend.jar.bak-$runId ]; then
    mv -T ihomy-backend.jar.bak-$runId ihomy-backend.jar
    if [ -f ../../VERSION.bak-$runId ]; then
      mv -T ../../VERSION.bak-$runId ../../VERSION
    else
      rm -f -- ../../VERSION
    fi
    if [ -f application.yml.legacy-$runId ]; then
      mv -T application.yml.legacy-$runId application.yml
    fi
    systemctl restart ihomy-backend
    systemctl is-active --quiet ihomy-backend
    echo ROLLBACK_OK
  fi
}
mv -T ihomy-backend.jar.new-$runId ihomy-backend.jar
trap restore_backend EXIT
mv -T ../../VERSION.new-$runId ../../VERSION
if [ -f application.yml ]; then
  mv -T application.yml application.yml.legacy-$runId
  echo 'EXTERNAL_CONFIG_REMOVED'
fi
systemctl restart ihomy-backend
for i in {1..30}; do
  sleep 1
  if systemctl is-active --quiet ihomy-backend; then
    trap - EXIT
    echo ACTIVE
    exit 0
  fi
done
exit 1
"@

  $result = Invoke-RemoteBash $deployScript
  if ($LASTEXITCODE -ne 0 -or -not ($result -match '^ACTIVE$')) {
    if ($result -match '^ROLLBACK_OK$') { Write-Warn '已恢复本次切换前的 jar 和 VERSION，须复核服务健康' }
    else { Write-Warn "未确认回滚结果，请按 $runId 核查服务器文件与服务状态" }
    Die '后端部署失败，迁移与外挂配置不会自动撤销'
  }
  if ($result -match 'EXTERNAL_CONFIG_REMOVED') { Write-Ok "旧 application.yml 已改名为 application.yml.legacy-$runId" }
  Write-Ok '后端 jar 已替换,服务已重启'
}

# ---------- 部署前端 ----------
if (-not $BackendOnly) {
  Write-Step '部署前端:上传 dist.tar.gz'
  $remoteTar = "/tmp/ihomy-frontend-dist-$runId.tar.gz"
  try { & scp -P $Port $distTar "${User}@${Server}:$remoteTar" }
  finally { Remove-LocalArchive }
  if ($LASTEXITCODE -ne 0) { Die '上传 dist 失败' }
  Write-Ok 'dist 上传完成'

  Write-Step '部署前端:替换 dist + reload nginx'
  $frontendScript = @"
set -e
trap 'rm -f -- $remoteTar' EXIT
cd $RemoteRoot/frontend
[ "`$(pwd -P)" = '$RemoteRoot/frontend' ]
[ ! -L dist ]
mkdir dist.new-$runId
tar -xzf $remoteTar -C dist.new-$runId
[ -s dist.new-$runId/index.html ] && [ -s dist.new-$runId/sw.js ] || exit 1
chown -R ihomy:ihomy dist.new-$runId
# 独立检查，nginx -t 失败时旧 dist 仍在原位。
nginx -t

restore_frontend() {
  rm -f -- $remoteTar
  if [ -d dist.bak-$runId ]; then
    if [ -d dist ]; then mv -T dist dist.failed-$runId; fi
    mv -T dist.bak-$runId dist
    systemctl reload nginx
    echo ROLLBACK_OK
  fi
}
if [ -d dist ]; then
  mv -T dist dist.bak-$runId
  trap restore_frontend EXIT
fi
mv -T dist.new-$runId dist
systemctl reload nginx
trap - EXIT
rm -f -- $remoteTar
echo DONE
"@

  $result = Invoke-RemoteBash $frontendScript
  if ($LASTEXITCODE -ne 0 -or -not ($result -match '^DONE$')) {
    if ($result -match '^ROLLBACK_OK$') { Write-Warn '已恢复本次切换前的 dist 并重新加载 nginx' }
    else { Write-Warn "未确认切换或回滚结果，请按 $runId 核查服务器文件与服务状态" }
    Die '前端部署失败，已完成的后端步骤不会自动撤销'
  }
  Write-Ok '前端 dist 已替换,nginx 已 reload'
}

# ---------- 健康检查 ----------
# Spring Boot 在 2GB 服务器启动较慢,is-active 只表示进程在跑,不代表 HTTP 已就绪
# 探 /api/public/health:独立探活端点,内部已确认 DB/Redis 可用才回 200(比探业务接口更贴近"就绪")
Write-Step '健康检查'
Start-Sleep -Seconds 5
$healthOk = $false
for ($i = 1; $i -le 12; $i++) {
  try {
    $resp = Invoke-WebRequest -Uri "https://$Server/api/public/health" -UseBasicParsing -TimeoutSec 8
    if ($resp.StatusCode -eq 200 -and ($resp.Content | ConvertFrom-Json).data.status -ceq 'UP') {
      Write-Ok "API 健康检查通过(尝试 $i 次)"
      $healthOk = $true
      break
    }
  } catch { }
  if ($i -lt 12) {
    Write-Warn "第 $i 次检查未就绪，等待 5 秒后重试..."
    Start-Sleep -Seconds 5
  }
}
if (-not $healthOk) {
  Write-Warn "未确认健康，保留本次备份（$runId）。请在服务器核实日志，以下仅列出错误类型。"
  & ssh @sshOpts "$User@$Server" "tail -n 40 /var/log/ihomy/backend.log /var/log/ihomy/backend.err.log 2>/dev/null | grep -Eo '[A-Za-z]+(Error|Exception)' | sort | uniq -c"
  Die 'API 健康检查未通过，未自动回滚'
}

# 只清理本次成功切换的组件。历史备份、其他组件以及配置备份均保留。
$cleanupScript = "set -e`n"
if (-not $FrontendOnly) {
  $cleanupScript += @"
cd $RemoteRoot/backend/target
[ "`$(pwd -P)" = '$RemoteRoot/backend/target' ]
rm -f -- ihomy-backend.jar.bak-$runId ../../VERSION.bak-$runId

"@
}
if (-not $BackendOnly) {
  $cleanupScript += @"
cd $RemoteRoot/frontend
[ "`$(pwd -P)" = '$RemoteRoot/frontend' ]
rm -rf -- dist.bak-$runId

"@
}
$result = Invoke-RemoteBash ($cleanupScript + "echo CLEANED")
if ($LASTEXITCODE -ne 0 -or -not ($result -match '^CLEANED$')) { Write-Warn "备份清理未确认，请核查 $runId" }

Write-Host ""
Write-Host "==> 部署完成: https://$Server" -ForegroundColor Cyan
if (-not $FrontendOnly -and -not $BackendOnly) {
  Write-Host "    后端 + 前端均已更新" -ForegroundColor Gray
} elseif ($FrontendOnly) {
  Write-Host "    仅前端已更新" -ForegroundColor Gray
} else {
  Write-Host "    仅后端已更新" -ForegroundColor Gray
}
