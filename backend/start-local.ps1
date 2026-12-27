# WorkSphere Backend — Local PowerShell Launcher (No Hardcoded Secrets)
# - If backend\.env exists: starts with Supabase PostgreSQL (default profile).
# - Otherwise: generates a fresh runtime JWT_SECRET and starts with the local H2 file DB profile.

Set-Location $PSScriptRoot

$inUse = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($inUse) {
    Write-Host "WorkSphere Backend is already running on http://localhost:8080 (PID: $($inUse.OwningProcess))." -ForegroundColor Yellow
    Write-Host "Test it at: http://localhost:8080/api/health" -ForegroundColor Cyan
    exit 0
}

if (Test-Path ".env") {
    Write-Host "Found backend\.env — starting with Supabase PostgreSQL profile..." -ForegroundColor Green
    .\mvnw.cmd spring-boot:run
} else {
    Write-Host "No backend\.env found — starting with local H2 file DB profile (./data/worksphere)..." -ForegroundColor Cyan
    if (-not $env:JWT_SECRET) {
        $bytes = New-Object byte[] 48
        [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
        $env:JWT_SECRET = [Convert]::ToBase64String($bytes)
    }
    .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
}
