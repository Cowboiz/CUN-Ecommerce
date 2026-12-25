#Requires -Version 7
<#
.SYNOPSIS
    Tests the Compose setup of the database, and the backend on top of it.
.DESCRIPTION
    "mvnw verify" tests the code against a PostgreSQL of its own (Testcontainers). This script tests what that cannot show: the
    Compose files, passwords, port, restart, volume, recovery and cleanup. It also runs the same database tests once against
    the database that Compose has created.

    Copies the infrastructure folder, creates new passwords as the guide describes, and starts its own Compose project with
    a random name, a free port and a new volume. At the end it deletes only that project. The development database and its
    settings files are not used. Needs Docker and an activated window (scripts/activate-dev.ps1).
.PARAMETER Part
    Lifecycle tests only the container and its data, without the backend. It is used by scripts/test-database-failures.ps1
    and does not replace the complete test.
#>
param([ValidateSet('All', 'Lifecycle')] [string] $Part = 'All')

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked below.
$root = Split-Path $PSScriptRoot -Parent
$project = "cun-test-$([guid]::NewGuid().ToString('N'))"
$work = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) $project)
$infrastructure = Join-Path $work 'infrastructure'
$volume = "$($project)_db-data"
$results = [Collections.Generic.List[bool]]::new()
$expectedChecks = $Part -eq 'All' ? 18 : 8
$secrets = [Collections.Generic.List[string]]::new()
$app = $null

function Hide-Secret([string] $Text) {
    foreach ($secret in $secrets) { $Text = $Text.Replace($secret, '***') }
    $Text
}
function Add-Check([string] $Name, [bool] $Passed, [string] $Detail) {
    $results.Add($Passed)
    Write-Host "$($Passed ? 'PASS' : 'FAIL')  $Name"
    if (-not $Passed -and $Detail) { Write-Host "      $(Hide-Secret $Detail)" }
}
# Runs Docker and stops the test when the command fails, so that no later check can pass by accident.
function Invoke-Docker {
    $output = docker @args 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { throw "'docker $args' failed with exit code $LASTEXITCODE. $output" }
    $output.Trim()
}
function Invoke-Compose { Invoke-Docker compose -p $project -f "$infrastructure/compose.yaml" @args }
function Invoke-Sql([string] $Role, [string] $Sql, [string] $Database = 'cun') {
    $command = "PGPASSWORD=`$(cat /run/secrets/db_$($Role)_password) psql -v ON_ERROR_STOP=1 -h 127.0.0.1 -U cun_$Role -d `"`$2`" -qAtc `"`$1`""
    Invoke-Compose exec -T db bash -c $command _ $Sql $Database
}
# Content and write statements of a database, to prove later that nobody changed it. The log also shows statements that
# failed or were undone, which the content does not.
function Get-WriteCount { [regex]::Matches((Invoke-Compose logs db), 'LOG:  (statement|execute [^:]*): ').Count }
function Get-Dump([string] $Database) {
    $command = 'PGPASSWORD=$(cat /run/secrets/db_admin_password) pg_dump --create -h 127.0.0.1 -U cun_admin "$1"'
    (Invoke-Compose exec -T db bash -c $command _ $Database) -replace '(?m)^\\(un)?restrict .*$'
}
function Get-Fingerprint([string] $Database) {
    $null = Invoke-Sql admin "ALTER DATABASE $Database SET log_statement = 'mod'" postgres
    [pscustomobject]@{ Database = $Database; Content = Get-Dump $Database; Writes = Get-WriteCount }
}
# Ends with one harmless write by the test itself: exactly this one must appear, which shows that the log works.
function Test-Unchanged($Fingerprint) {
    $same = (Get-Dump $Fingerprint.Database) -ceq $Fingerprint.Content
    $null = Invoke-Sql admin 'COMMENT ON SCHEMA cun IS NULL' $Fingerprint.Database
    $logged = Wait-Until { (Get-WriteCount) -gt $Fingerprint.Writes } 10
    $null = Invoke-Sql admin "ALTER DATABASE $($Fingerprint.Database) RESET log_statement" postgres
    $same -and $logged -and (Get-WriteCount) -eq $Fingerprint.Writes + 1
}
# Everything that Docker knows by the label of this project, also after a failed cleanup.
function Get-ProjectResource {
    $label = "label=com.docker.compose.project=$project"
    @(Invoke-Docker ps -aq --filter $label) + @(Invoke-Docker volume ls -q --filter $label) + @(Invoke-Docker network ls -q --filter $label) |
        Where-Object { $_ }
}
# Identity and state of the database container and its volume. Stops when they are not exactly the expected ones.
function Get-Database([string] $ExpectedState = 'running') {
    $ids = @((Invoke-Compose ps -aq --no-trunc db) -split '\s+' | Where-Object { $_ })
    if ($ids.Count -ne 1) { throw "Expected one database container, found $($ids.Count)." }
    $container = (Invoke-Docker inspect $ids[0] | ConvertFrom-Json)[0]
    if ($container.State.Status -ne $ExpectedState) { throw "The database container is '$($container.State.Status)', not '$ExpectedState'." }
    if ($ExpectedState -eq 'running' -and $container.State.Health.Status -ne 'healthy') { throw 'The database container is not healthy.' }
    $volumes = @($container.Mounts | Where-Object Type -EQ 'volume')
    if ($volumes.Count -ne 1 -or $volumes[0].Name -ne $volume) { throw "The database must use only the volume $volume, not: $($volumes.Name)" }
    [pscustomobject]@{
        Id = $container.Id
        StartedAt = $container.State.StartedAt
        VolumeCreatedAt = Invoke-Docker volume inspect --format '{{.CreatedAt}}' $volume
    }
}
# An empty variable would still win over the settings files, so a variable without a value is removed.
function Set-EnvironmentValue([string] $Name, [string] $Value) {
    if ($Value) { Set-Item "Env:$Name" $Value } else { Remove-Item "Env:$Name" -ErrorAction Ignore }
}
# Outside the range from which the operating system gives ports to other programs, so nobody takes it before it is used.
function Get-FreePort {
    foreach ($attempt in 1..50) {
        $port = Get-Random -Minimum 20000 -Maximum 32000
        $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
        try { $listener.Start(); return $port } catch [Net.Sockets.SocketException] { } finally { $listener.Stop() }
    }
    throw 'No free port found.'
}
function Set-AppPassword([string] $Password) {
    $file = "$infrastructure/.env.backend"
    (Get-Content $file) -replace '^CUN_DB_APP_PASSWORD=.*', "CUN_DB_APP_PASSWORD=$Password" | Set-Content -Encoding ascii $file
}
function Get-Health { (curl.exe -s -m 15 -w ' %{http_code}' "http://localhost:$appPort/api/actuator/health") -join '' }
function Wait-Until([scriptblock] $Condition, [int] $Seconds = 30) {
    $end = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $end) { if (& $Condition) { return $true }; Start-Sleep -Milliseconds 300 }
    $false
}
# Compares the reports of this run with the test classes tagged "database". Returns what is wrong, or nothing.
function Get-TestProblem {
    $sources = @(Get-ChildItem "$root/backend/src/test/java" -Recurse -Filter *.java | Where-Object { Select-String $_ -Pattern '^@Tag\("database"\)' -Quiet })
    if (-not $sources) { 'No test class is tagged "database".' }
    $reports = @(Get-ChildItem $reportFolder -Filter 'TEST-*.xml' -ErrorAction Ignore)
    if ($reports.Count -ne $sources.Count) { "$($sources.Count) test classes, but $($reports.Count) reports." }
    foreach ($source in $sources) {
        $report = $reports | Where-Object Name -Like "TEST-*.$($source.BaseName).xml"
        if (-not $report) { "$($source.BaseName) did not run."; continue }
        $suite = ([xml](Get-Content -Raw $report)).testsuite
        $script:testCount += [int]$suite.tests
        if ([int]$suite.failures + [int]$suite.errors + [int]$suite.skipped) { "$($source.BaseName): $($suite.failures) failures, $($suite.errors) errors, $($suite.skipped) skipped." }
        $written = [regex]::Matches((Get-Content -Raw $source), '(?s)@(?:Parameterized)?Test\b.*?\bvoid (\w+)\(') | ForEach-Object { $_.Groups[1].Value }
        $executed = $suite.testcase.name -replace '\W.*'
        foreach ($name in $written | Where-Object { $_ -notin $executed }) { "$($source.BaseName).$name did not run." }
    }
}

# Variables of this window would win over the settings files.
$names = @('CUN_DB_ADMIN_PASSWORD', 'CUN_DB_MIGRATION_PASSWORD', 'CUN_DB_APP_PASSWORD', 'CUN_DB_PORT', 'CUN_DB_HOST', 'CUN_TEST_DATABASE_ID', 'SERVER_PORT') +
    @((Get-ChildItem Env:).Name -like 'SPRING_*')
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name); Set-EnvironmentValue $name }

Write-Host "Project $project"
try {
    $null = New-Item -ItemType Directory $infrastructure
    Copy-Item "$root/infrastructure/*.yaml", "$root/infrastructure/postgres" $infrastructure -Recurse
    foreach ($file in '.env', '.env.backend') {
        Get-Content "$root/infrastructure/$file.example" | ForEach-Object {
            if ($_ -match '_PASSWORD=$') { $secrets.Add([guid]::NewGuid().ToString('N')); $_ + $secrets[-1] } else { $_ -replace '^CUN_DB_PORT=.*', "CUN_DB_PORT=$(Get-FreePort)" }
        } | Set-Content -Encoding ascii "$infrastructure/$file"
    }
    $admin = Get-Content -Raw "$infrastructure/.env"
    $backend = ConvertFrom-StringData ((Get-Content "$infrastructure/.env.backend" | Where-Object { $_ -notmatch '^#' }) -join "`n")
    Add-Check 'administrator password is only in the file that the backend does not read' `
        ($secrets.Count -eq 3 -and $admin -match 'CUN_DB_ADMIN_PASSWORD=\w' -and $admin -notmatch '(?m)^CUN_DB_(APP|MIGRATION)' -and "$($backend.Keys)" -notmatch 'ADMIN')

    $config = Invoke-Compose config
    Add-Check 'Compose file is valid and shows no password' ((Hide-Secret $config) -ceq $config) $config

    Set-AppPassword 'short'
    $null = Invoke-Compose up -d
    $refused = Wait-Until { (Invoke-Compose logs db) -match 'CUN_DB_APP_PASSWORD needs at least 16' }
    $logs = Invoke-Compose logs db
    Add-Check 'weak password is refused before the volume is initialised' ($refused -and $logs -notmatch 'initdb') $logs
    Set-AppPassword $backend.CUN_DB_APP_PASSWORD

    # Compose does not notice that only the value of a secret changed.
    try { $null = Invoke-Compose up -d --wait --force-recreate; $first = Get-Database }
    catch { throw "$_`n$(Invoke-Compose logs db)" }
    Add-Check 'PostgreSQL starts and becomes healthy' $true
    $published = Invoke-Compose port db 5432
    Add-Check 'port is open on this computer only' ($published -eq "127.0.0.1:$($backend.CUN_DB_PORT)") $published

    if ($Part -eq 'All') {
        # Only what the backend needs. The administrator password is not among it.
        foreach ($entry in $backend.GetEnumerator()) { Set-EnvironmentValue $entry.Key $entry.Value }
        $env:CUN_DB_HOST = 'localhost'
        $reportFolder = "$root/backend/target/failsafe-reports"

        # At this point the database is as ordinary as the development database: without a mark and not yet migrated.
        $ordinary = Get-Fingerprint cun
        Push-Location "$root/backend"
        try { ./mvnw.cmd -B -ntp -Pdatabase verify *> "$work/direct.log"; $code = $LASTEXITCODE } finally { Pop-Location }
        $refused = Select-String "$reportFolder/TEST-*.DatabaseFoundationTests.xml" -Pattern 'Database test refused: CUN_TEST_DATABASE_ID is missing' -Quiet
        $unchanged = Test-Unchanged $ordinary
        Add-Check 'Maven without this script is refused and changes nothing' ($code -ne 0 -and $refused -and $unchanged) `
            "exit code $code, refused by the guard: $refused, database unchanged: $unchanged"

        # The database that the tests must never reach. The file explains it.
        $null = Invoke-Sql admin 'CREATE DATABASE control' postgres
        $null = Invoke-Sql admin (Get-Content -Raw "$root/backend/src/test/resources/control-database.sql") control
        $control = Get-Fingerprint control

        # The mark goes in through the container of this project, never through an address. TestDatabaseGuard compares it.
        $identifier = [guid]::NewGuid().ToString('N')
        $null = Invoke-Sql admin "COMMENT ON DATABASE cun IS 'cun-test:$identifier'"
        $env:CUN_TEST_DATABASE_ID = $identifier

        if (Test-Path $reportFolder) { Remove-Item "$reportFolder/TEST-*.xml" }
        $testCount = 0
        Push-Location "$root/backend"
        try { ./mvnw.cmd -B -ntp -Pdatabase verify *> "$work/maven.log"; $code = $LASTEXITCODE } finally { Pop-Location }
        $problems = @(Get-TestProblem)
        if ($code -ne 0) { $problems += @("Maven: exit code $code.") + (Select-String "$work/maven.log" -Pattern '\[ERROR\]' | Select-Object -First 15 | ForEach-Object Line) }
        Add-Check "migration, privilege and Hibernate tests ($testCount run)" (-not $problems) ($problems -join "`n      ")
        Add-Check 'database without the mark is unchanged' (Test-Unchanged $control)
        if ($code -ne 0) { throw 'The build failed, so there is no current application to run.' }
    }

    $null = Invoke-Sql migration "CREATE TABLE probe AS SELECT 'kept' AS value"
    $null = Invoke-Compose restart db
    $null = Invoke-Compose up -d --wait
    $restarted = Get-Database
    $value = Invoke-Sql migration 'SELECT value FROM probe'
    Add-Check 'data survives a restart of the same container' `
        ($value -eq 'kept' -and $restarted.Id -eq $first.Id -and $restarted.StartedAt -ne $first.StartedAt) "value '$value', $first, $restarted"

    $null = Invoke-Compose down
    if (Invoke-Docker ps -aq --no-trunc --filter "id=$($first.Id)") { throw 'The old container still exists.' }
    $null = Invoke-Compose up -d --wait
    $recreated = Get-Database
    $value = Invoke-Sql migration 'SELECT value FROM probe'
    Add-Check 'data survives in the same volume with a new container' `
        ($value -eq 'kept' -and $recreated.Id -ne $first.Id -and $recreated.VolumeCreatedAt -eq $first.VolumeCreatedAt) "value '$value', $first, $recreated"

    if ($Part -eq 'All') {
        $jar = Get-ChildItem "$root/backend/target/cun-backend-*.jar" | Select-Object -First 1
        $appPort = $env:SERVER_PORT = Get-FreePort
        $app = Start-Process (Join-Path $env:JAVA_HOME 'bin/java.exe') -ArgumentList '-Xmx256m', '-jar', "`"$jar`"" -PassThru -NoNewWindow `
            -RedirectStandardOutput "$work/app.log" -RedirectStandardError "$work/app.err"
        # The variables would win over the files that the next steps change.
        foreach ($name in $names) { Set-EnvironmentValue $name }
        $healthy = Wait-Until { (Get-Health) -eq '{"status":"UP"} 200' } 60
        Add-Check 'packaged application is healthy' $healthy (Get-Health)
        $log = Get-Content -Raw "$work/app.log"
        Add-Check 'second start applies no migration' ($log -match 'is up to date' -and $log -notmatch 'Migrating schema') $log
        Add-Check 'Flyway supports this PostgreSQL version' ($log -match 'PostgreSQL 18' -and $log -notmatch 'newer than this version|not been tested') $log

        $null = Invoke-Compose stop db
        $null = Get-Database exited
        $health = Get-Health
        Add-Check 'health is 503 without details while the database is down' ($health -eq '{"status":"DOWN"} 503') $health
        $null = Invoke-Compose start db
        Add-Check 'application recovers without a restart' (Wait-Until { (Get-Health) -eq '{"status":"UP"} 200' }) (Get-Health)
        Stop-Process -Id $app.Id; $app.WaitForExit()

        $secrets.Add([guid]::NewGuid().ToString('N'))
        Set-AppPassword $secrets[-1]
        $null = Invoke-Compose up -d --force-recreate
        $detected = Wait-Until { (Invoke-Compose logs db) -match 'password authentication failed for user "cun_app"' }
        Add-Check 'password that differs from the volume is detected' $detected

        $text = (Invoke-Compose logs db) + (Invoke-Docker inspect (Invoke-Compose ps -aq db)) + (Get-Content -Raw "$work/app.log", "$work/app.err", "$work/maven.log", "$work/direct.log")
        Add-Check 'no password in logs or container settings' ((Hide-Secret $text) -ceq $text)
    }
}
catch { Add-Check 'test ran to the end' $false "$_" }
finally {
    if ($app -and -not $app.HasExited) { Stop-Process -Id $app.Id }
    # Only this project's containers, network and volume.
    $problem = ''
    try { $null = Invoke-Compose down --volumes } catch { $problem = "$_" }
    try { $left = @(Get-ProjectResource) } catch { $left = @('unknown'); $problem += "$_" }
    Add-Check 'cleanup removed everything this test created' (-not $problem -and -not $left) `
        "Left: $left. Remove it with: docker compose -p $project down --volumes`n      $problem"
    foreach ($name in $names) { Set-EnvironmentValue $name $before[$name] }
    Remove-Item -Recurse -LiteralPath $infrastructure # Contains the passwords of the test.
}

$failed = @($results | Where-Object { -not $_ }).Count
if (-not $failed -and $results.Count -ne $expectedChecks) { Write-Host "FAIL  expected $expectedChecks checks"; $failed = 1 }
Write-Host "$($results.Count) checks, $failed failed.$($failed ? " Logs: $work" : '')"
if (-not $failed) { Remove-Item -Recurse -LiteralPath $work }
exit [int]($failed -gt 0)
