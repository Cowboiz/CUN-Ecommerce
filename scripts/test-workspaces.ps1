#Requires -Version 7
<#
.SYNOPSIS
    Tests that copies of the repository on one computer never share containers or data.
.DESCRIPTION
    Creates copies as Git would, with projects of random names, small databases and free ports, and deletes them at the end. Never uses the
    project "cun", this copy or its settings files. Needs Docker and Git; takes about a minute.
#>
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked below.
$root = Split-Path $PSScriptRoot -Parent
$results = [Collections.Generic.List[bool]]::new()
$secrets = [Collections.Generic.List[string]]::new()
$expectedChecks = 21
$run = [guid]::NewGuid().ToString('N').Substring(0, 12)
$work = (New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) "cun-workspaces-$run")).FullName
$legacy = "cun-legacy-$run"
$projects = [Collections.Generic.List[string]]::new()
$projects.Add($legacy)
$pwsh = (Get-Process -Id $PID).Path
. "$PSScriptRoot/test-support.ps1"

# Only the files that Git knows, as after "git clone".
$list = git -C $root -c core.quotepath=off ls-files --cached --others --exclude-standard -- infrastructure scripts | Sort-Object -Unique | Where-Object { Test-Path -LiteralPath "$root/$_" }
if ($LASTEXITCODE -ne 0 -or -not $list) { throw 'Git did not list the files.' }
function New-Copy([string] $Name) {
    foreach ($file in $list) {
        $null = New-Item -ItemType Directory -Force (Split-Path "$work/$Name/$file")
        Copy-Item -LiteralPath "$root/$file" "$work/$Name/$file"
    }
}
# Runs a program with extra variables and returns its exit code and output.
function Invoke-Program([hashtable] $Variables, [string] $Program, [string[]] $Arguments) {
    try {
        foreach ($name in $Variables.Keys) { Set-Item "Env:$name" $Variables[$name] }
        $output = & $Program @Arguments 2>&1 | Out-String
        [pscustomobject]@{ Code = $LASTEXITCODE; Output = $output }
    }
    finally { foreach ($name in $Variables.Keys) { Remove-Item "Env:$name" } }
}
function Invoke-CopyScript([string] $Copy, [string] $Script, [string[]] $Arguments = @(), [hashtable] $Variables = @{}) {
    Invoke-Program $Variables $pwsh (@('-NoProfile', '-NonInteractive', '-File', "$work/$Copy/scripts/$Script.ps1") + $Arguments)
}
function Invoke-CopyCompose([string] $Copy, [string[]] $Arguments, [hashtable] $Variables = @{}) {
    Invoke-Program $Variables docker (@('compose', '-f', "$work/$Copy/infrastructure/compose.yaml") + $Arguments)
}
function Start-Copy([string] $Copy) {
    $answer = Invoke-CopyCompose $Copy @('up', '-d', '--wait', 'db')
    if ($answer.Code -ne 0) { throw "Copy $Copy did not start. $($answer.Output)" }
}
function Invoke-CopySql([string] $Copy, [string] $Sql) {
    $command = 'PGPASSWORD=$(cat /run/secrets/db_admin_password) psql -v ON_ERROR_STOP=1 -h 127.0.0.1 -U cun_admin cun -qAtc "$1"'
    $answer = Invoke-CopyCompose $Copy @('exec', '-T', 'db', 'bash', '-c', $command, '_', $Sql)
    if ($answer.Code -ne 0) { throw "SQL failed in copy $Copy. $($answer.Output)" }
    $answer.Output.Trim()
}
function Set-Sentinel([string] $Copy) { $null = Invoke-CopySql $Copy "CREATE TABLE sentinel (value text); INSERT INTO sentinel VALUES ('data of $Copy')" }
function Test-Sentinel([string] $Copy) { (Invoke-CopySql $Copy 'SELECT value FROM sentinel') -eq "data of $Copy" }
function Set-Setting([string] $Copy, [string] $File, [string] $Name, [string] $Value) {
    $path = "$work/$Copy/infrastructure/$File"
    (Get-Content $path) -replace "^$Name=.*", "$Name=$Value" | Set-Content -Encoding ascii $path
}
function Get-Project([string] $Copy) { ((Get-Content "$work/$Copy/infrastructure/.env") -match '^CUN_PROJECT=') -replace '^CUN_PROJECT=' }
function Get-SettingsHash([string] $Copy) { (Get-ChildItem "$work/$Copy/infrastructure" -Filter '.env*' -Force | Get-FileHash).Hash -join ' ' }
function Get-Volume([string] $Project) { docker volume inspect --format '{{.Name}} {{.CreatedAt}}' "$($Project)_db-data" 2>$null }
function Get-ContainerId([string] $Project) { "$(docker ps -q --no-trunc --filter "label=com.docker.compose.project=$Project")" }
# Settings as every copy had them until M1-09: a fixed project and no identity.
function Set-FormerLayout([string] $Copy, [string] $Name) {
    $file = "$work/$Copy/infrastructure/compose.yaml"
    $new = [IO.File]::ReadAllText($file)
    $old = $new -replace '(?m)^name: .*$', "name: $Name" -replace '(?m)env_file: \[.*\]$', 'env_file: .env.backend'
    if ($old -match 'CUN_PROJECT|COMPOSE_PROJECT_NAME') { throw 'The former layout could not be restored.' }
    [IO.File]::WriteAllText($file, $old)
}

$names = Get-SettingName
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name); Set-EnvironmentValue $name }

try {
    'first', 'second', 'former' | ForEach-Object { New-Copy $_ }

    # Before the settings exist.
    $answers = @('up', '-d', 'db'), @('down', '--volumes') | ForEach-Object { Invoke-CopyCompose 'first' $_ }
    Add-Check 'copy without identity: Compose refuses and names the script' (-not ($answers | Where-Object { $_.Code -eq 0 -or $_.Output -notmatch 'no identity yet.*init-workspace' })) "$($answers.Output)"
    $answer = Invoke-CopyScript 'first' 'reset-database' @('-ConfirmProject', $legacy)
    Add-Check 'copy without identity: reset is refused' ($answer.Code -eq 1 -and $answer.Output -match 'no identity') $answer.Output

    foreach ($copy in 'first', 'second') {
        $answer = Invoke-CopyScript $copy 'init-workspace'
        $name = Get-Project $copy
        # Nothing below may ever touch a project that this test did not create.
        if ($answer.Code -ne 0 -or $name -notmatch '^cun-[0-9a-f]{12}$') { throw "init-workspace.ps1 failed. $($answer.Output)" }
        $projects.Add($name)
        Set-Setting $copy '.env.backend' 'CUN_DB_PORT' (Get-FreePort)
    }
    $first, $second = $projects[1..2]
    Add-Check 'two new copies get different projects and passwords' ($first -ne $second -and -not (Compare-Object -IncludeEqual -ExcludeDifferent (Get-Content "$work/first/infrastructure/.env*" -Force | Where-Object { $_ -match 'PASSWORD=.' }) (Get-Content "$work/second/infrastructure/.env*" -Force | Where-Object { $_ -match 'PASSWORD=.' })))
    $hash = Get-SettingsHash 'first'
    $answer = Invoke-CopyScript 'first' 'init-workspace'
    Add-Check 'init a second time changes nothing' ($answer.Code -eq 0 -and (Get-SettingsHash 'first') -eq $hash) $answer.Output

    Start-Copy 'first'; Start-Copy 'second'
    Set-Sentinel 'first'; Set-Sentinel 'second'
    $volumes = $first, $second | ForEach-Object { Get-Volume $_ }
    Add-Check 'both run at the same time with their own volume and data' ($volumes.Count -eq 2 -and $volumes[0] -ne $volumes[1] -and (Test-Sentinel 'first') -and (Test-Sentinel 'second')) "$volumes"
    $container = Get-ContainerId $first

    # A new window knows only the files.
    $answer = Invoke-Program @{} $pwsh @('-NoProfile', '-Command', "docker compose -f '$work/second/infrastructure/compose.yaml' config --format json")
    Add-Check 'a new window finds the same project' (($answer.Output | ConvertFrom-Json).name -eq $second) $answer.Output

    # Names that win over .env. "down" with COMPOSE_PROJECT_NAME is missing here: Compose ignores the refused configuration then and
    # deletes the named project. No file can prevent that, so the guide never uses it and reset-database.ps1 refuses (below).
    $attempts = @(
        Invoke-CopyCompose 'second' @('down', '--volumes') @{ CUN_PROJECT = $first }
        Invoke-CopyCompose 'second' @('-p', $first, 'down', '--volumes')
        Invoke-CopyCompose 'second' @('up', '-d', 'db') @{ COMPOSE_PROJECT_NAME = $first }
    )
    Add-Check 'name of the other copy in a variable or -p: Compose refuses, nothing changes' (-not ($attempts | Where-Object { $_.Code -eq 0 -or $_.Output -notmatch "\.env\.workspace-$first" }) -and (Get-ContainerId $first) -eq $container -and (Test-Sentinel 'first')) "$($attempts.Output)"

    $answer = Invoke-CopyCompose 'second' @('down')
    Add-Check 'stopping one copy keeps its volume and does not stop the other' ($answer.Code -eq 0 -and -not (Get-ContainerId $second) -and (Get-Volume $second) -eq $volumes[1] -and (Get-ContainerId $first) -eq $container) $answer.Output
    Start-Copy 'second'
    Add-Check 'data is there after the next start' (Test-Sentinel 'second')

    $port = { param($copy) ((Get-Content "$work/$copy/infrastructure/.env.backend") -match '^CUN_DB_PORT=') -replace '\D' }
    $own = & $port 'second'
    $null = Invoke-CopyCompose 'second' @('down')
    Set-Setting 'second' '.env.backend' 'CUN_DB_PORT' (& $port 'first')
    $answer = Invoke-CopyCompose 'second' @('up', '-d', '--wait', 'db')
    Add-Check 'used port: clear error, the other copy keeps running' ($answer.Code -ne 0 -and $answer.Output -match "$(& $port 'first')" -and $answer.Output -match 'port is already allocated|address already in use|ports are not available' -and (Get-ContainerId $first) -eq $container) $answer.Output
    Set-Setting 'second' '.env.backend' 'CUN_DB_PORT' $own
    Start-Copy 'second'
    Add-Check 'after the port is corrected the data is there' (Test-Sentinel 'second')

    # Reset. Each attempt must leave both databases as they are.
    $attempts = @(
        Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $first)
        Invoke-CopyScript 'second' 'reset-database' # No answer is possible.
        Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $first) @{ COMPOSE_PROJECT_NAME = $first }
        Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $second) @{ COMPOSE_PROJECT_NAME = $first }
        Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $first) @{ CUN_PROJECT = $first }
    )
    Add-Check 'reset with a wrong or missing confirmation, or a foreign name in the window, is refused' (-not ($attempts | Where-Object Code -EQ 0) -and (Test-Sentinel 'first') -and (Test-Sentinel 'second')) "$($attempts.Output)"

    # Settings of the second copy that name the first one, as after a careless edit.
    Set-Setting 'second' '.env' 'CUN_PROJECT' $first
    $attempts = @(Invoke-CopyCompose 'second' @('down', '--volumes'); Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $first))
    Add-Check 'project of the other copy written into .env: Compose and reset refuse' (-not ($attempts | Where-Object Code -EQ 0) -and (Get-ContainerId $first) -eq $container -and (Test-Sentinel 'first')) "$($attempts.Output)"
    Set-Setting 'second' '.env' 'CUN_PROJECT' $second

    # The first copy again, with its settings, in another folder.
    New-Copy 'copied'
    Copy-Item "$work/first/infrastructure/.env*" "$work/copied/infrastructure" -Force
    $attempts = @(Invoke-CopyScript 'copied' 'reset-database' @('-ConfirmProject', $first); Invoke-CopyScript 'copied' 'init-workspace')
    Add-Check 'copied folder: reset and init are refused' (-not ($attempts | Where-Object { $_.Code -ne 1 -or $_.Output -notmatch 'belongs to another folder' }) -and (Test-Sentinel 'first')) "$($attempts.Output)"
    $attempts = @(Invoke-CopyScript 'copied' 'init-workspace' @('-ExistingProject', $first))
    Set-Content -Encoding utf8 "$work/copied/infrastructure/.env.workspace-$first" "# $([IO.Path]::GetFullPath("$work/copied/infrastructure"))"
    $attempts += Invoke-CopyScript 'copied' 'reset-database' @('-ConfirmProject', $first)
    Add-Check 'folder that claims the project of running containers is refused' (-not ($attempts | Where-Object { $_.Code -ne 1 -or $_.Output -notmatch 'Another folder uses this project' }) -and (Test-Sentinel 'first')) "$($attempts.Output)"

    $answer = Invoke-CopyScript 'second' 'reset-database' @('-ConfirmProject', $second)
    Add-Check 'reset deletes the volume of this copy only' ($answer.Code -eq 0 -and -not (Get-Volume $second) -and (Get-Volume $first) -eq $volumes[0] -and (Get-ContainerId $first) -eq $container -and (Test-Sentinel 'first')) $answer.Output
    Start-Copy 'second'
    Add-Check 'the next start creates an empty database' ((Invoke-CopySql 'second' "SELECT to_regclass('sentinel') IS NULL") -eq 't')

    # A copy that was set up before M1-09, with a disposable name in the place of "cun".
    $current = [IO.File]::ReadAllText("$work/former/infrastructure/compose.yaml")
    Set-FormerLayout 'former' $legacy
    New-Copy 'neighbour'; Set-FormerLayout 'neighbour' $legacy
    foreach ($copy in 'former', 'neighbour') {
        foreach ($file in '.env', '.env.backend') {
            Get-Content "$root/infrastructure/$file.example" | Where-Object { $_ -notmatch 'CUN_PROJECT' } | ForEach-Object { $_ -match '_PASSWORD=$' ? $_ + [guid]::NewGuid().ToString('N') : $_ } | Set-Content -Encoding ascii "$work/$copy/infrastructure/$file"
        }
        Set-Setting $copy '.env.backend' 'CUN_DB_PORT' (Get-FreePort)
    }
    $shared = 'former', 'neighbour' | ForEach-Object { ((Invoke-CopyCompose $_ @('config', '--format', 'json')).Output | ConvertFrom-Json).volumes.'db-data'.name }
    Add-Check 'control: with the former layout two copies really share one volume' ($shared.Count -eq 2 -and $shared[0] -eq "$($legacy)_db-data" -and $shared[0] -eq $shared[1]) "$shared"

    Start-Copy 'former'; Set-Sentinel 'former'; $null = Invoke-CopyCompose 'former' @('down')
    $volume = Get-Volume $legacy
    [IO.File]::WriteAllText("$work/former/infrastructure/compose.yaml", $current)
    $hash = Get-SettingsHash 'former'
    $attempts = @(Invoke-CopyCompose 'former' @('up', '-d', 'db'); Invoke-CopyScript 'former' 'init-workspace'; Invoke-CopyScript 'former' 'init-workspace' @('-ExistingProject', "$legacy-wrong"))
    Add-Check 'former copy: nothing is guessed or changed before the owner decides' (-not ($attempts | Where-Object Code -EQ 0) -and (Get-SettingsHash 'former') -eq $hash -and (Get-Volume $legacy) -eq $volume) "$($attempts.Output)"
    $passwords = Get-Content "$work/former/infrastructure/.env*" -Force | Where-Object { $_ -match 'PASSWORD=' }
    $answer = Invoke-CopyScript 'former' 'init-workspace' @('-ExistingProject', $legacy)
    $same = "$passwords" -ceq "$(Get-Content "$work/former/infrastructure/.env*" -Force | Where-Object { $_ -match 'PASSWORD=' })"
    Start-Copy 'former'
    Add-Check 'former copy: keeps its project, passwords, volume and data' ($answer.Code -eq 0 -and $same -and (Get-Volume $legacy) -eq $volume -and (Test-Sentinel 'former')) $answer.Output
}
catch { Add-Check 'test ran to the end' $false "$_`n$($_.ScriptStackTrace)" }
finally {
    # Only the projects with the random names of this run.
    foreach ($name in $projects) {
        docker ps -aq --filter "label=com.docker.compose.project=$name" | ForEach-Object { $null = docker rm -f $_ 2>&1 }
        docker volume ls -q --filter "label=com.docker.compose.project=$name" | ForEach-Object { $null = docker volume rm $_ 2>&1 }
        docker network ls -q --filter "label=com.docker.compose.project=$name" | ForEach-Object { $null = docker network rm $_ 2>&1 }
    }
    $left = foreach ($project in $projects) { Get-ProjectResource }
    Add-Check 'cleanup removed everything this test created' (-not $left) "Left: $left"
    Remove-Item -Recurse -Force $work
    foreach ($name in $names) { Set-EnvironmentValue $name $before[$name] }
}

$failed = @($results | Where-Object { -not $_ }).Count
if ($results.Count -ne $expectedChecks) { Write-Host "Expected $expectedChecks checks, but $($results.Count) ran."; $failed++ }
Write-Host "$($results.Count) checks, $failed failed."
exit ($failed ? 1 : 0)
