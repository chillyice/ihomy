# Windows helper for the local AVD. Never wipes data, kills other instances or changes system audio.
[CmdletBinding()]
param(
    [ValidatePattern('^[a-zA-Z0-9._-]+$')][string]$AvdName = 'ihomy34',
    [ValidateRange(5554, 5682)][int]$Port = 5554,
    [ValidateRange(120, 7200)][int]$TimeoutSeconds = 1200,
    [ValidateRange(0, 32768)][int]$MinimumFreeMB = 5120,
    [ValidateRange(1, 8)][int]$Cores = 4,
    [ValidateRange(2048, 8192)][int]$MemoryMB = 2560,
    [switch]$Headless,
    [switch]$FavorBoot,
    [switch]$RecoverSystemDialog,
    [switch]$SkipLoadCheck
)

$ErrorActionPreference = 'Stop'
if ($Port % 2 -ne 0) { throw 'Android emulator port must be even' }
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$emulator = Join-Path $sdk 'emulator\emulator.exe'
$serial = "emulator-$Port"
foreach ($path in @($adb, $emulator)) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing $path" }
}
$python = (Get-Command python -CommandType Application | Select-Object -First 1).Source
if (-not $python) { throw 'Python 3 required' }
$check = Join-Path $PSScriptRoot '..\test\ui-automation\emulator_ready.py'

function Test-AndroidHostReady([int]$FreeThreshold) {
    $free = [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
    $load = (Get-CimInstance Win32_PerfFormattedData_PerfOS_Processor -Filter "Name='_Total'").PercentProcessorTime
    # Active wrapper and CLI processes, never idle compiler daemons.
    $build = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='node.exe'" |
        Where-Object { $_.CommandLine -match 'GradleWrapperMain|gradle-wrapper\.jar|org\.gradle\.launcher\.GradleMain|org\.codehaus\.plexus\.classworlds\.launcher\.Launcher|vite(?:\.js)?["'']?\s+build' } |
        Select-Object -First 1
    $paging = (Get-CimInstance Win32_PerfFormattedData_PerfOS_Memory).PageReadsPersec
    Write-Host "Free memory $free MiB, CPU $load%, page reads/s $paging, foreground build $([bool]$build)"
    # CPU can stay at 100% due to background renderers. Only tolerate it with ample RAM and low paging.
    # With a full extra GiB free, moderate background file reads need not block an
    # explicitly prioritized boot. Do not waive the build check or the steady interval.
    $canBoot = $load -lt 90 -or ($free -ge ($FreeThreshold + 768) -and $paging -lt 100)
    if ($FavorBoot -and $free -ge ($FreeThreshold + 1024) -and $paging -lt 360) { $canBoot = $true }
    return (-not $build -and $free -ge $FreeThreshold -and $paging -lt 500 -and $canBoot)
}

function Wait-AndroidHostReady([int]$FreeThreshold) {
    $stable = 0
    while ($stable -lt 3) {
        if (((Get-Date) - $started).TotalSeconds -ge $TimeoutSeconds) {
            throw 'Waiting for the foreground build to finish or for CPU and memory to become available'
        }
        if (Test-AndroidHostReady $FreeThreshold) { $stable++ } else { $stable = 0 }
        if ($stable -lt 3) { Start-Sleep -Seconds 5 }
    }
}

function Test-ExistingAndroidEmulator {
    $devices = @(& $adb devices)
    if ($LASTEXITCODE -ne 0) { throw 'Could not list Android devices' }
    if ($devices -match "^$serial\s") {
        $current = @(& $adb -s $serial emu avd name)
        if ($LASTEXITCODE -ne 0 -or $current -notcontains $AvdName) { throw "Device $serial is busy with another AVD" }
        return $true
    }
    return $false
}

$started = Get-Date
$launcher = $null
if (-not (Test-ExistingAndroidEmulator)) {
    if (@(& $emulator -list-avds) -notcontains $AvdName) { throw "Unknown AVD $AvdName" }
    if (-not $SkipLoadCheck) {
        # The local 1080x2340 API 34 profile reserves 2560 MiB even with -memory 2048.
        # Its host renderer and VM use another ~768 MiB. Keep 2048 MiB for Windows.
        $vmBudget = $MemoryMB
        if ($AvdName -eq 'ihomy34') { $vmBudget = [Math]::Max(2560, $MemoryMB) + 768 }
        $threshold = [Math]::Max($MinimumFreeMB, $vmBudget + 2048)
        Write-Host "Boot requires $threshold MiB available (VM budget $vmBudget MiB)."
        Wait-AndroidHostReady $threshold
    }
    if (-not (Test-ExistingAndroidEmulator)) {
        # API 34 Google services start together. Keep the Pixel profile's four vCPUs:
        # two cores can starve SystemUI before any activity of the application is running.
        $launch = @('-avd', $AvdName, '-port', "$Port", '-no-snapshot', '-no-boot-anim',
                    '-accel', 'on', '-gpu', 'host', '-cores', "$Cores", '-memory', "$MemoryMB",
                    '-netspeed', 'full', '-netdelay', 'none')
        if ($Headless) {
            $launch += @('-no-window', '-no-audio')
            $launcher = Start-Process -FilePath $emulator -ArgumentList $launch -WindowStyle Hidden -PassThru
        } else {
            # Launched explicitly as an interactive device.
            $launcher = Start-Process -FilePath $emulator -ArgumentList $launch -PassThru
        }
    }
}
# A compiler may start after the first gate. Require stable memory and a responsive
# guest throughout the final interval, and reject another AVD taking the same port.
$remaining = $TimeoutSeconds - [int]((Get-Date) - $started).TotalSeconds
if ($remaining -le 65) { throw 'Not enough time left to confirm emulator stability' }
$checkArgs = @('-X', 'utf8', '-B', $check, '--adb', $adb, '--serial', $serial, '--timeout', "$remaining")
$checkArgs += @('--avd-name', $AvdName)
if (-not $SkipLoadCheck) {
    $checkArgs += @('--min-host-mib', '2048')
    if ($launcher) { $checkArgs += '--check-guest-load' }
}
if ($RecoverSystemDialog) { $checkArgs += '--recover-system' }
$boosted = $null
try {
    if ($FavorBoot -and $launcher) {
        # Only the newly launched QEMU child, never a reused serial or unrelated VM.
        $until = (Get-Date).AddSeconds(26)
        while ((Get-Date) -lt $until) {
            $child = Get-CimInstance Win32_Process -Filter "ParentProcessId = $($launcher.Id)" |
                Where-Object {
                    $_.Name -match '^qemu-system-x86_64(-headless)?\.exe$' -and
                    $_.CreationDate -ge $started -and
                    $_.CommandLine -match "(?:^|\s)-avd\s+""?$([regex]::Escape($AvdName))""?(?:\s|$)" -and
                    $_.CommandLine -match "(?:^|\s)-port\s+$Port(?:\s|$)"
                } | Select-Object -First 1
            if ($child) {
                $candidate = Get-Process -Id $child.ProcessId -ErrorAction SilentlyContinue
                if ($candidate -and $candidate.PriorityClass -eq 'Normal') {
                    $candidate.PriorityClass = 'AboveNormal'
                    $boosted = $candidate
                    Write-Host "Temporarily prioritizing startup of $serial (PID $($boosted.Id))"
                }
                break
            }
            Start-Sleep -Milliseconds 500
        }
    }
    & $python @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Emulator readiness check failed' }
} finally {
    if ($boosted -and -not $boosted.HasExited) {
        $boosted.Refresh()
        if ($boosted.PriorityClass -eq 'AboveNormal') { $boosted.PriorityClass = 'Normal' }
        Write-Host "Startup priority restored for $serial"
    }
}
$current = @(& $adb -s $serial emu avd name)
if ($LASTEXITCODE -ne 0 -or $current -notcontains $AvdName) { throw 'The target emulator changed during startup' }
Write-Host "$AvdName is ready on $serial"
