param([switch]$Test, [switch]$Install)
$ErrorActionPreference = 'Stop'
$fx = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
$compiler = Get-ChildItem -LiteralPath "$env:ProgramFiles\dotnet\sdk" -Filter csc.dll -File -Recurse |
    Where-Object { $_.FullName -like '*\Roslyn\bincore\csc.dll' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (!$compiler) { throw 'Install a .NET SDK with Roslyn.' }
$bin = Join-Path $PSScriptRoot 'bin'
[void][IO.Directory]::CreateDirectory($bin)
$ver = [IO.File]::ReadAllText("$PSScriptRoot\..\VERSION").Trim()
if ($ver -cnotmatch '^V([0-9]+\.[0-9]+)$') { throw 'Invalid VERSION' }
[IO.File]::WriteAllLines("$bin\Version.cs", @(
    'using System.Reflection;'
    '[assembly: AssemblyTitle("ihomy iOS Signer")]'
    ('[assembly: AssemblyVersion("{0}.0.0")]' -f $Matches[1])
    ('[assembly: AssemblyInformationalVersion("{0}")]' -f $ver)
), [Text.Encoding]::ASCII)
$png = [IO.File]::ReadAllBytes("$PSScriptRoot\..\frontend\public\app-icons\window-dark\icon-192.png")
[byte[]]$hdr = 0,0,1,0,1,0,192,192,0,0,1,0,32,0
$hdr += [BitConverter]::GetBytes($png.Length)
$hdr += [BitConverter]::GetBytes(22)
[IO.File]::WriteAllBytes("$bin\ihomy.ico", $hdr + $png)
$options = @('/nologo','/noconfig','/nostdlib+','/codepage:65001','/utf8output','/langversion:7.3','/optimize+','/platform:x64',"/win32icon:$bin\ihomy.ico","/resource:$bin\ihomy.ico,ihomy.ico","/resource:$PSScriptRoot\Theme.xaml,Theme.xaml")
foreach ($name in 'mscorlib','System','System.Core','System.Xml','System.Xml.Linq','System.Security','System.Runtime.Serialization','System.Xaml','System.Drawing','System.Windows.Forms','System.IO.Compression','System.IO.Compression.FileSystem','System.Net.Http','System.Web.Extensions','System.Management') {
    $options += "/reference:$fx\$name.dll"
}
foreach ($name in 'WindowsBase','PresentationCore','PresentationFramework') { $options += "/reference:$fx\WPF\$name.dll" }
$sources = @("$bin\Version.cs") + (Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.cs' -File).FullName
$app = Join-Path $bin 'ihomy-ios-signer.exe'
& dotnet.exe $compiler.FullName @options '/target:winexe' "/out:$app" @sources
if ($LASTEXITCODE) { throw 'Build failed' }
if ($Test) {
    $suite = Join-Path $bin 'SignerTests.exe'
    $cases = (Get-ChildItem -LiteralPath "$PSScriptRoot\tests" -Filter '*.cs' -File).FullName
    & dotnet.exe $compiler.FullName @options '/target:exe' '/main:IhomySigner.Tests' "/out:$suite" @sources @cases
    if ($LASTEXITCODE) { throw 'Test build failed' }
    & $suite
    if ($LASTEXITCODE) { throw 'Tests failed' }
}
if ($Install) {
    $dest = Join-Path $env:LOCALAPPDATA 'Programs\ihomy-ios-signer'
    $kit = Join-Path $env:USERPROFILE 'Downloads\ihomy-iOS'
    $assets = @{
        'xtool-1.25.0\xtool.AppImage' = '285a85fc34e6a94ede307269fb646e93cf288e9cf1c02a6bc4780b75e2bbb47d'
        'xtool-1.25.0\libcom-err2.deb' = 'bd43e020b8fed399db3eebf098111f10fba4c436fff99ccad72cc7e27c9764ec'
        'xtool-1.25.0\zip.deb' = '35b7ee1f2afbced2c356d5f7486ff5a05a961628fe7c7f08c582b6b2843e6489'
        'xtool-1.25.0\unzip.deb' = 'fc11f8736bdec6fc46a6864f75bce0c8206a790df37dbcab5ddb25b1bf0f58f0'
    }
    if (Test-Path -LiteralPath "$kit\check-ihomy-healthkit.py") {
        $assets['check-ihomy-healthkit.py'] = 'D5109222E5CDFFB8E07786F8DD280F0E7F42561CABCE44306C8BD4FD7D7C498A'
    }
    foreach ($asset in $assets.Keys) {
        if ((Get-FileHash -LiteralPath (Join-Path $kit $asset)).Hash -ne $assets[$asset]) { throw "Invalid dependency $asset" }
    }
    [void][IO.Directory]::CreateDirectory((Join-Path $dest 'xtool-1.25.0'))
    foreach ($asset in $assets.Keys) {
        Copy-Item -LiteralPath (Join-Path $kit $asset) -Destination (Join-Path $dest $asset) -Force
    }
    Copy-Item -LiteralPath $app -Destination $dest -Force
    $shell = New-Object -ComObject WScript.Shell
    foreach ($place in 'Desktop','Programs') {
        $shortcut = $shell.CreateShortcut((Join-Path ([Environment]::GetFolderPath($place)) 'ihomy iOS 签名管理器.lnk'))
        $shortcut.TargetPath = Join-Path $dest 'ihomy-ios-signer.exe'
        $shortcut.WorkingDirectory = $dest
        $shortcut.Save()
    }
    Write-Output $dest
}
Write-Output "$app ($ver)"
