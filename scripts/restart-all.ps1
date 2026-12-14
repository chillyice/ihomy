<#
.SYNOPSIS
  ihomy 重新构建并重启(Windows):重建前后端,只重启后端。
.DESCRIPTION
  一条命令走完「停旧 → 重建 → 起后端」:
    1. 只停止已确认属于本工作树的后端(8080)和 Vite(5173/4173)监听进程。
       不清扫其他 Java 进程、父终端或 IDE。后端归属不明时中止，前端归属不明时跳过。
    2. 构建:后端 mvnw clean package -DskipTests;前端 npm run build。
    3. 启动:后端 java -jar target/ihomy-backend.jar(带外挂配置 IHOMY_CONFIG_PATH)
       在独立窗口运行,轮询到端口就绪后做一次接口冒烟。
  前端不再起常驻进程:dist 产物由本机 nginx 直接托管(静态根指向 frontend\dist,并反代 /api/),
  改版只需重新构建 + 浏览器硬刷新,不需要 vite dev/preview 窗口。
  供电源:咔哒(Kada)快捷键(Alt+I → 本脚本 -NoBrowser)、终端、ZCode 均可直接调用。
.PARAMETER SkipBuild
  跳过构建,只做「停旧 + 起后端」(想立刻重启时用,秒级完成)。
.PARAMETER NoBrowser
  不自动打开浏览器。
.EXAMPLE
  .\scripts\restart-all.ps1
  .\scripts\restart-all.ps1 -SkipBuild -NoBrowser
#>
[CmdletBinding()]
param(
  [switch]$SkipBuild,
  [switch]$NoBrowser
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root 'backend'
$Frontend = Join-Path $Root 'frontend'
$BackendPort = 8080
$WebPort = 80                                  # 本机 nginx 托管 frontend\dist
$LegacyFrontendPorts = @(5173, 4173)           # 历史遗留的 vite dev / preview 端口

function Write-Step($msg) { Write-Host "`n==> $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "    [OK] $msg" -ForegroundColor Green }
function Write-Warn($msg) { Write-Host "    [!!] $msg" -ForegroundColor Yellow }
function Die($msg)        { Write-Host "`n[ERR] $msg" -ForegroundColor Red; exit 1 }

# ---------- 外挂配置解析(与 start-all.ps1 同口径) ----------
if ($env:IHOMY_CONFIG_PATH -and (Test-Path $env:IHOMY_CONFIG_PATH)) {
  $ExternalConfig = $env:IHOMY_CONFIG_PATH
} elseif (Test-Path (Join-Path $Root 'config\external.yml')) {
  $ExternalConfig = Join-Path $Root 'config\external.yml'
} elseif (Test-Path 'D:\WorkSpace\ihomy\config\external.yml') {
  $ExternalConfig = 'D:\WorkSpace\ihomy\config\external.yml'
  Write-Warn "使用旧版配置 $ExternalConfig，建议运行 .\scripts\setup.ps1 迁移到仓库内 config\external.yml"
} else {
  Die '未找到外挂配置 external.yml，请先运行 .\scripts\setup.ps1'
}

Write-Host "ihomy 重建重启  $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" -ForegroundColor White
Write-Ok "工作目录: $Root"
Write-Ok "外挂配置: $ExternalConfig"

# ---------- 停旧服务 ----------
function Get-ListenerIds([int]$Port) {
  # 查询失败必须中止，不能把错误当成端口空闲。IPv4/IPv6 的同一 PID 只返回一次。
  Get-NetTCPConnection -State Listen -ErrorAction Stop |
    Where-Object { $_.LocalPort -eq $Port } |
    Select-Object -ExpandProperty OwningProcess -Unique
}

function Test-ProjectPath([string]$Argument, [string]$Expected) {
  if ($Argument -notmatch '^[A-Za-z]:[\\/]') { return $false }
  try { return [IO.Path]::GetFullPath($Argument) -ieq $Expected }
  catch { return $false }
}

function Test-ProjectListener($ProcessInfo, [int]$Port) {
  $line = $ProcessInfo.CommandLine
  if (-not $line -or $line -match 'JetBrains|IntelliJ|idea_rt|jdwp|javaagent') { return $false }

  # 仅识别已知的启动形式。拒绝复杂引号、参数文件、相对路径或把目标路径作为业务参数的进程。
  if ($line -notmatch '^\s*(?:"[^"]+"|[^\s"]+)(?:\s+(?:"[^"]*"|[^\s"]+))*\s*$') { return $false }
  $argv = @([regex]::Matches($line, '"([^"]*)"|[^\s"]+') | ForEach-Object { $_.Value.Trim('"') })
  if ($argv.Count -lt 2) { return $false }
  if ($Port -in $LegacyFrontendPorts) {
    return ($ProcessInfo.Name -eq 'node.exe' -and
      (Test-ProjectPath $argv[1] (Join-Path $Frontend 'node_modules\vite\bin\vite.js')))
  }
  if ($Port -ne $BackendPort -or $ProcessInfo.Name -notin 'java.exe','javaw.exe') { return $false }
  $classes = Join-Path $Backend 'target\classes'
  $hasClasses = $false
  for ($i = 1; $i -lt $argv.Count; $i++) {
    $arg = $argv[$i]
    if ($arg -ceq '-jar') {
      return ($i + 1 -lt $argv.Count -and (Test-ProjectPath $argv[$i + 1] $jar))
    }
    if ($arg -cin '-cp','-classpath','--class-path') {
      $i++
      if ($i -ge $argv.Count) { return $false }
      # spring-boot:run 的第一个类路径条目必须属于此工作树。
      $hasClasses = Test-ProjectPath ($argv[$i].Split(';')[0].TrimEnd('\','/')) $classes
      continue
    }
    if ($arg -cmatch '^-(D|X|ea$|enableassertions$)') { continue }
    return ($hasClasses -and $arg -ceq 'com.ihomy.IhomyApplication')
  }
  return $false
}

function Stop-ProjectListener([int]$Port, [switch]$Required) {
  $owners = @(Get-ListenerIds $Port)
  if (-not $owners.Count) { return }
  if ($owners.Count -ne 1 -or $owners[0] -le 0 -or $owners[0] -eq $PID) {
    if ($Required) { Die "端口 $Port 无法唯一确认属主，已中止" }
    Write-Warn "端口 $Port 无法唯一确认属主，跳过"
    return
  }

  $procId = [int]$owners[0]
  $process = $null
  try {
    # 先持有进程句柄，再查命令行并复核监听者，避免 PID 回收后停止另一个进程。
    $process = Get-Process -Id $procId -ErrorAction Stop
    $null = $process.Handle
    $info = Get-CimInstance Win32_Process -Filter "ProcessId=$procId" -ErrorAction Stop
    if (-not (Test-ProjectListener $info $Port)) { throw '归属不明确' }
    $now = @(Get-ListenerIds $Port)
    if ($now.Count -ne 1 -or $now[0] -ne $procId -or $process.HasExited) { throw '监听者已变化' }
    Stop-Process -InputObject $process -Force -ErrorAction Stop
    if (-not $process.WaitForExit(10000)) { throw '停止超时' }
    Write-Ok "已停止本项目进程 PID $procId（端口 $Port）"
  } catch {
    $msg = "端口 $Port 的 PID $procId 无法确认属于本项目或未能安全停止"
    if ($Required) { Die "$msg，已中止。请核对启动命令和端口归属" }
    Write-Warn "$msg，跳过"
  } finally {
    if ($process) { $process.Dispose() }
  }
}

function Assert-BackendPortFree {
  if (@(Get-ListenerIds $BackendPort).Count) { Die "端口 $BackendPort 仍有监听进程，已中止" }
}

$jar = Join-Path $Backend 'target\ihomy-backend.jar'
# 先检查目录和可复用的 jar，避免停服后才发现路径不安全或缺少产物。
& (Join-Path $PSScriptRoot 'clean-build-target.ps1') -CheckOnly
if ($LASTEXITCODE -ne 0) { Die '后端构建目录检查失败，旧服务未停止' }
if ($SkipBuild -and (-not (Test-Path -LiteralPath $jar -PathType Leaf) -or (Get-Item -LiteralPath $jar).Length -eq 0)) {
  Die "未找到后端 jar：$jar，旧服务未停止"
}
$javaExe = if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
  Join-Path $env:JAVA_HOME 'bin\java.exe'
} else { (Get-Command java -CommandType Application -ErrorAction Stop).Source }

Write-Step '停止旧服务'
Stop-ProjectListener $BackendPort -Required
Assert-BackendPortFree
foreach ($port in $LegacyFrontendPorts) { Stop-ProjectListener $port }

# ---------- 构建 ----------
if ($SkipBuild) {
  Write-Step '跳过构建(-SkipBuild)'
} else {
  if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = (Get-Item (Get-Command java).Source).Directory.Parent.FullName
    Write-Warn "JAVA_HOME 未设置，临时设为 $env:JAVA_HOME"
  }

  Write-Step '构建后端 (mvnw clean package)'
  # OneDrive 会给 target 盖 ReadOnly+ReparsePoint，mvn clean 的普通删除会失败
  # （踩坑速查 §1.14）；构建前先强制清产物，删不掉会改名兜底，避免整个重启卡在 clean
  & (Join-Path $PSScriptRoot 'clean-build-target.ps1') -Path (Join-Path $Backend 'target')
  if ($LASTEXITCODE -ne 0) { Die '清理 backend\target 失败，后端未启动（详见上方提示）' }
  # mvnw.cmd 在「当前目录」找 .mvn/wrapper（仓库根没有 .mvn，wrapper 在 backend 下），
  # 故必须切到 backend 再调，否则报「找不到 maven-wrapper.properties / 主类 MavenWrapperMain」
  Push-Location -LiteralPath $Backend
  try {
    & '.\mvnw.cmd' -B clean package -DskipTests
    if ($LASTEXITCODE -ne 0) { Die '后端构建失败，已中止(后端未启动)' }
  } finally { Pop-Location }
  Write-Ok '后端构建完成'

  Write-Step '构建前端 (npm run build)'
  if (-not (Test-Path (Join-Path $Frontend 'node_modules'))) {
    Write-Host '    首次运行，安装依赖...' -ForegroundColor Gray
    & npm install --prefix $Frontend --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { Die '前端依赖安装失败' }
  }
  # 产物 frontend\dist 由本机 nginx 直接托管，不起 vite dev/preview(少一个常驻窗口)
  & npm run build --prefix $Frontend
  if ($LASTEXITCODE -ne 0) { Die '前端构建失败，已中止(后端未启动)' }
  Write-Ok "前端构建完成，产物 $Frontend\dist"
}

# ---------- 启动后端 ----------
Write-Step '启动后端 (Spring Boot)'
if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) { Die "未找到后端 jar：$jar" }
Assert-BackendPortFree
$env:IHOMY_CONFIG_PATH = $ExternalConfig
$started = Start-Process -FilePath $javaExe -ArgumentList "-jar `"$jar`"" -WorkingDirectory $Backend -PassThru
Write-Ok "已启动 java -jar $($jar | Split-Path -Leaf)，端口 $BackendPort（独立窗口，日志同时落盘）"

# 只对刚启动的进程做冒烟，防止启动失败后误验另一个程序。
$ready = $false
for ($i = 0; $i -lt 90; $i++) {
  if ($started.HasExited) { Die "后端进程已退出，退出码 $($started.ExitCode)" }
  $listeners = @(Get-ListenerIds $BackendPort)
  if ($listeners.Count) {
    if ($listeners.Count -ne 1 -or $listeners[0] -ne $started.Id) { Die '后端端口已被其他进程占用' }
    $ready = $true
    break
  }
  Start-Sleep -Seconds 1
}
if (-not $ready) { Die "后端 $BackendPort 端口未就绪，请检查后端日志" }
Write-Ok "后端端口就绪，PID $($started.Id)"

# 按外挂配置实际连接的 MySQL / Redis 判定就绪，远端服务和本机容器走同一路径。
try {
  $health = Invoke-RestMethod -Uri "http://127.0.0.1:$BackendPort/api/public/health" -TimeoutSec 10
  if ($health.data.status -ne 'UP') { throw "状态 $($health.data.status)" }
  Write-Ok '后端健康检查通过，MySQL 和 Redis 均已就绪'
} catch {
  Die "后端进程已启动，但健康检查未通过：$($_.Exception.Message)。请核对外挂配置指向的 MySQL 和 Redis；使用本机容器时，请启动 Docker Desktop 并运行 .\scripts\start-db.ps1。依赖恢复后可用 -SkipBuild 重试。"
}

try {
  $smoke = Invoke-WebRequest -Uri "http://localhost:$BackendPort/api/auth/captcha" -UseBasicParsing -TimeoutSec 5
  Write-Ok "接口冒烟 GET /api/auth/captcha → HTTP $($smoke.StatusCode)"
} catch {
  Write-Warn "接口冒烟未通过：$($_.Exception.Message)（端口已监听，可能是验证码依赖的 Redis 未就绪）"
}

# ---------- 前端静态托管检查(nginx 由用户自行常驻，这里只核对是否在监听) ----------
Write-Step "检查前端静态托管 (nginx，端口 $WebPort)"
$webOwners = @(Get-ListenerIds $WebPort)
$webIsNginx = $webOwners.Count -eq 1 -and (Get-Process -Id $webOwners[0] -ErrorAction SilentlyContinue).ProcessName -eq 'nginx'
if ($webIsNginx) {
  Write-Ok "nginx (PID $($webOwners[0])) 在监听 $WebPort，托管 $Frontend\dist 并反代 /api/"
} else {
  Write-Warn "未能确认 nginx 正在监听 $WebPort，请核对本机静态托管与端口归属"
}

# ---------- 打开浏览器 ----------
if (-not $NoBrowser) {
  if ($webIsNginx) {
    Start-Process "http://localhost/"
    Write-Ok "已打开 http://localhost/"
  } else {
    Write-Warn 'nginx 未就绪，跳过打开浏览器'
  }
}

Write-Host "`n重启完成：页面 http://localhost/  (nginx 托管 dist)   后端接口 http://localhost:$BackendPort/api" -ForegroundColor Cyan
Write-Host '桌面上只保留后端窗口；前端已重新构建进 frontend\dist，浏览器 Ctrl+Shift+R 刷新即可生效。' -ForegroundColor Cyan
exit 0
