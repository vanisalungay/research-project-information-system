@echo off
rem Keep environment variables local to this script.
setlocal
echo Starting the Spring Boot Backend (dev profile)...
rem Resolve backend relative to this script, regardless of working directory.
cd /d "%~dp0backend"
if errorlevel 1 (
    echo Could not change into the backend directory next to this script.
    exit /b 1
)

rem Prefer the bundled JDK, else fall back to the system JAVA_HOME / PATH.
rem Do not point JAVA_HOME at a missing directory; Maven fails before start-up.
if exist "%CD%\jdk-17.0.11+9\bin\java.exe" (
    set "JAVA_HOME=%CD%\jdk-17.0.11+9"
) else (
    echo Bundled JDK not found - using the system JAVA_HOME / java.
)
set "JAVA_OK="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_OK=1"
if not defined JAVA_OK (
    where java >nul 2>&1 && set "JAVA_OK=1"
)
if not defined JAVA_OK (
    echo Java not found. Install a JDK 17+ or place jdk-17.0.11+9 beside the backend directory.
    exit /b 1
)

rem The "dev" profile enables SQL logging, a small pool and demo accounts.
rem Schema is owned by backend/migration-*.sql (ddl-auto=none).
set SPRING_PROFILES_ACTIVE=dev

rem RPIS_DB_URL is required by application.properties with no default.
rem "if not defined" preserves exported overrides.
rem Local development defaults:
if not defined RPIS_DB_URL set "RPIS_DB_URL=jdbc:postgresql://localhost:5432/rpis_db"
if not defined RPIS_DB_USER set "RPIS_DB_USER=postgres"
if not defined RPIS_DB_PASSWORD set "RPIS_DB_PASSWORD=1234"

rem Apply the idempotent backend/migration-*.sql set before start-up.
rem Set RPIS_SKIP_MIGRATIONS=1 to skip.
if /i "%RPIS_SKIP_MIGRATIONS%"=="1" (
    echo Database migrations skipped - RPIS_SKIP_MIGRATIONS is set.
) else (
    call :apply_migrations
    if errorlevel 1 exit /b 1
)

rem Port must match VITE_API_BASE_URL in .env.local. 8081 is the dev default;
rem 8082 belongs to the `loadtest` profile. "if not defined" preserves overrides.
if not defined RPIS_SERVER_PORT set RPIS_SERVER_PORT=8081
rem spring-boot:run forks a child JVM that can survive closing the console and
rem keep listening on this port, so free it before starting.
rem 8082 (loadtest), 5173 (Vite) and 5432 (PostgreSQL) are left alone.
rem RPIS_SKIP_PORT_CHECK=1 skips this check.
if not defined RPIS_SKIP_PORT_CHECK call :free_port %RPIS_SERVER_PORT%
if errorlevel 1 exit /b 1

rem Prefer the bundled Maven, else the one on PATH.
if exist "%CD%\apache-maven-3.9.6\bin\mvn.cmd" (
    set "MVN_CMD=%CD%\apache-maven-3.9.6\bin\mvn.cmd"
) else (
    set "MVN_CMD=mvn"
)
set "MVN_OK="
if /i "%MVN_CMD%"=="mvn" (
    where mvn >nul 2>&1 && set "MVN_OK=1"
) else (
    if exist "%MVN_CMD%" set "MVN_OK=1"
)
if not defined MVN_OK (
    echo Maven not found. Place apache-maven-3.9.6 beside the backend directory or put mvn on PATH.
    exit /b 1
)

"%MVN_CMD%" spring-boot:run
rem Propagate Maven's exit code.
exit /b %ERRORLEVEL%

rem :apply_migrations -- applies the verified order from backend/DEPLOYMENT.md.
rem Files are idempotent and safe to re-run. JDBC URL is parsed for host/port/db;
rem RPIS_DB_USER / RPIS_DB_PASSWORD are reused as psql credentials.
rem Returns 0 on success, 1 otherwise.
:apply_migrations
setlocal

rem psql is often not on PATH on Windows; also check standard install dirs.
set "PSQL_CMD="
where psql >nul 2>&1 && set "PSQL_CMD=psql"
if not defined PSQL_CMD (
    for /d %%D in ("%ProgramFiles%\PostgreSQL\*") do (
        if exist "%%D\bin\psql.exe" set "PSQL_CMD=%%D\bin\psql.exe"
    )
)
if not defined PSQL_CMD (
    echo.
    echo Could not update the database: the psql command was not found.
    echo Install the PostgreSQL client tools, or start with RPIS_SKIP_MIGRATIONS=1.
    echo.
    pause
    endlocal
    exit /b 1
)

rem jdbc:postgresql://<host>:<port>/<database>[?params] -> PGHOST/PGPORT/PGDATABASE
rem Clear inherited PG* values so only RPIS_DB_URL decides the target.
set "PGHOST="
set "PGPORT="
set "PGDATABASE="
set "DBURL=%RPIS_DB_URL%"
set "DBURL=%DBURL:jdbc:postgresql://=%"
for /f "tokens=1,* delims=/" %%A in ("%DBURL%") do (
    set "DBHOSTPORT=%%A"
    set "DBREST=%%B"
)
for /f "tokens=1 delims=?" %%A in ("%DBREST%") do set "PGDATABASE=%%A"
for /f "tokens=1,2 delims=:" %%A in ("%DBHOSTPORT%") do (
    set "PGHOST=%%A"
    set "PGPORT=%%B"
)
if not defined PGHOST set "PGHOST=localhost"
if not defined PGPORT set "PGPORT=5432"
if not defined PGDATABASE (
    echo Could not read the database name from RPIS_DB_URL: %RPIS_DB_URL%
    echo.
    pause
    endlocal
    exit /b 1
)
set "PGUSER=%RPIS_DB_USER%"
set "PGPASSWORD=%RPIS_DB_PASSWORD%"

echo Applying database migrations...
for %%F in (
    migration-rename-application-cycles-to-proposal-announcements.sql
    migration-add-proposal-announcements.sql
    migration-add-announcement-details.sql
    migration-add-announcement-funding-program.sql
    migration-add-proposal-announcement-updates.sql
    migration-add-notification-announcement-link.sql
    migration-add-budget-file-path.sql
    migration-add-cooperating-agencies.sql
    migration-add-endorsement-workflow.sql
    migration-add-endorsement-titles.sql
    migration-add-proposal-section-remarks.sql
    migration-add-field-level-remarks.sql
    migration-add-notification-fields.sql
    migration-add-notification-preferences.sql
    migration-add-notification-preferences-configured.sql
    migration-add-notification-dedupe-key.sql
    migration-add-revision-deadline-index.sql
    migration-add-priority-agendas.sql
    migration-add-proposal-address-contact.sql
    migration-add-proposal-announcement-link.sql
    migration-add-proposal-code-sequence.sql
    migration-add-proposal-id-fields.sql
    migration-add-proposal-versions.sql
    migration-add-proposal-version-unique.sql
    migration-add-quarterly-progress-reports.sql
    migration-add-quarterly-report-copied-from.sql
    migration-add-quarterly-report-documents.sql
    migration-add-references-json.sql
    migration-add-revision-request-fields.sql
    migration-add-risk-management-json.sql
    migration-add-proposal-endorsement-document.sql
    migration-add-proposal-certification.sql
    migration-add-technology-map-path.sql
    migration-add-terminal-report-content.sql
    migration-add-user-signature.sql
    migration-add-workplan-json.sql
    migration-rename-dean-role.sql
    migration-add-must-change-password.sql
    migration-add-token-version.sql
    migration-add-user-roles.sql
    migration-add-dean-assignments.sql
    migration-fix-institutional-email-domain.sql
    migration-add-gad-checklist.sql
    migration-add-activity-logs.sql
    migration-add-endorsement-document-code-unique.sql
    migration-add-endorsement-letter-versions.sql
    migration-add-proposal-needs-budget.sql
    migration-add-performance-indexes.sql
    migration-01-db-audit-integrity.sql
    migration-02-db-audit-dedupe.sql
    migration-03-db-audit-status-history.sql
    migration-add-proposal-submitted-at.sql
    migration-add-proposal-endorsed-at.sql
    migration-norm-01-relational-integrity.sql
    migration-norm-02-relational-observability.sql
    migration-norm-03-fk-consolidation.sql
    migration-norm-04-proposal-status-fks.sql
    migration-widen-notification-type-check.sql
    migration-normalize-budget-notification-types.sql
    migration-add-notification-recipient-role.sql
    migration-widen-activity-log-checks.sql
    migration-add-proposal-return-kind.sql
) do (
    if not exist "%%F" (
        echo Migration file missing: %%F
        echo.
        pause
        endlocal
        exit /b 1
    )
    "%PSQL_CMD%" -X -q -v ON_ERROR_STOP=1 -f "%%F" >> migration-run.log 2>&1
    if errorlevel 1 (
        echo.
        echo Database migration failed: %%F
        echo The error is in %CD%\migration-run.log - the last lines are:
        powershell -NoProfile -Command "Get-Content -Tail 15 -LiteralPath 'migration-run.log'" 2>nul
        if errorlevel 1 type migration-run.log
        echo.
        pause
        endlocal
        exit /b 1
    )
)
del /q migration-run.log 2>nul
echo Database schema is up to date.
endlocal
exit /b 0

rem :free_port <port> -- stops processes LISTENING on <port> and waits for release.
rem Uses netstat (works on every Windows install, no execution policy). The trailing
rem space anchors the port so 8081 cannot match 80810; LISTENING filters out outbound
rem connections. A PID may appear per address family and be killed twice harmlessly.
rem Returns 0 when the port is free, 1 otherwise.
:free_port
setlocal
set "PORT=%~1"
set "KILLED="
for /f "tokens=5" %%P in ('netstat -ano -p tcp ^| findstr /R /C:":%PORT% " ^| findstr /R /C:"LISTENING"') do (
    echo Port %PORT% is in use by PID %%P - stopping it before start-up...
    taskkill /F /T /PID %%P >nul 2>&1
    set "KILLED=1"
)
if not defined KILLED (
    echo Port %PORT% is free.
    endlocal
    exit /b 0
)

rem Windows can keep the port in the listener table briefly after killing the JVM;
rem poll until it is released.
set /a WAITED=0
:free_port_wait
netstat -ano -p tcp | findstr /R /C:":%PORT% " | findstr /R /C:"LISTENING" >nul 2>&1
if errorlevel 1 (
    echo Port %PORT% is free now.
    endlocal
    exit /b 0
)
set /a WAITED+=1
if %WAITED% GEQ 10 (
    echo.
    echo Startup aborted: port %PORT% is still LISTENING after stopping its owner.
    echo Stop that process manually, or start again with RPIS_SKIP_PORT_CHECK=1.
    echo.
    pause
    endlocal
    exit /b 1
)
rem "ping -n 2" sleeps one second without needing a console on stdin, unlike "timeout".
ping -n 2 127.0.0.1 >nul
goto :free_port_wait
