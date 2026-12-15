# Start the ERP Agent stack natively on Windows (no Docker).
# Starts: MongoDB, MySQL-backed ERP (Spring Boot, 8081), MCP server (9000), FastAPI backend (8000), Next.js frontend (3000).
param(
    [string]$MongoBin = "C:\mongodb\bin\mongod.exe",
    [string]$MongoDbPath = "C:\mongodb\data",
    [string]$MysqlHost = "127.0.0.1",
    [int]$MysqlPort = 3306,
    [string]$MysqlUser = "root",
    [string]$MysqlPassword = "123123"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$python = Join-Path $root ".venv\Scripts\python.exe"
$logDir = Join-Path $root "logs"
New-Item -ItemType Directory -Force -Path $logDir | Out-Null

$env:PYTHONUTF8 = "1"
$env:PYTHONIOENCODING = "utf-8"

function Test-Port([int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect("127.0.0.1", $Port, $null, $null)
        if ($async.AsyncWaitHandle.WaitOne(300)) {
            $client.EndConnect($async)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Wait-Port([int]$Port, [string]$Name, [int]$TimeoutSeconds = 90) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-Port $Port) {
            Write-Host "[ok] $Name is listening on $Port"
            return $true
        }
        Start-Sleep -Milliseconds 500
    }
    Write-Warning "[timeout] $Name did not listen on $Port within ${TimeoutSeconds}s"
    return $false
}

function Start-Logged([string]$FilePath, [string[]]$Arguments, [string]$WorkDir, [string]$OutLog, [string]$ErrLog) {
    return Start-Process -FilePath $FilePath -ArgumentList $Arguments -WorkingDirectory $WorkDir `
        -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $logDir $OutLog) `
        -RedirectStandardError (Join-Path $logDir $ErrLog)
}

if (-not (Test-Path $python)) { throw "Python venv not found at $python" }

# 1. MongoDB
if (Test-Port 27017) {
    Write-Host "[skip] MongoDB already listening on 27017"
} else {
    if (-not (Test-Path $MongoBin)) { throw "mongod not found at $MongoBin" }
    New-Item -ItemType Directory -Force -Path (Join-Path $MongoDbPath "") | Out-Null
    New-Item -ItemType Directory -Force -Path "C:\mongodb\log" | Out-Null
    Start-Process -FilePath $MongoBin -WindowStyle Hidden -ArgumentList `
        "--dbpath", $MongoDbPath, "--logpath", "C:\mongodb\log\mongod.log", `
        "--bind_ip", "127.0.0.1", "--port", "27017", "--logappend"
    if (-not (Wait-Port 27017 "MongoDB")) { throw "MongoDB failed to start; see C:\mongodb\log\mongod.log" }
}

# 2. ERP backend (Spring Boot + MySQL)
if (Test-Port 8081) {
    Write-Host "[skip] ERP already listening on 8081"
} else {
    if (-not (Test-Port $MysqlPort)) {
        throw "MySQL is not listening on $MysqlPort. Start it first (e.g. Start-Service MySQL80)."
    }
    $erpDir = Join-Path $root "erp-server"
    $erpJar = Join-Path $erpDir "target\erp-server.jar"
    if (-not (Test-Path $erpJar)) {
        Write-Host "[build] erp-server.jar not found; running mvn package (first run may take a few minutes)"
        & mvn -q -f (Join-Path $erpDir "pom.xml") package -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Maven build failed; see output above" }
    }
    $env:SPRING_DATASOURCE_URL = "jdbc:mysql://$MysqlHost" + ":$MysqlPort/motoparts_erp?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
    $env:SPRING_DATASOURCE_USERNAME = $MysqlUser
    $env:SPRING_DATASOURCE_PASSWORD = $MysqlPassword
    $env:SERVER_PORT = "8081"
    Start-Logged "java" @("-jar", $erpJar) $erpDir "erp.out.log" "erp.err.log" | Out-Null
    if (-not (Wait-Port 8081 "ERP backend" 180)) { throw "ERP backend failed to start; see logs\erp.err.log" }
}

# 3. MCP server (FastMCP / SSE)
if (Test-Port 9000) {
    Write-Host "[skip] MCP server already listening on 9000"
} else {
    Start-Logged $python @("-m", "src.mcp_server.server_main") $root "mcp.out.log" "mcp.err.log" | Out-Null
    if (-not (Wait-Port 9000 "MCP server")) { throw "MCP server failed to start; see logs\mcp.err.log" }
}

# 4. FastAPI backend
if (Test-Port 8000) {
    Write-Host "[skip] backend already listening on 8000"
} else {
    Start-Logged $python @("-m", "src.api_view.web_main") $root "backend.out.log" "backend.err.log" | Out-Null
    if (-not (Wait-Port 8000 "backend")) { throw "backend failed to start; see logs\backend.err.log" }
}

# 5. Next.js frontend (webpack mode: Turbopack worker spawn is blocked on this machine)
if (Test-Port 3000) {
    Write-Host "[skip] frontend already listening on 3000"
} else {
    $env:INTERNAL_API_ORIGIN = "http://127.0.0.1:8000"
    $node = (Get-Command node).Source
    $next = Join-Path $root "frontend\node_modules\next\dist\bin\next"
    Start-Logged $node @($next, "dev", "--webpack") (Join-Path $root "frontend") "frontend.out.log" "frontend.err.log" | Out-Null
    if (-not (Wait-Port 3000 "frontend" 120)) { throw "frontend failed to start; see logs\frontend.err.log" }
}

Write-Host ""
Write-Host "ERP Agent is up:"
Write-Host "  Frontend : http://localhost:3000"
Write-Host "  Backend  : http://localhost:8000/health"
Write-Host "  MCP      : http://localhost:9000/health"
Write-Host "  ERP      : http://localhost:8081/health (Spring Boot + MySQL)"
Write-Host "  MongoDB  : mongodb://127.0.0.1:27017"
