# cleanup-usability-db.ps1
#
# Removes exactly the rows and documents a completed usability seed created, leaving the
# copied schema, the reference data and any other record in rpis_usability untouched.
#
# Deletion is driven by the batch's own registry (usability_seed_rows / usability_seed_files),
# so no row is found by guesswork and no unregistered record is ever deleted.
#
# It NEVER touches rpis_db or rpis_test: the target name is validated, and the connected
# database is re-read before any statement runs.
#
# Usage (from the repository root):
#   powershell -ExecutionPolicy Bypass -File scripts/cleanup-usability-db.ps1
#
# Optional environment:
#   RPIS_PGHOST (localhost)  RPIS_PGPORT (5432)
#   RPIS_DB_USER (postgres)  RPIS_DB_PASSWORD (1234)
#   RPIS_PG_BIN   (C:\Program Files\PostgreSQL\18\bin)
#   RPIS_UPLOAD_DIR (backend/uploads-usability) - where the seed wrote its documents

$ErrorActionPreference = 'Stop'
$PSQL_PATH_DEFAULT = 'C:\Program Files\PostgreSQL\18\bin'

$target = 'rpis_usability'
$batch = 'rpis-usability-v1'
$pgHost = if ($env:RPIS_PGHOST) { $env:RPIS_PGHOST } else { 'localhost' }
$pgPort = if ($env:RPIS_PGPORT) { $env:RPIS_PGPORT } else { '5432' }
$pgUser = if ($env:RPIS_DB_USER) { $env:RPIS_DB_USER } else { 'postgres' }
$pgPass = if ($env:RPIS_DB_PASSWORD) { $env:RPIS_DB_PASSWORD } else { '1234' }
$binDir = if ($env:RPIS_PG_BIN) { $env:RPIS_PG_BIN } else { $PSQL_PATH_DEFAULT }

$repoRoot = Split-Path -Parent $PSScriptRoot
$uploadDir = if ($env:RPIS_UPLOAD_DIR) { $env:RPIS_UPLOAD_DIR } else { 'backend/uploads-usability' }
if (-not [System.IO.Path]::IsPathRooted($uploadDir)) {
    $uploadDir = Join-Path $repoRoot $uploadDir
}

$psql = Join-Path $binDir 'psql.exe'
if (-not (Test-Path $psql)) { throw "PostgreSQL client not found: $psql (set RPIS_PG_BIN)" }

# --- Safety gate ---------------------------------------------------------------
if ($target -ne 'rpis_usability') {
    throw "Refusing to target '$target': the only permitted target is rpis_usability."
}
foreach ($forbidden in @('rpis_db', 'rpis_test', 'postgres', 'template0', 'template1')) {
    if ($target -eq $forbidden) { throw "Refusing to clean '$target'." }
}

$env:PGPASSWORD = $pgPass
$common = @('-h', $pgHost, '-p', $pgPort, '-U', $pgUser, '-v', 'ON_ERROR_STOP=1')

function Invoke-Psql([string]$database, [string[]]$arguments) {
    & $psql @common -d $database @arguments
    if ($LASTEXITCODE -ne 0) { throw "psql failed against '$database'" }
}

function Scalar([string]$database, [string]$sql) {
    $value = & $psql @common -d $database -t -A -c $sql
    if ($LASTEXITCODE -ne 0) { throw "psql query failed against '$database'" }
    return ($value | Out-String).Trim()
}

Write-Host '== Safety checks =='
$targetName = Scalar $target 'SELECT current_database();'
if ($targetName -ne $target) { throw "Connection reported '$targetName', expected $target." }

$registryExists = Scalar $target "SELECT to_regclass('public.usability_seed_registry') IS NOT NULL;"
if ($registryExists -ne 't') {
    Write-Host 'Nothing to clean: the usability seed registry does not exist in rpis_usability.'
    exit 0
}

$batchRows = [int](Scalar $target "SELECT count(*) FROM usability_seed_registry WHERE batch_key = '$batch';")
if ($batchRows -eq 0) {
    Write-Host "Nothing to clean: batch $batch is not recorded in rpis_usability."
    exit 0
}

$filePaths = @(& $psql @common -d $target -t -A -c "SELECT file_path FROM usability_seed_files WHERE batch_key = '$batch';")
if ($LASTEXITCODE -ne 0) { throw 'Could not read the seeded document list.' }
$filePaths = $filePaths | Where-Object { $_ -and $_.Trim() -ne '' } | ForEach-Object { $_.Trim() }

$counts = & $psql @common -d $target -t -A -c "SELECT entity || '=' || count(*) FROM usability_seed_rows WHERE batch_key = '$batch' GROUP BY entity ORDER BY entity;"
Write-Host "Registered rows: $($counts -join ', ')"
Write-Host "Registered documents: $($filePaths.Count)"
Write-Host "Document root: $uploadDir"

# --- Delete, children first ----------------------------------------------------
$sql = @"
BEGIN;
UPDATE proposals SET endorsement_request_id = NULL
 WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposals');
UPDATE endorsement_requests SET certification_id = NULL
 WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'endorsement_requests');
DELETE FROM proposal_cooperating_agencies WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposal_cooperating_agencies');
DELETE FROM notifications WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'notifications');
DELETE FROM activity_logs WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'activity_logs');
DELETE FROM proposal_reviews WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposal_reviews');
DELETE FROM ovcaf_validations WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'ovcaf_validations');
DELETE FROM quarterly_progress_reports WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'quarterly_progress_reports');
DELETE FROM certifications WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'certifications');
DELETE FROM endorsement_letter_versions WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'endorsement_letter_versions');
DELETE FROM endorsement_request_events WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'endorsement_request_events');
DELETE FROM endorsement_requests WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'endorsement_requests');
DELETE FROM proposal_versions WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposal_versions');
DELETE FROM proposal_status_history WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposal_status_history');
DELETE FROM proposals WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposals');
DELETE FROM dean_assignments WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'dean_assignments');
DELETE FROM proposal_announcements WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'proposal_announcements');
DELETE FROM users WHERE id IN (SELECT row_id FROM usability_seed_rows WHERE batch_key = '$batch' AND entity = 'users');
COMMIT;
"@

$sqlFile = Join-Path ([System.IO.Path]::GetTempPath()) ("rpis-usability-cleanup-" + [guid]::NewGuid().ToString('N') + '.sql')
try {
    [System.IO.File]::WriteAllText($sqlFile, $sql)
    Write-Host '== Deleting registered rows =='
    Invoke-Psql $target @('-f', $sqlFile)
}
finally {
    Remove-Item -Force $sqlFile -ErrorAction SilentlyContinue
}

# --- Delete documents ----------------------------------------------------------
$deletedFiles = 0
$missingFiles = 0
foreach ($relative in $filePaths) {
    $candidate = Join-Path $uploadDir $relative
    $full = [System.IO.Path]::GetFullPath($candidate)
    $rootFull = [System.IO.Path]::GetFullPath($uploadDir)
    if (-not $full.StartsWith($rootFull, [System.StringComparison]::OrdinalIgnoreCase)) {
        Write-Warning "Skipping a path outside the upload root: $relative"
        continue
    }
    if (Test-Path -LiteralPath $full) {
        Remove-Item -LiteralPath $full -Force
        $deletedFiles++
    } else {
        $missingFiles++
    }
}

Invoke-Psql $target @('-c', "DELETE FROM usability_seed_files WHERE batch_key = '$batch';")
Invoke-Psql $target @('-c', "DELETE FROM usability_seed_rows WHERE batch_key = '$batch';")
Invoke-Psql $target @('-c', "DELETE FROM usability_seed_registry WHERE batch_key = '$batch';")

$credentials = Join-Path $repoRoot 'backend/usability-credentials.local.txt'
$report = Join-Path $repoRoot 'backend/usability-seed-report.local.json'
foreach ($artefact in @($credentials, $report)) {
    if (Test-Path -LiteralPath $artefact) { Remove-Item -LiteralPath $artefact -Force }
}

Write-Host ''
Write-Host "OK: synthetic data removed. Documents deleted=$deletedFiles missing=$missingFiles."
Write-Host 'The reference data copied from rpis_db was not touched.'
Write-Host 'Next: run the seeder again with the usability profile to regenerate the dataset.'
