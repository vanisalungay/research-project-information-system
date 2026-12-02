# setup-usability-db.ps1
#
# Creates the isolated rpis_usability database for local usability testing, copies the
# schema and the catalogue/reference rows from rpis_db, and verifies the result.
#
# It NEVER writes to rpis_db: the source connection is only read (pg_dump), and the
# target name is validated before anything is created. rpis_test and production names
# are refused outright.
#
# Usage (from the repository root):
#   powershell -ExecutionPolicy Bypass -File scripts/setup-usability-db.ps1
#
# Optional environment:
#   RPIS_PGHOST (localhost)  RPIS_PGPORT (5432)
#   RPIS_DB_USER (postgres)  RPIS_DB_PASSWORD (1234)
#   RPIS_SOURCE_DB (rpis_db)

$ErrorActionPreference = 'Stop'
$PSQL_PATH_DEFAULT = 'C:\Program Files\PostgreSQL\18\bin'

$source = if ($env:RPIS_SOURCE_DB) { $env:RPIS_SOURCE_DB } else { 'rpis_db' }
$target = 'rpis_usability'
$pgHost = if ($env:RPIS_PGHOST) { $env:RPIS_PGHOST } else { 'localhost' }
$pgPort = if ($env:RPIS_PGPORT) { $env:RPIS_PGPORT } else { '5432' }
$pgUser = if ($env:RPIS_DB_USER) { $env:RPIS_DB_USER } else { 'postgres' }
$pgPass = if ($env:RPIS_DB_PASSWORD) { $env:RPIS_DB_PASSWORD } else { '1234' }
$binDir = if ($env:RPIS_PG_BIN) { $env:RPIS_PG_BIN } else { $PSQL_PATH_DEFAULT }

$psql = Join-Path $binDir 'psql.exe'
$pgDump = Join-Path $binDir 'pg_dump.exe'
foreach ($tool in @($psql, $pgDump)) {
    if (-not (Test-Path $tool)) { throw "PostgreSQL client not found: $tool (set RPIS_PG_BIN)" }
}

# --- Safety gate ---------------------------------------------------------------
if ($source -ne 'rpis_db') {
    throw "Refusing to copy from '$source': this script only reads rpis_db as its schema source."
}
if ($target -ne 'rpis_usability') {
    throw "Refusing to target '$target': the only permitted target is rpis_usability."
}
foreach ($forbidden in @('rpis_db', 'rpis_test', 'postgres', 'template0', 'template1')) {
    if ($target -eq $forbidden) { throw "Refusing to create or reset '$target'." }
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
$sourceName = Scalar $source 'SELECT current_database();'
if ($sourceName -ne 'rpis_db') { throw "Source connection reported '$sourceName', expected rpis_db." }
$sourceTables = [int](Scalar $source "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE';")
Write-Host "Source rpis_db reachable: $sourceTables public tables."
if ($sourceTables -lt 25) { throw "rpis_db has only $sourceTables tables; refusing to clone a partial schema." }

$sourceStatuses = [int](Scalar $source 'SELECT count(*) FROM proposal_statuses;')
$sourceAgencies = [int](Scalar $source 'SELECT count(*) FROM cooperating_agencies;')
$sourceAgendas = [int](Scalar $source 'SELECT count(*) FROM priority_agendas;')
Write-Host "Reference rows: proposal_statuses=$sourceStatuses cooperating_agencies=$sourceAgencies priority_agendas=$sourceAgendas"
if ($sourceStatuses -lt 20) { throw 'proposal_statuses looks empty or partial; refusing to continue.' }

$targetExists = [int](Scalar 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$target';")

# --- Create the target ---------------------------------------------------------
if ($targetExists -eq 0) {
    Write-Host "== Creating database $target =="
    Invoke-Psql 'postgres' @('-c', "CREATE DATABASE $target WITH ENCODING 'UTF8' TEMPLATE template0;")
} else {
    $targetTables = [int](Scalar $target "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE';")
    Write-Host "== Database $target already exists with $targetTables tables =="
    if ($targetTables -gt 0) {
        throw "Refusing to reset a populated $target. Run scripts/cleanup-usability-db.ps1 first if you intend to rebuild it."
    }
}

$targetName = Scalar $target 'SELECT current_database();'
if ($targetName -ne $target) { throw "Target connection reported '$targetName', expected $target." }

# --- Copy the schema -----------------------------------------------------------
$work = Join-Path ([System.IO.Path]::GetTempPath()) ("rpis-usability-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work | Out-Null
try {
    $schemaFile = Join-Path $work 'schema.sql'
    $dataFile = Join-Path $work 'reference-data.sql'

    Write-Host '== Dumping schema from rpis_db (read-only) =='
    & $pgDump @('-h', $pgHost, '-p', $pgPort, '-U', $pgUser, '--schema-only', '--no-owner', '--no-privileges',
                '--no-comments', '--format=plain', "--file=$schemaFile", $source)
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump --schema-only failed' }

    Write-Host '== Applying schema to rpis_usability =='
    Invoke-Psql $target @('-f', $schemaFile)

    Write-Host '== Copying reference data (catalogue tables only) =='
    $refTables = @(
        'proposal_statuses',
        'cooperating_agencies',
        'priority_agenda_sets',
        'priority_agendas',
        'endorsement_letter_settings'
    )
    $dumpArgs = @('-h', $pgHost, '-p', $pgPort, '-U', $pgUser, '--data-only', '--inserts', '--no-owner',
                  '--no-privileges', '--no-comments', "--file=$dataFile")
    foreach ($t in $refTables) { $dumpArgs += @('-t', $t) }
    $dumpArgs += $source
    & $pgDump @dumpArgs
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump --data-only failed' }
    Invoke-Psql $target @('-f', $dataFile)
}
finally {
    Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
}

# --- Verify --------------------------------------------------------------------
Write-Host '== Verifying copy =='
$targetTables = [int](Scalar $target "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE';")
$targetStatuses = [int](Scalar $target 'SELECT count(*) FROM proposal_statuses;')
$targetAgencies = [int](Scalar $target 'SELECT count(*) FROM cooperating_agencies;')
$targetAgendas = [int](Scalar $target 'SELECT count(*) FROM priority_agendas;')
$targetUsers = [int](Scalar $target 'SELECT count(*) FROM users;')

Write-Host "rpis_usability: tables=$targetTables statuses=$targetStatuses agencies=$targetAgencies agendas=$targetAgendas users=$targetUsers"

if ($targetTables -lt 25) { throw "Schema copy incomplete: $targetTables tables." }
if ($targetStatuses -lt 20) { throw 'Reference data copy incomplete: proposal_statuses.' }
if ($targetAgencies -ne $sourceAgencies) { throw "cooperating_agencies mismatch: $targetAgencies vs $sourceAgencies." }
if ($targetAgendas -ne $sourceAgendas) { throw "priority_agendas mismatch: $targetAgendas vs $sourceAgendas." }
if ($targetUsers -ne 0) { throw "rpis_usability must start with no users; found $targetUsers." }

Write-Host ''
Write-Host 'OK: rpis_usability is ready. Reference data copied; no business rows.'
Write-Host 'Next: run the seeder with the usability profile (see docs/usability-testing.md).'
