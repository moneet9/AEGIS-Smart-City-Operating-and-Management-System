$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$statePath = Join-Path $PSScriptRoot ".local-run\state.json"
if (-not (Test-Path $statePath)) {
    Write-Host "No recorded project session."
    exit 0
}
$state = Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
if ($state.FrontendPid -gt 0) {
    $frontend = Get-Process -Id $state.FrontendPid -ErrorAction SilentlyContinue
    if ($frontend -and $frontend.StartTime.ToUniversalTime().ToString("o") -eq $state.Started) {
        Write-Host "Stopping frontend..."
        & taskkill.exe /PID $state.FrontendPid /T /F
        if ($LASTEXITCODE -ne 0) { throw "Could not stop frontend." }
    }
}
if ($state.Docker) {
    Write-Host "Stopping project Docker containers. Data volumes are retained."
    & docker compose down
    if ($LASTEXITCODE -ne 0) { throw "Docker shutdown failed. Start Docker Desktop and retry." }
}
Remove-Item -LiteralPath $statePath
Write-Host "Project stopped."
