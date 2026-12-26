# Stop the natively started ERP Agent stack on Windows.
# Only kills processes that belong to this checkout / the local MongoDB install.
$ErrorActionPreference = "SilentlyContinue"
$root = Split-Path -Parent $PSScriptRoot

$targets = @(
    @{ Port = 3000;  Name = "frontend"; Match = "next" },
    @{ Port = 8000;  Name = "backend";  Match = "src.api_view.web_main" },
    @{ Port = 9000;  Name = "MCP server"; Match = "src.mcp_server.server_main" },
    @{ Port = 8081;  Name = "ERP backend"; Match = "erp-server" },
    @{ Port = 27017; Name = "MongoDB";  Match = $null }
)

foreach ($target in $targets) {
    $connections = Get-NetTCPConnection -LocalPort $target.Port -State Listen -ErrorAction SilentlyContinue
    if (-not $connections) {
        Write-Host "[skip] $($target.Name) is not running"
        continue
    }
    foreach ($connection in ($connections | Select-Object -ExpandProperty OwningProcess -Unique)) {
        $proc = Get-CimInstance Win32_Process -Filter "ProcessId = $connection" -ErrorAction SilentlyContinue
        if (-not $proc) { continue }
        $path = "$($proc.ExecutablePath)".ToLower()
        $cmd = "$($proc.CommandLine)"
        $owned = $false
        if ($target.Name -eq "MongoDB") {
            $owned = $path -like "c:\mongodb\bin\mongod.exe"
        } elseif ($target.Name -eq "frontend") {
            $owned = ($path -like "*node.exe") -and ($cmd -match "next") -and ($cmd -match "frontend")
        } else {
            $owned = ($cmd -match [regex]::Escape($target.Match)) -and (($path -like "*python.exe") -or ($path -like "*java.exe"))
        }
        if ($owned) {
            Stop-Process -Id $connection -Force -ErrorAction SilentlyContinue
            Write-Host "[stopped] $($target.Name) (pid $connection)"
        } else {
            Write-Warning "[skip] port $($target.Port) is used by an unrelated process (pid $connection, $path)"
        }
    }
}
