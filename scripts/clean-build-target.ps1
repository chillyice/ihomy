<#
.SYNOPSIS
  清理本工作树的 backend\target，供 start-all、restart-all、deploy 和咔哒快捷键调用。
.DESCRIPTION
  全树预检后逐项清只读、删除。允许 OneDrive 云文件，拒绝链接和未知重解析点。
  普通占用重试后仅尝试在 backend 内改名，不停止进程。
.PARAMETER Path
  兼容原调用，只接受本仓库的 backend\target。
.PARAMETER CheckOnly
  只检查目录边界及链接，不修改属性或目录。
#>
[CmdletBinding()]
param(
  [string]$Path,
  [ValidateRange(1, 20)][int]$Retries = 5,
  [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Backend = Join-Path $Root 'backend'
$Target = Join-Path $Backend 'target'

# PS 5.1 的 LinkType 为空时无法区分云占位符和未知链接。只读元数据，打开链接本身。
if (-not ('Ihomy.BuildEntry' -as [type])) {
  Add-Type -TypeDefinition @'
using System;
using System.IO;
using System.ComponentModel;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace Ihomy {
  public static class BuildEntry {
    [StructLayout(LayoutKind.Sequential)]
    struct AttributeTag { public FileAttributes Attributes; public uint Tag; }
    [StructLayout(LayoutKind.Explicit, Size=52)]
    struct FileInfo { [FieldOffset(40)] public uint NumberOfLinks; }

    [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern SafeFileHandle CreateFile(string path, uint access, FileShare share,
      IntPtr security, FileMode mode, uint flags, IntPtr template);
    [DllImport("kernel32.dll", SetLastError=true)]
    static extern bool GetFileInformationByHandleEx(SafeFileHandle h, int kind, out AttributeTag info, int size);
    [DllImport("kernel32.dll", SetLastError=true)]
    static extern bool GetFileInformationByHandle(SafeFileHandle h, out FileInfo info);

    public static FileAttributes Check(string path) {
      // FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OPEN_REPARSE_POINT
      using (var h = CreateFile(path, 0, FileShare.ReadWrite | FileShare.Delete,
                               IntPtr.Zero, FileMode.Open, 0x02200000, IntPtr.Zero)) {
        if (h.IsInvalid) throw new Win32Exception(Marshal.GetLastWin32Error(), path);
        AttributeTag a;
        if (!GetFileInformationByHandleEx(h, 9, out a, Marshal.SizeOf(typeof(AttributeTag))))
          throw new Win32Exception(Marshal.GetLastWin32Error(), path);
        // IO_REPARSE_TAG_CLOUD 和 CLOUD_1 ... CLOUD_F 都不重定向路径。
        if ((a.Attributes & FileAttributes.ReparsePoint) != 0 && (a.Tag & 0xFFFF0FFF) != 0x9000001A)
          throw new InvalidOperationException("拒绝链接或未知重解析点 " + path);
        if ((a.Attributes & FileAttributes.Directory) == 0) {
          FileInfo info;
          if (!GetFileInformationByHandle(h, out info))
            throw new Win32Exception(Marshal.GetLastWin32Error(), path);
          if (info.NumberOfLinks != 1) throw new InvalidOperationException("拒绝硬链接 " + path);
        }
        return a.Attributes;
      }
    }
  }
}
'@
}

function Assert-BuildDirectory([string]$Directory) {
  if (-not ([Ihomy.BuildEntry]::Check($Directory) -band [IO.FileAttributes]::Directory)) {
    throw "预期目录，已拒绝操作 $Directory"
  }
}

function Test-TargetExists {
  Assert-BuildDirectory $Root
  Assert-BuildDirectory $PSScriptRoot
  Assert-BuildDirectory $Backend
  # 枚举父目录也能识别断开的链接。只从固定父目录取字面名称。
  $found = [IO.Directory]::GetFileSystemEntries($Backend, 'target')
  if ($found.Length -eq 0) { return $false }
  Assert-BuildDirectory $Target
  return $true
}

function Invoke-BuildTree([IO.FileSystemInfo]$Entry, [switch]$Delete) {
  $attrs = [Ihomy.BuildEntry]::Check($Entry.FullName)
  if ($attrs -band [IO.FileAttributes]::Directory) {
    foreach ($child in $Entry.GetFileSystemInfos()) {
      Invoke-BuildTree $child -Delete:$Delete
    }
  }
  if ($Delete) {
    if ($attrs -band [IO.FileAttributes]::ReadOnly) {
      $Entry.Attributes = $attrs -band (-bnot [IO.FileAttributes]::ReadOnly)
    }
    # DirectoryInfo.Delete() 只删空目录，不隐式遍历新出现的子项。
    $Entry.Delete()
  }
}

try {
  if ($PSBoundParameters.ContainsKey('Path')) {
    if ([string]::IsNullOrWhiteSpace($Path) -or $Path -match '(^|[\\/])\.\.([\\/]|$)') { throw '清理路径无效' }
    $resolved = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Path)
    if ($resolved.TrimEnd('\','/') -ine $Target) { throw "仅允许清理 $Target" }
  }
  $tree = [IO.DirectoryInfo]::new($Target)
  for ($i = 1; $i -le $Retries; $i++) {
    if (-not (Test-TargetExists)) { Write-Host '    [OK] 无需清理，target 不存在'; exit 0 }
    Invoke-BuildTree $tree
    if ($CheckOnly) { Write-Host '    [OK] target 目录检查通过'; exit 0 }
    try {
      Invoke-BuildTree $tree -Delete
      Write-Host "    [OK] 已清理 $Target（第 $i 次尝试）"
      exit 0
    } catch [IO.IOException], [UnauthorizedAccessException] {
      if ($i -lt $Retries) { Start-Sleep -Milliseconds (300 * $i) }
    }
  }

  # 仅普通 I/O 失败可以改名。再次校验整棵树，原位置和目标位置都由脚本限定。
  if (Test-TargetExists) {
    Invoke-BuildTree $tree
    $leaf = "target.stale-$(Get-Date -Format 'yyyyMMdd-HHmmss-fff')"
    Rename-Item -LiteralPath $Target -NewName $leaf -Force
    Write-Warning "目录仍被占用，已保留为 backend\$leaf，Maven 将重建 target"
  }
  exit 0
} catch {
  Write-Host "    [ERR] 清理中止：$($_.Exception.Message)" -ForegroundColor Red
  Write-Host '    如有文件占用，请核实锁定文件与本仓后端 PID。不要按进程名批量停止。'
  exit 1
}
