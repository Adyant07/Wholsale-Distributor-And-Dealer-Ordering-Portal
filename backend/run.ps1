$ErrorActionPreference = "Stop"

# Load optional backend/.env values into this PowerShell process.
$envFile = Join-Path $PSScriptRoot ".env"
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $parts = $line -split "=", 2
            $key = $parts[0].Trim()
            $value = $parts[1].Trim().Trim('"').Trim("'")
            if ($key) { Set-Item -Path "Env:$key" -Value $value }
        }
    }
}

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    Write-Host "Maven was not found. Install Maven and add it to PATH, then restart VS Code." -ForegroundColor Red
    exit 1
}

$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    mvn -f backend/pom.xml spring-boot:run
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
