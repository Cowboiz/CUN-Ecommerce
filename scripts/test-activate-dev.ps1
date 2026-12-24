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
'@
$prelude = $prelude.Replace('{main}', (Join-Path $PSScriptRoot 'activate-dev.ps1')).Replace('{temp}', $temp).
    Replace('{java}', $settings.JavaHome).Replace('{fnmExe}', $settings.FnmExe).Replace('{fnmDir}', $settings.FnmDir)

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
        Run = '$env:FNM_DIR = "{fnmDir}"; & "{fnmExe}" env --shell powershell | Out-String | Invoke-Expression; & "{fnmExe}" use system | Out-Null
            $s = Get-State; "BEFORE $(node -v)"; $env:CUN_MAVEN_CACHE = "$temp\cache"; Invoke-Activation; "AFTER $(node -v)"; Test-Restored $s'
        Expect = "BEFORE v(?!$([regex]::Escape($nodeVersion)))", 'ERROR ', 'RESTORED True' }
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
$jobs = foreach ($engine in $engines.Keys) {
    foreach ($case in $cases) { @{ Engine = $engine; Exe = $engines[$engine]; Name = $case.Name; Run = $case.Run; Expect = $case.Expect } }
}

$results = $jobs | ForEach-Object -ThrottleLimit $Parallel -Parallel {
    $job = $_
    $text = $using:prelude + "`n" + $job.Run
    $s = $using:settings
    $text = $text.Replace('{java}', $s.JavaHome).Replace('{fnmExe}', $s.FnmExe).Replace('{fnmDir}', $s.FnmDir)
    $info = [Diagnostics.ProcessStartInfo]::new($job.Exe)
    $info.UseShellExecute = $false
    $info.RedirectStandardOutput = $info.RedirectStandardError = $true
    $info.WorkingDirectory = $using:root
    foreach ($key in @($info.Environment.Keys)) {
        if ($key -match '^(FNM_|CUN_|MAVEN|JAVA|NODE|NPM_|PSModulePath|PSExecutionPolicyPreference)') { [void] $info.Environment.Remove($key) }
    }
    $info.Environment['Path'] = $using:path
    $file = Join-Path $using:temp "$([guid]::NewGuid()).ps1"
    Set-Content -LiteralPath $file $text
    '-NoProfile', '-NonInteractive', '-File', $file | ForEach-Object { $info.ArgumentList.Add($_) }
    $process = [Diagnostics.Process]::Start($info)
    $errors = $process.StandardError.ReadToEndAsync()
    $output = $process.StandardOutput.ReadToEndAsync()
    if (-not $process.WaitForExit(60000)) { $process.Kill($true) }
    $out = $output.Result
    $missing = @($job.Expect | Where-Object { $out -notmatch $_ })
    $err = $errors.Result.Trim()
    [pscustomobject]@{ Engine = $job.Engine; Name = $job.Name; Passed = ($missing.Count -eq 0 -and -not $err)
        Detail = "missing: $($missing -join ' && ')`n$out`n$err" }
}
Remove-Item -Recurse -Force -LiteralPath $temp

$results | Sort-Object Engine, Name | ForEach-Object {
    "$(if ($_.Passed) { 'PASS' } else { 'FAIL' })  [$($_.Engine)] $($_.Name)"
    if (-not $_.Passed) { $_.Detail }
}
$globalSame = -not (Compare-Object $globalBefore (Get-GlobalState))
"$(if ($globalSame) { 'PASS' } else { 'FAIL' })  global variables and .npmrc are unchanged"
$failed = @($results | Where-Object { -not $_.Passed }).Count + [int](-not $globalSame)
"$(@($results).Count + 1) checks, $failed failed"
exit [int]($failed -gt 0)
