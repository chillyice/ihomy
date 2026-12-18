param([switch]$Test)

$ErrorActionPreference = 'Stop'
$framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
if (-not (Test-Path -LiteralPath "$framework\csc.exe")) {
    $framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319'
}

$version = [IO.File]::ReadAllText("$PSScriptRoot\..\VERSION", [Text.Encoding]::UTF8).Trim()
if ($version -cnotmatch '^V([0-9]+\.[0-9]+)$') { throw "Invalid VERSION: $version" }
$bin = Join-Path $PSScriptRoot 'bin'
[void][IO.Directory]::CreateDirectory($bin)
[IO.File]::WriteAllLines("$bin\Version.cs", @(
    'using System.Reflection;'
    '[assembly: AssemblyTitle("ihomy Desktop Pet")]'
    ('[assembly: AssemblyVersion("{0}.0.0")]' -f $Matches[1])
    ('[assembly: AssemblyInformationalVersion("{0}")]' -f $version)
), [Text.Encoding]::ASCII)

# A one-image ICO can embed the site's 192x192 RGBA PNG verbatim.
$png = [IO.File]::ReadAllBytes("$PSScriptRoot\..\frontend\public\app-icons\window-dark\icon-192.png")
[byte[]]$header = 0,0, 1,0, 1,0, 192,192, 0,0, 1,0, 32,0
$header += [BitConverter]::GetBytes($png.Length)
$header += [BitConverter]::GetBytes(22) # image offset = 6-byte header + 16-byte directory entry
[IO.File]::WriteAllBytes("$bin\ihomy.ico", $header + $png)

$lib = Join-Path $PSScriptRoot 'lib'
foreach ($name in 'Microsoft.Web.WebView2.Core.dll', 'Microsoft.Web.WebView2.Wpf.dll', 'WebView2Loader.dll') {
    $source = Join-Path $lib $name
    $target = Join-Path $bin $name
    $same = (Test-Path -LiteralPath $target) -and
        ((Get-FileHash -LiteralPath $source).Hash -eq (Get-FileHash -LiteralPath $target).Hash)
    if (-not $same) { Copy-Item -LiteralPath $source -Destination $target -Force }
}

$options = @('/nologo', '/noconfig', '/codepage:65001', '/utf8output', '/langversion:5', '/optimize+', "/win32icon:$bin\ihomy.ico")
foreach ($name in 'System', 'System.Core', 'System.Xml', 'System.Runtime.Serialization',
                   'System.Xaml', 'System.Drawing', 'System.Windows.Forms') {
    $options += "/reference:$framework\$name.dll"
}
foreach ($name in 'WindowsBase', 'PresentationCore', 'PresentationFramework') {
    $options += "/reference:$framework\WPF\$name.dll"
}
foreach ($name in 'Microsoft.Web.WebView2.Core', 'Microsoft.Web.WebView2.Wpf') {
    $options += "/reference:$lib\$name.dll"
}
foreach ($xaml in Get-ChildItem -LiteralPath $PSScriptRoot -File -Filter '*.xaml') {
    $options += "/resource:$($xaml.FullName),$($xaml.Name)"
}
$options += "/resource:$PSScriptRoot\tray.ico,tray.ico"
$options += "/resource:$PSScriptRoot\tray-cat.ico,tray-cat.ico"

$sources = @("$bin\Version.cs")
$sources += (Get-ChildItem -LiteralPath $PSScriptRoot -File -Filter '*.cs').FullName
if ($Test) {
    $output = "$bin\ihomy-pet-tests.exe"
    $options += '/target:exe', '/main:Ihomy.DesktopPet.Tests'
    $sources += (Get-ChildItem -LiteralPath "$PSScriptRoot\tests" -File -Filter '*.cs').FullName
} else {
    $output = "$bin\ihomy-pet.exe"
    $options += '/target:winexe', '/main:Ihomy.DesktopPet.Program'
}
& "$framework\csc.exe" @options "/out:$output" @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "Built $version $output"
if ($Test) {
    & $output
    exit $LASTEXITCODE
}
