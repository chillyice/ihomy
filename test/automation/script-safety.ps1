<#
  在仓库根执行 powershell -NoProfile -File test/automation/script-safety.ps1。
  只运行临时工作树的清理器，使用进程替身，SSH/SCP、构建和 HTTP 均拦截。
#>
$ErrorActionPreference = 'Stop'
$rootDir = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$source = Join-Path $rootDir 'scripts'
$base = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$leaf = "ihomy-check-$([guid]::NewGuid().ToString('N'))"
$scratch = Join-Path $base $leaf
$null = New-Item -ItemType Directory -Path $scratch
$repo = Join-Path $scratch 'test repo'
$bin = Join-Path $repo 'scripts'
$backend = Join-Path $repo 'backend'
$frontend = Join-Path $repo 'frontend'
$target = Join-Path $backend 'target'
$jar = Join-Path $target 'ihomy-backend.jar'
$clean = Join-Path $bin 'clean-build-target.ps1'
$outside = Join-Path $scratch 'outside'
$sentinel = Join-Path $outside 'keep.txt'
$script:count = 0

function Assert-Case($Condition, [string]$Label) {
  if (-not $Condition) { throw "FAIL $Label" }
  $script:count++
}

function New-SampleFile($Name, $Text = 'data') {
  $null = [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($Name))
  [IO.File]::WriteAllBytes($Name, [Text.Encoding]::UTF8.GetBytes($Text))
}

function Test-Cleaner {
  New-SampleFile $sentinel
  New-SampleFile $jar
  $marker = Join-Path $target 'classes\readonly.txt'
  New-SampleFile $marker
  (Get-Item -LiteralPath $marker).IsReadOnly = $true
  & $clean -Path $outside *> $null
  Assert-Case ($LASTEXITCODE -ne 0 -and (Test-Path -LiteralPath $sentinel)) 'non-target'
  & $clean -Path (Join-Path $backend 'other') *> $null
  Assert-Case ($LASTEXITCODE -ne 0) 'absent foreign directory'
  & $clean -Path (Join-Path $target '..\target') *> $null
  Assert-Case ($LASTEXITCODE -ne 0) 'parent traversal'
  & $clean -CheckOnly *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and (Get-Item -LiteralPath $marker).IsReadOnly) 'preflight'
  $link = Join-Path $target 'linked'
  $null = New-Item -ItemType Junction -Path $link -Target $outside
  try {
    & $clean -Retries 1 *> $null
    Assert-Case ($LASTEXITCODE -ne 0 -and (Test-Path -LiteralPath $sentinel) -and
      (Get-Item -LiteralPath $marker).IsReadOnly) 'nested junction rejected before first mutation'
  } finally { [IO.Directory]::Delete($link) }
  $null = New-Item -ItemType HardLink -Path $link -Target $sentinel
  try {
    & $clean -Retries 1 *> $null
    Assert-Case ($LASTEXITCODE -ne 0 -and (Test-Path -LiteralPath $jar)) 'hard link'
  } finally { [IO.File]::Delete($link) }
  & $clean -Path $target -Retries 1 *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and -not (Test-Path -LiteralPath $target)) 'read-only files and paths with spaces'
  & $clean *> $null
  Assert-Case ($LASTEXITCODE -eq 0) 'missing target'
  $null = New-Item -ItemType Junction -Path $target -Target $outside
  try {
    & $clean -Retries 1 *> $null
    Assert-Case ($LASTEXITCODE -ne 0 -and (Test-Path -LiteralPath $sentinel)) 'target junction'
  } finally { [IO.Directory]::Delete($target) }
  [IO.Directory]::Delete($backend)
  $null = New-Item -ItemType Junction -Path $backend -Target $outside
  try {
    & $clean -Retries 1 *> $null
    Assert-Case ($LASTEXITCODE -ne 0 -and (Test-Path -LiteralPath $sentinel)) 'parent junction'
  } finally { [IO.Directory]::Delete($backend) }
  New-SampleFile $jar
  $lock = [IO.File]::Open($jar, 'Open', 'Read', 'None')
  try {
    & $clean -Retries 1 *> $null
    $code = $LASTEXITCODE
    $stale = @(Get-ChildItem -LiteralPath $backend -Directory -Filter 'target.stale-*')
    if ($code -eq 0) {
      Assert-Case ($stale.Count -eq 1 -and (Test-Path -LiteralPath (Join-Path $stale[0].FullName 'ihomy-backend.jar'))) 'locked jar retained on rename'
    } else {
      Assert-Case ((Test-Path -LiteralPath $jar) -and !$stale.Count) 'locked jar retained on failure'
    }
  } finally { $lock.Dispose() }
  New-SampleFile $jar
}

function Test-StopRules {
  # 仅载入被测函数，永远不运行 restart-all 的入口。
  $ast = [Management.Automation.Language.Parser]::ParseFile((Join-Path $source 'restart-all.ps1'), [ref]$null, [ref]$null)
  foreach ($fn in $ast.FindAll({param($n) $n -is [Management.Automation.Language.FunctionDefinitionAst]}, $false)) {
    if ($fn.Name -in 'Test-ProjectPath','Test-ProjectListener','Stop-ProjectListener','Get-ListenerIds') {
      . ([scriptblock]::Create($fn.Extent.Text))
    }
  }
  $BackendPort = 8080
  $LegacyFrontendPorts = @(5173,4173)
  $myJava = "java -jar `"$jar`""
  $myVite = "node `"$frontend\node_modules\.bin\..\vite\bin\vite.js`" preview"
  $cases = @(
    @('java.exe', $myJava, 8080, $true),
    @('javaw.exe', "javaw -XX:TieredStopAtLevel=1 -cp `"$target\classes;C:\lib.jar`" com.ihomy.IhomyApplication", 8080, $true),
    @('java.exe', "java -jar C:\other\ihomy-backend.jar", 8080, $false),
    @('java.exe', 'java -jar target\ihomy-backend.jar', 8080, $false),
    @('java.exe', "java OtherApp -jar `"$jar`"", 8080, $false),
    @('java.exe', "java -Didea=JetBrains -jar `"$jar`"", 8080, $false),
    @('java.exe', "java -cp `"$target\classes`" other.Main", 8080, $false),
    @('java.exe', '', 8080, $false),
    @('node.exe', $myVite, 4173, $true),
    @('node.exe', 'node C:\other\node_modules\vite\bin\vite.js', 5173, $false),
    @('node.exe', "node build.js `"$frontend\node_modules\vite\bin\vite.js`"", 5173, $false),
    @('powershell.exe', $myVite, 5173, $false),
    @('java.exe', $myJava, 8888, $false)
  )
  foreach ($case in $cases) {
    $record = @{Name=$case[0]; CommandLine=$case[1]}
    Assert-Case ((Test-ProjectListener $record $case[2]) -eq $case[3]) "identity $($case[1])"
  }

  $mock = @{stops=0; ids=@(2147483000); line=$myJava}
  function Die($Message) { throw 'blocked' }
  function Write-Ok($Message) {}
  function Write-Warn($Message) {}
  function Get-NetTCPConnection {
    foreach ($id in $mock.ids) { [pscustomobject]@{LocalPort=8080; OwningProcess=$id} }
    if ($mock.change) { $mock.ids = @(2147483001) }
  }
  function Get-Process {
    $p = [pscustomobject]@{ Handle=123; HasExited=$false }
    $p | Add-Member ScriptMethod WaitForExit { $true }
    $p | Add-Member ScriptMethod Dispose {}
    return $p
  }
  function Get-CimInstance { return @{Name='java.exe'; CommandLine=$mock.line} }
  function Stop-Process { $mock.stops++ }
  Stop-ProjectListener 8080 -Required
  Assert-Case ($mock.stops -eq 1) 'only one stop'
  $mock.change = $true
  $blocked = $false
  try { Stop-ProjectListener 8080 -Required } catch { $blocked = $_.Exception.Message -eq 'blocked' }
  Assert-Case ($blocked -and $mock.stops -eq 1) 'listener changed'
  $mock.change = $false
  $mock.line = 'java -jar C:\another.jar'
  $blocked = $false
  try { Stop-ProjectListener 8080 -Required } catch { $blocked = $_.Exception.Message -eq 'blocked' }
  Assert-Case ($blocked -and $mock.stops -eq 1) 'unknown backend'
  $mock.ids = @(2147483000,2147483001)
  $blocked = $false
  try { Stop-ProjectListener 8080 -Required } catch { $blocked = $_.Exception.Message -eq 'blocked' }
  Assert-Case ($blocked -and $mock.stops -eq 1) 'multiple owners'
}

function Test-Deployment {
  $deploy = Join-Path $bin 'deploy.ps1'
  $trace = @{uploads=@(); remote=@(); requests=0; mode='ok'}
  function scp { $trace.uploads += $args[-1]; $global:LASTEXITCODE = 0 }
  function ssh {
    $global:LASTEXITCODE = 0
    if ($args[-1] -notmatch "echo '([^']+)' \| base64") { return 'ok' }
    $sh = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($Matches[1]))
    $trace.remote += $sh
    if ($sh -match 'echo MIGRATED') {
      if ($trace.mode -eq 'mysql') { $global:LASTEXITCODE = 2; return }
      if ($trace.mode -eq 'sql') { return @('ERROR 123','MIGRATED') }
      return 'MIGRATED'
    }
    if ($sh -match 'echo ACTIVE') {
      if ($trace.mode -eq 'restart') { $global:LASTEXITCODE = 1; return 'ROLLBACK_OK' }
      return 'ACTIVE'
    }
    if ($sh -match 'echo CLEANED') { return 'CLEANED' }
    if ($sh -match 'nginx -t' -and $trace.mode -eq 'nginx') { $global:LASTEXITCODE = 1; return }
    return 'DONE'
  }
  function Start-Sleep {}
  function Invoke-WebRequest {
    $trace.requests++
    if ($trace.mode -eq 'health') { return @{StatusCode=200; Content='{"data":{"status":"DEGRADED"}}'} }
    return @{StatusCode=200; Content='{"data":{"status":"UP"}}'}
  }
  New-SampleFile (Join-Path $repo 'VERSION') 'V1.1'
  New-SampleFile (Join-Path $backend 'src\main\resources\migrations.sql') 'SELECT 1;'
  New-SampleFile (Join-Path $frontend 'dist\index.html')
  $opts = @{SkipBuild=$true; Server='offline.invalid'}
  & $deploy @opts -FrontendOnly -BackendOnly *> $null
  Assert-Case ($LASTEXITCODE -ne 0 -and !$trace.uploads.Count) 'conflicting flags'
  $blocked = $false
  try { & $deploy @opts -RemoteRoot '/opt/../tmp' *> $null } catch { $blocked = $true }
  Assert-Case ($blocked -and !$trace.uploads.Count) 'remote path'
  & $deploy @opts -FrontendOnly *> $null
  Assert-Case ($LASTEXITCODE -ne 0 -and !$trace.uploads.Count) 'incomplete web build'
  New-SampleFile (Join-Path $frontend 'dist\sw.js')
  foreach ($mode in 'mysql','sql','restart','nginx','health','ok') {
    $trace.mode = $mode
    $trace.remote = @()
    $trace.uploads = @()
    $trace.requests = 0
    & $deploy @opts *> $null
    $status = $LASTEXITCODE
    Assert-Case (-not (Get-ChildItem -LiteralPath $scratch -Filter '*.tar.gz')) "temporary archive removed after $mode"
    $scripts = $trace.remote -join "`n"
    if ($mode -eq 'ok') {
      Assert-Case ($status -eq 0 -and $scripts -match 'echo CLEANED' -and $trace.requests -eq 1) 'healthy deployment'
      Assert-Case ($scripts -match 'nginx -t\n' -and $scripts -match 'trap restore_frontend EXIT') 'nginx validation and rollback'
      Assert-Case ($scripts -match 'trap restore_backend EXIT' -and $scripts -match 'VERSION.bak-') 'backend paired with VERSION'
    } else {
      Assert-Case ($status -ne 0 -and $scripts -notmatch 'echo CLEANED') "no cleanup after $mode"
      if ($mode -in 'mysql','sql') { Assert-Case ($trace.uploads.Count -eq 1) "migration stops $mode" }
      if ($mode -eq 'restart') { Assert-Case ($scripts -notmatch 'nginx -t') 'stop before frontend' }
      if ($mode -eq 'health') { Assert-Case ($trace.requests -eq 12) 'bounded health checks' }
    }
  }
  $trace.remote = @()
  & $deploy @opts -FrontendOnly *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and ($trace.remote -join '') -notmatch 'MIGRATED|backend/target|VERSION') 'web scope'
  $trace.remote = @()
  & $deploy @opts -BackendOnly *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and ($trace.remote -join '') -notmatch '/frontend|nginx') 'backend scope'
}

function Test-Android {
  # 在临时副本中替换 SDK 可执行文件入口，其余验签和控制流保持原样。
  $release = Join-Path $bin 'release-app.ps1'
  $text = [IO.File]::ReadAllText((Join-Path $source 'release-app.ps1'))
  $text = $text.Replace('& $aapt dump','Get-SampleMetadata dump').Replace('& $apksigner verify','Get-SampleCert verify')
  [IO.File]::WriteAllBytes($release, [Text.Encoding]::UTF8.GetPreamble() + [Text.Encoding]::UTF8.GetBytes($text))
  $trace = @{uploads=0; builds=0; reads=0; connections=0; mode='delay'; assetUploads=0; assetChecks=0}
  # 这里使用 4 字节虚拟 APK。真实归档及清单校验由 scripts/test-game-assets-release.ps1 覆盖。
  New-SampleFile (Join-Path $bin 'release-game-assets.ps1') @'
param($ArchivePath, [switch]$VerifyOnly, $RemoteHost, $RemoteUser, $SshPort, $UploadDir, $SiteUrl)
if ($VerifyOnly) { $trace.assetChecks++ }
else {
  if ($trace.uploads) { throw 'APK uploaded before game assets' }
  $trace.assetUploads++
}
'@
  function Get-SampleMetadata { $global:LASTEXITCODE = 0; "versionName='V1.1'" }
  function Get-SampleCert {
    $global:LASTEXITCODE = [int]($trace.mode -eq 'sign')
    "SHA-256 digest: $ExpectedCertSha256"
  }
  function Start-Sleep {}
  function scp { $trace.uploads++; $global:LASTEXITCODE = 0 }
  function ssh { $trace.connections++; $global:LASTEXITCODE = 0 }
  function npm {
    $trace.builds++
    $global:LASTEXITCODE = [int]($args -contains 'app:sync')
  }
  function curl.exe {
    $global:LASTEXITCODE = 0
    if ($args[-1] -like '*/latest') {
      $trace.reads++
      if ($trace.mode -eq 'timeout' -or $trace.reads -eq 1) { return '{"data":{"version":"V1.0"}}' }
      return '{"data":{"version":"V1.1","url":"/files/app/ihomy-V1.1.apk"}}'
    }
    if ($trace.mode -eq 'length') { return "HTTP/2 200`nContent-Length: 40" }
    return "HTTP/2 200`nContent-Length: 4"
  }
  New-SampleFile (Join-Path $frontend 'android\app\build\outputs\apk\release\app-release.apk')
  New-SampleFile (Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools\34.0.0\dummy')
  $opts = @{RemoteHost='offline.invalid'; SiteUrl='https://offline.invalid'}
  & $release @opts -SkipBuild -SkipWebRestore *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and $trace.reads -eq 2 -and $trace.uploads -eq 1) 'cache delay without re-upload'
  $trace.connections = 0
  & $release @opts -VerifyOnly *> $null
  Assert-Case ($LASTEXITCODE -eq 0 -and !$trace.connections -and !$trace.builds -and $trace.uploads -eq 1) 'read-only verification'
  Assert-Case ($trace.assetUploads -eq 1 -and $trace.assetChecks -eq 1) 'game assets publish and read-only modes'
  $trace.mode = 'length'
  & $release @opts -VerifyOnly *> $null
  Assert-Case ($LASTEXITCODE -ne 0) 'exact content length'
  $trace.mode = 'timeout'
  $trace.reads = 0
  & $release @opts -VerifyOnly *> $null
  Assert-Case ($LASTEXITCODE -ne 0 -and $trace.reads -eq 13 -and $trace.uploads -eq 1) 'bounded cache wait'
  $trace.mode = 'sign'
  & $release @opts -SkipBuild -SkipWebRestore *> $null
  Assert-Case ($LASTEXITCODE -ne 0 -and $trace.uploads -eq 1) 'nonzero verification'
  $blocked = $false
  try { & $release @opts *> $null } catch { $blocked = $_.Exception.Message -like '*app:sync*' }
  Assert-Case ($blocked -and $trace.builds -eq 2 -and $trace.uploads -eq 1) 'restore web build on sync failure'
}

$oldTemp = $env:TEMP
$oldLocal = $env:LOCALAPPDATA
try {
  $env:TEMP = $scratch
  $env:LOCALAPPDATA = $scratch
  $null = [IO.Directory]::CreateDirectory($bin)
  foreach ($name in 'deploy.ps1','clean-build-target.ps1') {
    Copy-Item -LiteralPath (Join-Path $source $name) -Destination $bin
  }
  Test-Cleaner
  Test-StopRules
  Test-Deployment
  Test-Android
  Write-Host "PASS $script:count checks (PowerShell $($PSVersionTable.PSVersion))"
} finally {
  $env:TEMP = $oldTemp
  $env:LOCALAPPDATA = $oldLocal
  $resolved = (Resolve-Path -LiteralPath $scratch).ProviderPath
  if ($resolved -ne (Join-Path $base $leaf) -or ((Get-Item -LiteralPath $resolved).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'Unsafe test directory'
  }
  Remove-Item -LiteralPath $resolved -Recurse -Force
}
