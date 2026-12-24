#Requires -Version 7
<#
.SYNOPSIS
    Tests the database setup against a real PostgreSQL.
.DESCRIPTION
    Creates its own Compose project with random passwords, a free port and a new volume, and deletes only that project at
    the end. The development database is not touched. Needs Docker and an activated window (scripts/activate-dev.ps1).
#>
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$project = "cun-test-$PID"
$work = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) $project)
$results = [Collections.Generic.List[object]]::new()
$app = $null

function Add-Check([string] $Name, [bool] $Passed, [string] $Detail) {
    $results.Add($Passed)
    Write-Host "$($Passed ? 'PASS' : 'FAIL')  $Name"
    if (-not $Passed -and $Detail) { Write-Host "      $Detail" }
}
function Invoke-Compose { docker compose -p $project -f "$root/infrastructure/compose.yaml" @args 2>&1 | Out-String }
function Invoke-Sql([string] $Role, [string] $Sql) {
    $command = "PGPASSWORD=`$(cat /run/secrets/db_$($Role)_password) psql -h 127.0.0.1 -U cun_$Role -d cun -qAtc `"`$1`""
    (Invoke-Compose exec -T db bash -c $command _ $Sql).Trim()
}
function Get-FreePort {
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
    $listener.Start(); $port = $listener.LocalEndpoint.Port; $listener.Stop(); $port
}
function Get-Health { (curl.exe -s -m 15 -w ' %{http_code}' "http://localhost:$appPort/api/actuator/health") -join '' }
function Wait-Until([scriptblock] $Condition, [int] $Seconds = 30) {
    $end = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $end) { if (& $Condition) { return $true }; Start-Sleep -Milliseconds 300 }
    $false
}

$names = 'CUN_DB_ADMIN_PASSWORD', 'CUN_DB_MIGRATION_PASSWORD', 'CUN_DB_APP_PASSWORD', 'CUN_DB_PORT', 'CUN_DB_HOST', 'SERVER_PORT'
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name) }

try {
    $secrets = 1..3 | ForEach-Object { [guid]::NewGuid().ToString('N') }
    $env:CUN_DB_ADMIN_PASSWORD, $env:CUN_DB_MIGRATION_PASSWORD, $env:CUN_DB_APP_PASSWORD = $secrets
    $env:CUN_DB_PORT = Get-FreePort
    $env:CUN_DB_HOST = 'localhost'
    $hasSecret = { param($Text) [bool]($secrets | Where-Object { "$Text".Contains($_) }) }

    $config = Invoke-Compose config
    Add-Check 'Compose file is valid and shows no password' ($LASTEXITCODE -eq 0 -and -not (& $hasSecret $config)) $config

    $env:CUN_DB_APP_PASSWORD = 'short'
    $null = Invoke-Compose up -d
    $logs = ''
    $refused = Wait-Until { ($script:logs = Invoke-Compose logs db) -match 'CUN_DB_APP_PASSWORD needs at least 16' }
    Add-Check 'weak password is refused before the volume is initialised' ($refused -and $logs -notmatch 'initdb') $logs
    $env:CUN_DB_APP_PASSWORD = $secrets[2]

    # Compose does not notice that only the value of a secret changed.
    $up = Invoke-Compose up -d --wait --force-recreate
    $started = $LASTEXITCODE -eq 0
    Add-Check 'PostgreSQL starts and becomes healthy' $started "$up$(Invoke-Compose logs db)"
    if (-not $started) { throw 'Stopped: the other checks need the database.' }
    $published = (Invoke-Compose port db 5432).Trim()
    Add-Check 'port is open on this computer only' ($published -eq "127.0.0.1:$env:CUN_DB_PORT") $published

    Push-Location "$root/backend"
    try { ./mvnw.cmd -B -ntp -Pdatabase package *> "$work/maven.log" } finally { Pop-Location }
    $code = $LASTEXITCODE
    $count = [regex]::Matches((Get-Content -Raw "$work/maven.log"), '(?m)Tests run: (\d+), Failures: 0, Errors: 0, Skipped: 0\s*$')
    $summary = $count.Count ? $count[-1].Value.Trim() : 'no successful test summary'
    Add-Check "migration, privilege and Hibernate tests ($summary)" ($code -eq 0 -and $count.Count -and [int] $count[-1].Groups[1].Value -gt 0) `
        ((Select-String "$work/maven.log" -Pattern '\[ERROR\]' | Select-Object -First 15 | ForEach-Object Line) -join "`n      ")

    if ($code -ne 0) { throw "Stopped: the build failed, so there is no current application to run. Log: $work/maven.log" }

    $null = Invoke-Sql migration "CREATE TABLE probe AS SELECT 'kept' AS value"
    $null = Invoke-Compose restart db
    $null = Invoke-Compose up -d --wait
    $value = Invoke-Sql app 'SELECT value FROM probe'
    Add-Check 'data survives a restart' ($value -eq 'kept') $value
    $null = Invoke-Compose down
    $null = Invoke-Compose up -d --wait
    $value = Invoke-Sql app 'SELECT value FROM probe'
    Add-Check 'data survives a new container' ($value -eq 'kept') $value

    $jar = Get-ChildItem "$root/backend/target/cun-backend-*.jar" | Select-Object -First 1
    $appPort = $env:SERVER_PORT = Get-FreePort
    $app = Start-Process (Join-Path $env:JAVA_HOME 'bin/java.exe') -ArgumentList '-Xmx256m', '-jar', "`"$jar`"" -PassThru -NoNewWindow `
        -RedirectStandardOutput "$work/app.log" -RedirectStandardError "$work/app.err"
    $healthy = Wait-Until { (Get-Health) -eq '{"status":"UP"} 200' } 60
    Add-Check 'packaged application is healthy' $healthy (Get-Health)
    $log = Get-Content -Raw "$work/app.log"
    Add-Check 'second start applies no migration' ($log -match 'is up to date' -and $log -notmatch 'Migrating schema') $log
    Add-Check 'Flyway supports this PostgreSQL version' ($log -match 'PostgreSQL 18' -and $log -notmatch 'newer than this version|not been tested') $log

    $null = Invoke-Compose stop db
    $health = Get-Health
    Add-Check 'health is 503 without details while the database is down' ($health -eq '{"status":"DOWN"} 503') $health
    $null = Invoke-Compose start db
    Add-Check 'application recovers without a restart' (Wait-Until { (Get-Health) -eq '{"status":"UP"} 200' }) (Get-Health)
    Stop-Process -Id $app.Id; $app.WaitForExit()

    $env:CUN_DB_APP_PASSWORD = [guid]::NewGuid().ToString('N')
    $null = Invoke-Compose up -d --force-recreate
    $detected = Wait-Until { (Invoke-Compose logs db) -match 'password authentication failed for user "cun_app"' }
    Add-Check 'password that differs from the volume is detected' $detected
    $env:CUN_DB_APP_PASSWORD = $secrets[2]

    $container = (Invoke-Compose ps -aq db).Trim()
    $text = (Invoke-Compose logs db) + (docker inspect $container | Out-String) + (Get-Content -Raw "$work/app.log", "$work/app.err", "$work/maven.log")
    Add-Check 'no password in logs or container settings' (-not (& $hasSecret $text))
}
finally {
    if ($app -and -not $app.HasExited) { Stop-Process -Id $app.Id }
    # Only this project's containers, network and volume.
    $null = Invoke-Compose down --volumes
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $before[$name]) }
}

$failed = @($results | Where-Object { -not $_ }).Count
Write-Host "$($results.Count) checks, $failed failed.$($failed ? " Logs: $work" : '')"
if (-not $failed) { Remove-Item -Recurse -LiteralPath $work }
exit [int]($failed -gt 0)
