#Requires -Version 7
<#
.SYNOPSIS
    Proves that scripts/test-database.ps1 fails when Docker does not do what it was asked.
.DESCRIPTION
    Runs the test several times, mostly only its lifecycle part, with a substitute "docker" command, which breaks one step and passes everything
    else to the real Docker. Uses only temporary projects. Needs Docker; takes about a minute.
#>
$ErrorActionPreference = 'Stop'
$restart = 'data survives a restart of the same container'
$recreate = 'data survives in the same volume with a new container'
$cleanup = 'cleanup removed everything this test created'
$refused = 'Maven without this script is refused and changes nothing'
$tests = 'migration, privilege and Hibernate tests'
$start = 'port is open on this computer only'
# Reached: the last check that must still pass, so that the run does not fail earlier for another reason.
# Step: the Compose command to break. Action: "fail" reports an error, "skip" reports success; both do nothing.
$cases = @(
    @{ Name = 'nothing is broken'; Step = ''; Action = ''; Reached = $cleanup; MustNotPass = '' }
    @{ Name = 'restart fails'; Step = 'restart'; Action = 'fail'; Reached = $start; MustNotPass = $restart }
    @{ Name = 'restart does nothing'; Step = 'restart'; Action = 'skip'; Reached = $start; MustNotPass = $restart }
    @{ Name = 'removing the container fails'; Step = 'down'; Action = 'fail'; Reached = $restart; MustNotPass = $recreate }
    @{ Name = 'removing the container does nothing'; Step = 'down'; Action = 'skip'; Reached = $restart; MustNotPass = $recreate }
    @{ Name = 'the volume is lost'; Step = 'down'; Action = 'lose volume'; Reached = $restart; MustNotPass = $recreate }
    @{ Name = 'the mark is not written'; Step = 'mark'; Action = 'skip'; Reached = $refused; MustNotPass = $tests; Part = 'All' }
    @{ Name = 'SQL fails'; Step = 'exec'; Action = 'fail'; Reached = $start; MustNotPass = $restart }
    @{ Name = 'cleanup fails'; Step = 'down --volumes'; Action = 'fail'; Reached = $recreate; MustNotPass = $cleanup }
    @{ Name = 'cleanup does nothing'; Step = 'down --volumes'; Action = 'skip'; Reached = $recreate; MustNotPass = $cleanup }
)

$folder = New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) "cun-docker-$([guid]::NewGuid().ToString('N'))")
# A failing step also prints the settings files, to show that the test hides passwords.
Set-Content "$folder/docker.ps1" @'
$step = $args[0] -eq 'compose' ? (@($args[5..($args.Count)] | Where-Object { $_ -in 'restart', 'down', 'exec', '--volumes' }) -join ' ') : ''
if ("$args" -match 'COMMENT ON DATABASE cun') { $step = 'mark' }
if ($env:CUN_BREAK_STEP -and $step -eq $env:CUN_BREAK_STEP) {
    switch ($env:CUN_BREAK_ACTION) {
        'fail' { Get-ChildItem (Split-Path $args[4]) -Filter '.env*' -Force | Get-Content; exit 1 }
        'skip' { exit 0 }
        'lose volume' { $args += '--volumes' }
    }
}
& $env:CUN_REAL_DOCKER @args
exit $LASTEXITCODE
'@

$docker = (Get-Command docker -CommandType Application)[0].Source
$pwsh = (Get-Process -Id $PID).Path
$script = "$PSScriptRoot/test-database.ps1"
try {
    $failed = $cases | ForEach-Object -ThrottleLimit 3 -Parallel {
        $case = $_
        $info = [Diagnostics.ProcessStartInfo]::new($using:pwsh)
        '-NoProfile', '-File', $using:script, '-Part', ($case.Part ?? 'Lifecycle') | ForEach-Object { $info.ArgumentList.Add($_) }
        $info.RedirectStandardOutput = $info.RedirectStandardError = $true
        $info.Environment['PATH'] = "$using:folder$([IO.Path]::PathSeparator)$($info.Environment['PATH'])"
        $info.Environment['CUN_REAL_DOCKER'] = $using:docker
        $info.Environment['CUN_BREAK_STEP'] = $case.Step
        $info.Environment['CUN_BREAK_ACTION'] = $case.Action
        $process = [Diagnostics.Process]::Start($info)
        $errors = $process.StandardError.ReadToEndAsync()
        $output = $process.StandardOutput.ReadToEnd()
        $process.WaitForExit()
        $output += $errors.Result

        # A broken cleanup leaves the resources of that run. Remove exactly that project.
        if ($output -match '(?m)^Project (cun-test-[0-9a-f]{32})\s*$') {
            $null = & $using:docker compose -p $Matches[1] down --volumes 2>&1
            $removed = $LASTEXITCODE -eq 0
            Remove-Item -Recurse -Force -LiteralPath (Join-Path ([IO.Path]::GetTempPath()) $Matches[1]) -ErrorAction Ignore
        }
        # Also after a failed test nothing may remain, unless the cleanup itself is broken.
        $cleaned = $case.MustNotPass -eq $using:cleanup -or $output.Contains("PASS  $using:cleanup")
        $asExpected = $cleaned -and $output.Contains("PASS  $($case.Reached)") -and $(if ($case.Step) { $process.ExitCode -ne 0 -and -not $output.Contains("PASS  $($case.MustNotPass)") } else { $process.ExitCode -eq 0 })
        $hidden = $output -notmatch '_PASSWORD=[0-9a-f]{32}' -and ($case.Action -ne 'fail' -or $output.Contains('_PASSWORD=***'))
        $ok = $asExpected -and $hidden -and $removed
        Write-Host "$($ok ? 'PASS' : 'FAIL')  $($case.Name): exit code $($process.ExitCode)"
        if (-not $ok) { Write-Host ($output -replace '_PASSWORD=[0-9a-f]{32}', '_PASSWORD=(shown!)'); $case.Name }
    }
}
finally { Remove-Item -Recurse -LiteralPath $folder }
Write-Host "$($cases.Count) cases, $(@($failed).Count) failed."
exit [int](@($failed).Count -gt 0)
