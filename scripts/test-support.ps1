# Shared by test-database.ps1 and test-stack.ps1, which load it with ". file". They define $root, $project, $infrastructure,
# $results and $secrets first. They run on Windows and Linux.

$curl = (Get-Command curl -CommandType Application)[0].Source

function Hide-Secret([string] $Text) {
    foreach ($secret in $secrets) { $Text = $Text.Replace($secret, '***') }
    $Text
}
# Also values that the test does not know yet, because the failing step was the one that should tell it: a hash, a cookie, a link
# and the code for the first admin, which is a number with eight digits.
function Format-Detail([string] $Text) {
    (Hide-Secret $Text) -replace '\$2a\$\S+|(?<=(SESSION|XSRF-TOKEN|token)=)[\w-]{20,}|(?<!\d)\d{8}(?!\d)', '***'
}
function Add-Check([string] $Name, [bool] $Passed, [string] $Detail) {
    $results.Add($Passed)
    Write-Host "$($Passed ? 'PASS' : 'FAIL')  $Name"
    if (-not $Passed -and $Detail) { Write-Host "      $(Format-Detail $Detail)" }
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
# Everything that Docker knows by the label of this project, also after a failed cleanup.
function Get-ProjectResource {
    $label = "label=com.docker.compose.project=$project"
    @(Invoke-Docker ps -aq --filter $label) + @(Invoke-Docker volume ls -q --filter $label) + @(Invoke-Docker network ls -q --filter $label) |
        Where-Object { $_ }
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
function Wait-Until([scriptblock] $Condition, [int] $Seconds = 30) {
    $end = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $end) { if (& $Condition) { return $true }; Start-Sleep -Milliseconds 300 }
    $false
}
# Creates the settings files as infrastructure/README.md describes, with new passwords and free ports.
function New-Settings {
    foreach ($file in '.env', '.env.backend') {
        Get-Content "$root/infrastructure/$file.example" | ForEach-Object {
            if ($_ -match '_PASSWORD=$') { $secrets.Add([guid]::NewGuid().ToString('N')); $_ + $secrets[-1] }
            elseif ($_ -eq 'CUN_PROJECT=') { $_ + $project }
            elseif ($_ -match '^(CUN_\w+_PORT)=') { "$($Matches[1])=$(Get-FreePort)" }
            else { $_ }
        } | Set-Content -Encoding ascii "$infrastructure/$file"
    }
    Set-Content -Encoding utf8 "$infrastructure/.env.workspace-$project" "# $infrastructure"
}
# Variables of this window that would win over the settings files.
function Get-SettingName {
    @('CUN_DB_ADMIN_PASSWORD', 'CUN_DB_MIGRATION_PASSWORD', 'CUN_DB_APP_PASSWORD', 'CUN_DB_PORT', 'CUN_DB_HOST', 'CUN_WEB_PORT', 'CUN_SMTP_HOST', 'CUN_SMTP_PORT', 'CUN_MAIL_PORT', 'CUN_MAIL_FROM', 'CUN_SITE_URL', 'CUN_TEST_DATABASE_ID', 'SERVER_PORT', 'CUN_PROJECT', 'COMPOSE_PROJECT_NAME') +
        @((Get-ChildItem Env:).Name -like 'SPRING_*')
}
