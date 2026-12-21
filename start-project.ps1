param([switch]$FrontendOnly)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$runtime = Join-Path $PSScriptRoot ".local-run"
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$statePath = Join-Path $runtime "state.json"
if (Test-Path $statePath) {
    Write-Host "A previous session is recorded. Run .\stop-project.ps1 first."
    exit 1
}

$state = @{ Docker = $false; FrontendPid = 0; Started = "" }
function Save-ProjectState {
    $state | ConvertTo-Json | Set-Content -LiteralPath $statePath
}
function Test-ProjectDockerEngine {
    try {
        & docker info *> $null
        return $LASTEXITCODE -eq 0
    } catch {
        return $false
    }
}

try {
    if (-not (Get-Command node -ErrorAction SilentlyContinue) -or
        -not (Get-Command npm.cmd -ErrorAction SilentlyContinue)) {
        throw "Install Node.js 22.12 or newer with npm before starting."
    }
    $listener = New-Object System.Net.Sockets.TcpClient
    try {
        $listener.Connect("127.0.0.1", 5173)
        throw "Port 5173 is already in use. Stop the existing frontend first."
    } catch [System.Net.Sockets.SocketException] {
        # Port is available.
    } finally {
        $listener.Dispose()
    }
    if (-not (Test-Path (Join-Path $PSScriptRoot "node_modules"))) {
        Write-Host "Installing frontend dependencies..."
        & npm.cmd install
        if ($LASTEXITCODE -ne 0) { throw "Frontend dependency installation failed." }
    }
    if (-not $FrontendOnly) {
        if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
            throw "Docker is not installed or is missing from PATH. Install Docker Desktop and retry."
        }
        & docker compose version
        if ($LASTEXITCODE -ne 0) { throw "Docker Compose is required." }
        if (-not (Test-ProjectDockerEngine)) {
            $desktop = Join-Path $env:ProgramFiles "Docker\Docker\Docker Desktop.exe"
            if (-not (Test-Path -LiteralPath $desktop)) {
                throw "Docker is not running. Start Docker Desktop and retry."
            }
            Write-Host "Starting Docker Desktop and waiting for the engine..."
            Start-Process -FilePath $desktop -WindowStyle Hidden
            $deadline = (Get-Date).AddMinutes(3)
            $dockerReady = $false
            do {
                Start-Sleep -Seconds 3
                $dockerReady = Test-ProjectDockerEngine
            } while (-not $dockerReady -and (Get-Date) -lt $deadline)
            if (-not $dockerReady) { throw "Docker engine did not start within three minutes." }
        }
        Write-Host "Building and starting backend, simulator and Docker dependencies..."
        $state.Docker = $true
        Save-ProjectState
        & docker compose up --build -d
        if ($LASTEXITCODE -ne 0) {
            throw "Docker startup failed. Run stop-project.ps1 to clean up the recorded session before retrying."
        }
    }
    Save-ProjectState
    $frontend = Start-Process -FilePath "cmd.exe" -ArgumentList "/d /c npm run dev -- --host 127.0.0.1 --port 5173 --strictPort" -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $runtime "frontend.log") -RedirectStandardError (Join-Path $runtime "frontend-error.log") -PassThru
    $state.FrontendPid = $frontend.Id
    $state.Started = $frontend.StartTime.ToUniversalTime().ToString("o")
    Save-ProjectState
    Start-Sleep -Seconds 2
    if ($frontend.HasExited) {
        throw "Frontend exited. Check .local-run\frontend-error.log and run .\stop-project.ps1."
    }
    Write-Host "Frontend: http://localhost:5173"
    if ($state.Docker) { Write-Host "Backend: http://localhost:8080/api (Docker startup may take several minutes)" }
    Write-Host "Stop with .\stop-project.ps1"
} catch {
    Write-Error $_
    exit 1
}
