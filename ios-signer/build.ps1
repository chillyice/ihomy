param([switch]$Test, [switch]$Install)
$ErrorActionPreference = 'Stop'

# 兼容主项目旧入口。源码、版本和构建产物由同级的独立仓库维护。
$projects = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$build = Join-Path $projects 'ihomy-ios-signer\build.ps1'
if (!(Test-Path -LiteralPath $build -PathType Leaf)) {
    throw "未找到签名管理器。请将 ihomy-ios-signer 仓库放在 ihomy 同级目录，或直接从管理器仓库运行 build.ps1。"
}
& $build @PSBoundParameters
