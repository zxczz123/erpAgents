# 重启后执行：完成 Docker + WSL2 收尾，并验证引擎可用
# 用法（管理员 PowerShell）：
#   powershell -ExecutionPolicy Bypass -File .\scripts\after_reboot_docker.ps1

$ErrorActionPreference = 'Continue'
$docker  = 'D:\Program\resources\bin\docker.exe'
$desktop = 'D:\Program\Docker Desktop.exe'
$msi     = 'D:\docker\wsl_update_x64.msi'
$image   = 'python:3.11-slim'

function Info($m) { Write-Host "[*] $m" -ForegroundColor Cyan }
function Ok($m)   { Write-Host "[ok] $m" -ForegroundColor Green }
function Warn($m) { Write-Host "[!] $m" -ForegroundColor Yellow }

Info '1/6 安装 WSL2 内核（若尚未安装）'
if (Test-Path 'C:\Windows\System32\lxss\tools\kernel') {
    Ok '内核已存在，跳过'
} elseif (Test-Path $msi) {
    $p = Start-Process msiexec.exe -ArgumentList '/i', $msi, '/qn', '/norestart' -Wait -PassThru
    if ($p.ExitCode -in 0, 3010) { Ok "内核安装完成 (exit=$($p.ExitCode))" }
    else { Warn "内核安装返回 $($p.ExitCode)，若 docker 仍不可用请手动运行 $msi" }
} else {
    Warn "找不到 $msi"
}

Info '2/6 设置 WSL 默认版本为 2'
& wsl --set-default-version 2 2>&1 | Out-String | Write-Host

Info '3/6 启动 Docker Desktop'
if (-not (Get-Process 'Docker Desktop' -ErrorAction SilentlyContinue)) {
    Start-Process $desktop
} else {
    Ok 'Docker Desktop 已在运行'
}

Info '4/6 等待 Docker 引擎就绪（最多 240 秒）'
$deadline = (Get-Date).AddSeconds(240)
$up = $false
while ((Get-Date) -lt $deadline) {
    if (Test-Path '\\.\pipe\docker_engine') {
        $v = & $docker version --format '{{.Server.Version}}' 2>$null
        if ($v) { $up = $true; Ok "引擎就绪，Server $v"; break }
    }
    Start-Sleep -Seconds 3
}
if (-not $up) {
    Warn '引擎未就绪。请打开 Docker Desktop 界面查看报错（常见：需要开启 WSL Integration、或需要再次重启）'
}

Info "5/6 预拉沙箱镜像 $image"
if ($up) {
    & $docker pull $image 2>&1 | Select-Object -Last 3 | Write-Host
    Ok '镜像已就绪（沙箱第一次使用不必再等）'
}

Info '6/6 结果'
if ($up) {
    & $docker version --format 'client={{.Client.Version}} server={{.Server.Version}}' | Write-Host
    & $docker ps --format '{{.Names}}  {{.Image}}  {{.Status}}' | Write-Host
    Write-Host ''
    Ok 'Docker 可用。接下来：把 .env 的 SANDBOX_BACKEND 改成 docker，然后重启后端'
} else {
    Warn 'Docker 尚不可用，请查看 Docker Desktop 提示后再试'
}
