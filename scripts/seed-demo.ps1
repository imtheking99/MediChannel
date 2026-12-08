$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')

if (-not (Test-Path '.env')) {
  throw 'Root .env is missing. Run node scripts/setup.mjs first.'
}

$seedDataBase64 = (& node (Join-Path $PSScriptRoot 'seed-demo-values.mjs') | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or -not $seedDataBase64) {
  throw 'Could not prepare encrypted demo identities from the existing .env keys.'
}
$seedData = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($seedDataBase64)) | ConvertFrom-Json
if ($seedData.doctors.Count -ne 4 -or $seedData.sessions.Count -ne 6 -or $seedData.notices.Count -ne 2) {
  throw 'The demo seed payload has an unexpected shape.'
}

& docker compose cp (Join-Path $PSScriptRoot 'seed-demo.sql') 'db:/tmp/medichannel-demo-seed.sql'
if ($LASTEXITCODE -ne 0) {
  throw 'Could not copy the SQL seed into the running Compose database container.'
}

& docker compose exec -T db psql -U medichannel -d medichannel `
  --set ON_ERROR_STOP=1 `
  --set "seed_data_b64=$seedDataBase64" `
  --file /tmp/medichannel-demo-seed.sql
if ($LASTEXITCODE -ne 0) {
  throw 'The demo seed failed. Its SQL transaction was rolled back; existing rows were not deleted.'
}

& docker compose restart api
if ($LASTEXITCODE -ne 0) {
  throw 'Demo data was inserted, but the API could not be restarted to refresh its catalog cache.'
}

$healthUrl = 'http://localhost:8180/health'
$deadline = (Get-Date).AddSeconds(90)
$healthy = $false
do {
  try {
    $health = Invoke-RestMethod -Uri $healthUrl -TimeoutSec 5
    $healthy = $health.status -eq 'UP'
  } catch {
    $healthError = $_.Exception.Message
  }
  if (-not $healthy) { Start-Sleep -Seconds 2 }
} while (-not $healthy -and (Get-Date) -lt $deadline)
if (-not $healthy) {
  throw "Seed completed, but the API did not become healthy at $healthUrl. $healthError"
}

$api = 'http://localhost:8180/api/public'
$catalog = Invoke-RestMethod -Uri "$api/catalog/doctors" -TimeoutSec 10
$specialisations = Invoke-RestMethod -Uri "$api/catalog/specialisations" -TimeoutSec 10
$sessions = Invoke-RestMethod -Uri "$api/sessions?page=0" -TimeoutSec 10
$notices = Invoke-RestMethod -Uri "$api/notices?page=0" -TimeoutSec 10

$expectedDoctors = @(
  'Dr. Amara Perera',
  'Dr. Nimal Jayawardena',
  'Dr. Ishani Fernando',
  'Dr. Ravi Senanayake'
)
$actualDoctorNames = @($catalog | ForEach-Object { $_.name })
$missingDoctors = @($expectedDoctors | Where-Object { $actualDoctorNames -notcontains $_ })
if ($missingDoctors.Count -gt 0) {
  throw "API verification did not find seeded doctors: $($missingDoctors -join ', ')"
}
if (@($specialisations | Where-Object { $_.name -in @('Cardiology', 'Paediatrics', 'Dermatology', 'Orthopaedics') }).Count -ne 4) {
  throw 'API verification did not find all four seeded specialisations.'
}
if (@($sessions | Where-Object { $_.status -eq 'OPEN' -and $_.start_at }).Count -lt 6) {
  throw 'API verification did not find all six seeded consultation sessions.'
}
if (@($notices | Where-Object { $_.body -like 'Demo notice:*' }).Count -ne 2) {
  throw 'API verification did not find both seeded hospital notices.'
}

Write-Output "Seed verified: $($catalog.Count) doctors, $($specialisations.Count) specialisations, $($sessions.Count) public sessions, $($notices.Count) notices."
Write-Output 'Open http://localhost:3000 and refresh to view the seeded sessions and notices.'
