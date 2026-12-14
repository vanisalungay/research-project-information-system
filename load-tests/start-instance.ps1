<#
.SYNOPSIS
    Starts one RPIS backend instance for a multi-instance verification run.

.DESCRIPTION
    Starts the backend with the `loadtest` profile (points at isolated `rpis_test`)
    and an explicit per-instance port. Two settings must be identical across
    instances and are supplied by the caller:
      * RPIS_TOKEN_SECRET - tokens are HMAC-signed; a different secret rejects
        neighbouring instances' tokens. Never written to a repository file.
      * RPIS_UPLOAD_DIR - must be shared, or uploads are invisible to other instances.
    Everything else comes from application.properties and application-loadtest.properties.

.PARAMETER Port
    Port this instance listens on. Also names the log files.

.PARAMETER TokenSecret
    Shared HMAC signing key. Defaults to $env:RPIS_TOKEN_SECRET, and the script fails if
    neither is set. A throwaway value is fine for a load test; a real deployment takes it
    from a secret store (see backend/DEPLOYMENT.md).

.PARAMETER PoolSize
    Hikari maximum pool size for THIS instance. The server-wide rule is
    instances x pool <= max_connections - reserved, so this must be chosen per instance
    count. Defaults to 30, the documented two-instance value.

.EXAMPLE
    $env:RPIS_TOKEN_SECRET = [guid]::NewGuid().ToString('N')
    .\start-instance.ps1 -Port 8082
    .\start-instance.ps1 -Port 8083
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][int]$Port,
    [string]$TokenSecret = '',
    [int]$PoolSize = 30,
    [string]$UploadDir = 'C:\rpis-data\uploads',
    [string]$LogDirectory = ''
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path (Join-Path $repoRoot 'package.json'))) { $repoRoot = (Get-Location).Path }
if (-not $LogDirectory) { $LogDirectory = Join-Path $repoRoot 'load-tests/results' }
New-Item -ItemType Directory -Force -Path $LogDirectory | Out-Null

if (-not $TokenSecret) { $TokenSecret = $env:RPIS_TOKEN_SECRET }
if (-not $TokenSecret) {
    throw 'No token secret. Set RPIS_TOKEN_SECRET in the environment (a throwaway value is fine for a load test) or pass -TokenSecret.'
}

$jar = Join-Path $repoRoot 'backend/target/backend-0.0.1-SNAPSHOT.jar'
if (-not (Test-Path $jar)) { throw "The backend jar is not built: $jar" }

$java = Join-Path $repoRoot 'backend/jdk-17.0.11+9/bin/java.exe'
if (-not (Test-Path $java)) { $java = 'java' }

# Child inherits this environment.
$env:SPRING_PROFILES_ACTIVE = 'loadtest'
$env:RPIS_SERVER_PORT       = "$Port"
$env:RPIS_DB_POOL_SIZE      = "$PoolSize"
$env:RPIS_TOKEN_SECRET      = $TokenSecret
$env:RPIS_UPLOAD_DIR        = $UploadDir
# Explicit so ambient RPIS_PASSWORD_MIGRATION=true cannot trigger password conversion.
$env:RPIS_PASSWORD_MIGRATION = 'false'

$outLog = Join-Path $LogDirectory "inst-$Port-out.log"
$errLog = Join-Path $LogDirectory "inst-$Port-err.log"

Write-Host "Starting instance on port $Port (pool $PoolSize, profile loadtest)"
Write-Host "  upload dir : $UploadDir"
Write-Host "  stdout     : $outLog"

$process = Start-Process -FilePath $java -ArgumentList @('-jar', $jar) `
    -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
    -NoNewWindow -PassThru

Write-Host "  pid        : $($process.Id)"
$process.Id