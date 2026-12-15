# Print health of the local ERP Agent stack.
$ErrorActionPreference = "SilentlyContinue"
$endpoints = @(
    @{ Name = "ERP";      Url = "http://127.0.0.1:8081/health" },
    @{ Name = "MCP";      Url = "http://127.0.0.1:9000/health" },
    @{ Name = "backend";  Url = "http://127.0.0.1:8000/health" },
    @{ Name = "frontend"; Url = "http://127.0.0.1:3000" }
)

foreach ($endpoint in $endpoints) {
    try {
        $response = Invoke-WebRequest -Uri $endpoint.Url -UseBasicParsing -TimeoutSec 20
        $text = $response.Content
        if ($text.Length -gt 300) { $text = $text.Substring(0, 300) + "..." }
        Write-Host ("[ok]   {0,-9} {1} -> {2} {3}" -f $endpoint.Name, $endpoint.Url, $response.StatusCode, $text)
    } catch {
        Write-Host ("[down] {0,-9} {1} -> {2}" -f $endpoint.Name, $endpoint.Url, $_.Exception.Message)
    }
}

$mongo = Test-NetConnection -ComputerName 127.0.0.1 -Port 27017 -InformationLevel Quiet
Write-Host ("[{0}] MongoDB 127.0.0.1:27017" -f $(if ($mongo) { "ok" } else { "down" }))
$mysql = Test-NetConnection -ComputerName 127.0.0.1 -Port 3306 -InformationLevel Quiet
Write-Host ("[{0}] MySQL   127.0.0.1:3306" -f $(if ($mysql) { "ok" } else { "down" }))
