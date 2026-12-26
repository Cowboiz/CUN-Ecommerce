#Requires -Version 7.0
<#
.SYNOPSIS
  Tests activate-dev.ps1 on this computer in Windows PowerShell 5.1 and PowerShell 7.
.DESCRIPTION
  Needs a working scripts/dev-env.local.psd1. Every case runs in its own process, whose environment is rebuilt from the
  registry like a newly opened window. Nothing is installed; global settings are compared before and after.
.EXAMPLE
  pwsh -File scripts/test-activate-dev.ps1
#>
[CmdletBinding()]
param([int] $Parallel = 4)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$nodeVersion = (Get-Content (Join-Path $root '.node-version') -TotalCount 1).Trim()
$settings = Import-PowerShellDataFile (Join-Path $PSScriptRoot 'dev-env.local.psd1')
$temp = Join-Path ([IO.Path]::GetTempPath()) "cun env test $PID"   # contains spaces on purpose

function Get-GlobalState {
    $state = foreach ($scope in 'Machine', 'User') {
        $all = [Environment]::GetEnvironmentVariables($scope)
        $all.Keys | Sort-Object | ForEach-Object { "$scope $_=$($all[$_])" }
    }
    $npmrc = Join-Path $HOME '.npmrc'
    if (Test-Path $npmrc) { $state += "npmrc $((Get-FileHash $npmrc).Hash)" }
    return $state
}

# Copies of the script in a folder with spaces: no settings; settings that contain code; another required Java version.
$script = Get-Content (Join-Path $PSScriptRoot 'activate-dev.ps1') -Raw
foreach ($name in 'plain', 'code', 'java') {
    New-Item -ItemType Directory -Force (Join-Path $temp "$name\scripts") | Out-Null
    Set-Content (Join-Path $temp "$name\.node-version") $nodeVersion
    Set-Content (Join-Path $temp "$name\scripts\activate-dev.ps1") $script
}
Set-Content (Join-Path $temp 'code\scripts\dev-env.local.psd1') "@{ JavaHome = `$(New-Item '$temp\executed') }"
$otherJava = $script -replace '\$requiredJavaMajor = \d+', '$requiredJavaMajor = 99'
if ($otherJava -eq $script) { throw 'The test could not change the required Java version.' }
Set-Content (Join-Path $temp 'java\scripts\activate-dev.ps1') $otherJava

$prelude = @'
$main = '{main}'; $temp = '{temp}'
function Use-LocalSettings {
    $env:CUN_JAVA_HOME = '{java}'; $env:CUN_FNM_EXE = '{fnmExe}'; $env:CUN_FNM_DIR = '{fnmDir}'
}
function Invoke-Activation([string] $File = $main) { try { . $File } catch { "ERROR $_" } }
function Show-Tools { "TOOLS $(javac --version) | $((java --version)[0]) | node $(node -v) | home $env:JAVA_HOME" }
function Get-State {
    $vars = Get-ChildItem env: | Where-Object Name -match '^(FNM_|MAVEN|JAVA_)' | ForEach-Object { "$($_.Name)=$($_.Value)" }
    "node $(node -v) | $($vars -join ';') | $env:Path"
}
function Test-Restored([string] $Before) { "RESTORED $($Before -eq (Get-State))" }
# A window that uses another Node.js through fnm, as a different project would.
function Use-OtherNode {
    $env:FNM_DIR = '{fnmDir}'
    & '{fnmExe}' env --shell powershell | Out-String | Invoke-Expression
    & '{fnmExe}' use system | Out-Null
}
# "fnm use" replaces the link, so its creation time shows any change, even one that was undone.
function Get-Link { $link = Get-Item -LiteralPath $env:FNM_MULTISHELL_PATH -Force; "$($link.CreationTimeUtc.Ticks) $($link.Target)" }
function Invoke-Child([string] $Command) {
    $file = Join-Path $temp "$([guid]::NewGuid()).ps1"
    Set-Content -LiteralPath $file ('$main = ''' + $main + '''; ' + $Command)
    & (Get-Process -Id $PID).Path -NoProfile -NonInteractive -File $file
    "CHILDEXIT $LASTEXITCODE"
}
'@
$prelude = $prelude.Replace('{main}', (Join-Path $PSScriptRoot 'activate-dev.ps1')).Replace('{temp}', $temp).
    Replace('{java}', $settings.JavaHome).Replace('{fnmExe}', $settings.FnmExe).Replace('{fnmDir}', $settings.FnmDir)

$node = [regex]::Escape($nodeVersion)
$otherNode = "v(?!$node)\d"
$active = "(?m)^TOOLS javac 21\..*openjdk 21\..*node v$([regex]::Escape($nodeVersion)) .*home $([regex]::Escape($settings.JavaHome))"
$expectedArgs = '-B -Dmaven.repo.local=X:\old'
if ($settings.MavenCache) { $expectedArgs = "-B -Dmaven.repo.local=$(Join-Path $settings.MavenCache 'repository')" }
$retry = 'Remove-Item env:CUN_*; Invoke-Activation; Show-Tools'
$cases = @(
    @{ Name = 'activates Java and Node.js, leaks no variables'
        Run = '$ErrorActionPreference = "Continue"; $cache = npm config get cache; . $main; Show-Tools
            "CACHE $($cache -eq (npm config get cache))"; "LEAK [$((Get-Variable requiredJavaMajor, javaHome, before -ErrorAction Ignore).Name)] $ErrorActionPreference"'
        Expect = $active, 'CACHE True', 'LEAK \[\] Continue' }
    @{ Name = 'three runs give the same PATH'
        Run = '. $main; $first = $env:Path; . $main; . $main; "SAME $($first -eq $env:Path)"; Show-Tools'
        Expect = 'SAME True', $active }
    @{ Name = 'keeps other MAVEN_ARGS and works from another folder'
        Run = '$env:MAVEN_ARGS = "-B -Dmaven.repo.local=X:\old"; Set-Location $env:SystemRoot; . $main; Show-Tools; "ARGS $env:MAVEN_ARGS"'
        Expect = $active, "(?m)^ARGS $([regex]::Escape($expectedArgs))\s*$" }
    @{ Name = 'removes Compose project names from the window'
        Run = '$env:COMPOSE_PROJECT_NAME = "cun-other"; $env:CUN_PROJECT = "cun-other"; . $main; "NAMES [$env:COMPOSE_PROJECT_NAME$env:CUN_PROJECT]"; Show-Tools'
        Expect = 'NAMES \[\]', $active }
    @{ Name = 'failed activation keeps Compose project names'
        Run = '$env:COMPOSE_PROJECT_NAME = "cun-other"; $env:CUN_MAVEN_CACHE = "$temp\cache"; Invoke-Activation; "NAMES [$env:COMPOSE_PROJECT_NAME]"'
        Expect = 'ERROR ', 'NAMES \[cun-other\]' }
    @{ Name = 'wrong Java version is refused, then retry works'
        Run = '$s = Get-State; Use-LocalSettings; Invoke-Activation "$temp\java\scripts\activate-dev.ps1"; Test-Restored $s; ' + $retry
        Expect = 'ERROR .*needs Java 99, but', 'RESTORED True', $active }
    @{ Name = 'missing JDK is refused, then retry works'
        Run = '$s = Get-State; $env:CUN_JAVA_HOME = "$temp\none"; Invoke-Activation; Test-Restored $s; ' + $retry
        Expect = 'ERROR .*Not found: .*java\.exe', 'RESTORED True', $active }
    @{ Name = 'missing fnm is refused, then retry works'
        Run = '$s = Get-State; $env:CUN_FNM_EXE = "$temp\fnm.exe"; Invoke-Activation; Test-Restored $s; ' + $retry
        Expect = 'ERROR .*fnm not found', 'RESTORED True', $active }
    @{ Name = 'late failure restores the window, then retry works'
        Run = '$s = Get-State; $env:CUN_MAVEN_CACHE = "$temp\cache"; Invoke-Activation; Test-Restored $s; ' + $retry
        Expect = 'ERROR .*must not contain spaces', 'RESTORED True', $active }
    @{ Name = 'late failure restores another Node.js selected through fnm'
        Run = 'Use-OtherNode; $s = Get-State; "BEFORE $(node -v)"; $env:CUN_MAVEN_CACHE = "$temp\cache"; Invoke-Activation; "AFTER $(node -v)"; Test-Restored $s'
        Expect = "BEFORE v(?!$([regex]::Escape($nodeVersion)))", 'ERROR ', 'RESTORED True' }
    @{ Name = 'late failure in an active window restores the Node.js chosen there'
        Run = '. $main; & "{fnmExe}" use system | Out-Null; $s = Get-State; "BEFORE $(node -v)"
            $env:CUN_MAVEN_CACHE = "$temp\cache"; Invoke-Activation; Test-Restored $s'
        Expect = "BEFORE $otherNode", 'ERROR ', 'RESTORED True' }
    @{ Name = 'child process does not change Node.js of a parent that uses fnm'
        Run = 'Use-OtherNode; $s = Get-State; $link = Get-Link; Invoke-Child ''. $main; "CHILD $(node -v)"''
            "PARENT $(node -v)"; "UNTOUCHED $($link -eq (Get-Link))"; Test-Restored $s'
        Expect = "CHILD v$node", 'CHILDEXIT 0', "PARENT $otherNode", 'UNTOUCHED True', 'RESTORED True' }
    @{ Name = 'child process of an active window gets its own link'
        Run = '. $main; $s = Get-State; $link = Get-Link; "OWN $env:FNM_MULTISHELL_PATH"
            Invoke-Child ''$parent = $env:FNM_MULTISHELL_PATH; . $main; "SEPARATE $($parent -ne $env:FNM_MULTISHELL_PATH)"
                "OLDINPATH $(($env:Path -split ";") -contains $parent)"; & "{fnmExe}" use system | Out-Null; "CHILD $(node -v)"''
            "PARENT $(node -v)"; "UNTOUCHED $($link -eq (Get-Link))"; Test-Restored $s'
        Expect = 'SEPARATE True', 'OLDINPATH False', "CHILD $otherNode", "PARENT v$node", 'UNTOUCHED True', 'RESTORED True' }
    @{ Name = 'failed activation in a child process never touches the parent'
        Run = 'Use-OtherNode; $s = Get-State; $link = Get-Link; $env:CUN_MAVEN_CACHE = "$temp\cache"
            Invoke-Child ''try { . $main } catch { "ERROR $_" }''; Remove-Item env:CUN_MAVEN_CACHE; "UNTOUCHED $($link -eq (Get-Link))"; Test-Restored $s'
        Expect = 'ERROR .*must not contain spaces', 'UNTOUCHED True', 'RESTORED True' }
    @{ Name = 'npm belongs to the selected Node.js'
        Run = '. $main; $npm = Get-Command npm; "FOLDER $((Split-Path $npm.Source) -eq (Split-Path (Get-Command node).Source))"
            $own = (Get-Content -Raw "$env:FNM_MULTISHELL_PATH\node_modules\npm\package.json" | ConvertFrom-Json).version
            $version = npm --version; "EXIT $LASTEXITCODE"; "SAMEVERSION $($version -eq $own)"'
        Expect = 'FOLDER True', 'EXIT 0', 'SAMEVERSION True' }
    @{ Name = 'npm hidden by a function is refused'
        Run = '$s = Get-State; function npm { "0.0.1" }; Invoke-Activation; Test-Restored $s'
        Expect = 'ERROR .*npm', 'RESTORED True' }
    @{ Name = 'npm hidden by an alias is refused'
        Run = '$s = Get-State; Set-Alias npm Get-Date; Invoke-Activation; Test-Restored $s'
        Expect = 'ERROR .*npm', 'RESTORED True' }
    @{ Name = 'another npm in the global prefix is refused'
        Run = '$cli = New-Item -ItemType Directory -Force "$temp\p$PID\node_modules\npm\bin"; Set-Content "$cli\npm-cli.js" "console.log(''0.0.1'')"
            $env:npm_config_prefix = "$temp\p$PID"; $s = Get-State; Invoke-Activation; Test-Restored $s'
        Expect = 'ERROR .*npm 0\.0\.1', 'RESTORED True' }
    @{ Name = 'npm that fails to run is refused'
        Run = '$cli = New-Item -ItemType Directory -Force "$temp\p$PID\node_modules\npm\bin"; Set-Content "$cli\npm-cli.js" "process.exit(3)"
            $env:npm_config_prefix = "$temp\p$PID"; $s = Get-State; Invoke-Activation; Test-Restored $s'
        Expect = 'ERROR .*npm.*exit code 3', 'RESTORED True' }
    # The runner itself: correct output must not hide a bad exit code or a process that never ends.
    @{ Name = 'runner: expected output with exit code 3 is a failure'
        Run = '"DONE"; exit 3'; Expect = @('DONE'); MustFailWith = '^exit code 3$' }
    @{ Name = 'runner: expected output without an end is a failure'
        Run = '"DONE"; Start-Sleep 120'; Expect = @('DONE'); Timeout = 8; MustFailWith = '^timed out after 8 s$' }
    @{ Name = 'clone without settings explains what to do'
        Run = '$s = Get-State; Invoke-Activation "$temp\plain\scripts\activate-dev.ps1"; Test-Restored $s'
        Expect = 'ERROR .*JavaHome is not set.*dev-env\.example', 'RESTORED True' }
    @{ Name = 'clone in a folder with spaces works through variables'
        Run = 'Use-LocalSettings; Invoke-Activation "$temp\plain\scripts\activate-dev.ps1"; Show-Tools'
        Expect = @($active) }
    @{ Name = 'Node.js version that is not installed is refused'
        Run = 'Use-LocalSettings; $d = "$temp\node $PID"; Copy-Item "$temp\plain" $d -Recurse; Set-Content "$d\.node-version" "1.2.3"
            $s = Get-State; Invoke-Activation "$d\scripts\activate-dev.ps1"; Test-Restored $s'
        Expect = 'ERROR .*Node\.js 1\.2\.3 is not installed', 'RESTORED True' }
    @{ Name = 'code in the settings file is not executed'
        Run = '$s = Get-State; Invoke-Activation "$temp\code\scripts\activate-dev.ps1"; Test-Restored $s; "EXECUTED $(Test-Path "$temp\executed")"'
        Expect = 'ERROR ', 'RESTORED True', 'EXECUTED False' }
    @{ Name = 'accepts forward slashes and a final slash'
        Run = '$env:CUN_JAVA_HOME = "{java}".Replace("\", "/") + "/"; Invoke-Activation; "JAVAC $(javac --version)"'
        Expect = 'active in this window', 'JAVAC javac 21\.' }
    @{ Name = 'window without activation keeps the earlier tools'
        Run = '"NODE $(node -v)"; "HOME [$env:JAVA_HOME] FNM [$env:FNM_DIR]"; "JAVA [$((Get-Command java -ErrorAction Ignore).Source)]"'
        Expect = "NODE v(?!$([regex]::Escape($nodeVersion)))", 'HOME \[\] FNM \[\]', '(?m)^JAVA \[(?!.*jdk-21)' }
)

$globalBefore = Get-GlobalState
$path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
$engines = [ordered]@{ '5.1' = "$env:SystemRoot\System32\WindowsPowerShell\v1.0\powershell.exe"; '7' = (Get-Process -Id $PID).Path }
$jobs = foreach ($engine in $engines.Keys) { foreach ($case in $cases) { @{ Engine = $engine; Exe = $engines[$engine] } + $case } }

# Runs one case. It passes only if the process ended by itself in time, with exit code 0, no error output and all expected text.
function Invoke-Case($Job, [string] $Prelude, $Settings, [string] $Temp, [string] $Root, [string] $Path) {
    $text = ($Prelude + "`n" + $Job.Run).Replace('{java}', $Settings.JavaHome).Replace('{fnmExe}', $Settings.FnmExe).Replace('{fnmDir}', $Settings.FnmDir)
    $file = Join-Path $Temp "$([guid]::NewGuid()).ps1"
    Set-Content -LiteralPath $file $text

    $info = [Diagnostics.ProcessStartInfo]::new($Job.Exe)
    $info.UseShellExecute = $false
    $info.RedirectStandardOutput = $info.RedirectStandardError = $true
    $info.WorkingDirectory = $Root
    foreach ($key in @($info.Environment.Keys)) {
        if ($key -match '^(FNM_|CUN_|MAVEN|JAVA|NODE|NPM_|PSModulePath|PSExecutionPolicyPreference)') { [void] $info.Environment.Remove($key) }
    }
    $info.Environment['Path'] = $Path
    '-NoProfile', '-NonInteractive', '-File', $file | ForEach-Object { $info.ArgumentList.Add($_) }

    $limit = if ($Job.Timeout) { $Job.Timeout } else { 60 }
    $watch = [Diagnostics.Stopwatch]::StartNew()
    $process = [Diagnostics.Process]::Start($info)
    $output = $process.StandardOutput.ReadToEndAsync()
    $errors = $process.StandardError.ReadToEndAsync()
    $timedOut = -not $process.WaitForExit($limit * 1000)
    if ($timedOut) { $process.Kill($true) }
    $ended = $process.WaitForExit(10000)
    # A surviving grandchild could keep the pipes open, so reading is limited too.
    $read = [Threading.Tasks.Task]::WaitAll([Threading.Tasks.Task[]] @($output, $errors), 10000)
    $out = if ($output.IsCompletedSuccessfully) { $output.Result } else { '' }
    $err = if ($errors.IsCompletedSuccessfully) { $errors.Result.Trim() } else { '' }
    $exitCode = if ($ended) { $process.ExitCode } else { $null }

    $problems = @(
        if ($timedOut) { "timed out after $limit s" }
        elseif (-not $ended) { 'did not end' }
        elseif ($exitCode -ne 0) { "exit code $exitCode" }
        if (-not $read) { 'output could not be read completely' }
        if ($err) { 'error output' }
        $Job.Expect | Where-Object { $out -notmatch $_ } | ForEach-Object { "missing text: $_" }
    )
    $passed = $problems.Count -eq 0
    # For tests of the runner: exactly the named problem must be found, and nothing else.
    if ($Job.MustFailWith) { $passed = $problems.Count -eq 1 -and $problems[0] -match $Job.MustFailWith }
    [pscustomobject]@{
        Engine = $Job.Engine; Name = $Job.Name; Passed = $passed
        Detail = "  problems: $($problems -join '; ')`n  exit code: $exitCode, time: $([int] $watch.Elapsed.TotalSeconds) s`n  output:`n$out`n  error output:`n$err"
    }
}

$body = ${function:Invoke-Case}.ToString()
$results = $jobs | ForEach-Object -ThrottleLimit $Parallel -Parallel {
    ${function:Invoke-Case} = $using:body
    Invoke-Case $_ $using:prelude $using:settings $using:temp $using:root $using:path
}
Remove-Item -Recurse -Force -LiteralPath $temp

$results | Sort-Object Engine, Name | ForEach-Object {
    "$(if ($_.Passed) { 'PASS' } else { 'FAIL' })  [$($_.Engine)] $($_.Name)"
    if (-not $_.Passed) { $_.Detail }
}
if (@($results).Count -ne $jobs.Count) { throw "Only $(@($results).Count) of $($jobs.Count) cases reported a result." }
$globalSame = -not (Compare-Object $globalBefore (Get-GlobalState))
"$(if ($globalSame) { 'PASS' } else { 'FAIL' })  global variables and .npmrc are unchanged"
$failed = @($results | Where-Object { -not $_.Passed }).Count + [int](-not $globalSame)
"$(@($results).Count + 1) checks, $failed failed"
exit [int]($failed -gt 0)
