#Requires -Version 7
<#
.SYNOPSIS
    Proves that scripts/test-stack.ps1 notices unprotected build inputs and wrong file rights.
.DESCRIPTION
    Copies the repository several times, weakens one thing in each copy, and runs the part "Images" of the test there. Exactly the
    expected checks must fail. The repository itself is not changed. Needs Docker and Git; takes about three minutes.
#>
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$context = 'build of the {0} gets all source files and nothing else'
$stage = 'forgotten files are not in the build stages'
$image = 'forgotten files are not in the final images, also not inside the JAR'
$backend = 'backend is not root and can write to /tmp only'
$web = 'nginx is not root and can write to /tmp only'
$files = 'files of nginx are protected without the read-only file system too'
# Replaces Old (a regular expression) by New in File. Fails: all checks that must fail, and no other.
$cases = @(
    @{ Name = 'nothing is broken'; Fails = @() }
    # The .dockerignore files as they were first written in M1-11.
    @{ Name = 'backend allows whole folders'; File = 'backend/.dockerignore'; Old = '(?s).*'; New = "*`n!.mvn`n!mvnw`n!pom.xml`n!src/main`n"; Fails = ($context -f 'backend'), $stage, $image }
    @{ Name = 'frontend allows whole folders'; File = 'frontend/.dockerignore'; Old = '(?s)!src/.*'; New = "!src`n!test`n"; Fails = ($context -f 'frontend'), $stage }
    @{ Name = 'one resource folder is allowed'; File = 'backend/.dockerignore'; Old = '!src/main/resources/application\.yml'; New = '!src/main/resources'; Fails = ($context -f 'backend'), $stage, $image }
    @{ Name = 'a source file is forgotten'; File = 'frontend/.dockerignore'; Old = '!test/\*\*/tsconfig\.json'; New = ''; Fails = , ($context -f 'frontend'); Stops = $true }
    @{ Name = 'program folder of the backend is writable'; File = 'backend/Dockerfile'; Old = '(?m)^USER 10001:10001'; New = "RUN chmod 777 /app`nUSER 10001:10001"; Fails = , $backend }
    @{ Name = 'JAR is writable'; File = 'backend/Dockerfile'; Old = '(?m)^USER 10001:10001'; New = "RUN chmod 666 cun-backend.jar`nUSER 10001:10001"; Fails = , $backend }
    @{ Name = 'backend is root'; File = 'backend/Dockerfile'; Old = '(?m)^USER 10001:10001'; New = 'USER 0'; Fails = , $backend }
    @{ Name = 'nginx is root'; File = 'frontend/Dockerfile'; Old = '(?m)^USER nginx'; New = 'USER 0'; Fails = $web, $files }
    @{ Name = 'start page is writable'; File = 'frontend/Dockerfile'; Old = '(?m)^USER nginx'; New = "RUN chmod 666 /srv/cun/index.html`nUSER nginx"; Fails = , $files }
    @{ Name = 'configuration of nginx is writable'; File = 'frontend/Dockerfile'; Old = '(?m)^USER nginx'; New = "RUN chmod 666 /etc/nginx/nginx.conf`nUSER nginx"; Fails = , $files }
    @{ Name = 'file system of nginx is not read-only'; File = 'infrastructure/app.yaml'; Old = '    read_only: true\n'; New = ''; Fails = , $web }
    @{ Name = 'nginx has no temporary folder'; File = 'infrastructure/app.yaml'; Old = '    tmpfs: .*\n'; New = ''; Fails = , $web }
)

$folder = New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) "cun-weak-$([guid]::NewGuid().ToString('N'))")
$pwsh = (Get-Process -Id $PID).Path
try {
    $list = git -C $root -c core.quotepath=off ls-files --cached --others --exclude-standard -- .gitignore backend frontend infrastructure scripts | Sort-Object -Unique | Where-Object { Test-Path -LiteralPath "$root/$_" }
    if ($LASTEXITCODE -ne 0 -or -not $list) { throw 'Git did not list the files.' }
    $number = 0
    foreach ($case in $cases) {
        $case.Copy = "$folder/$((++$number))"
        foreach ($file in $list) {
            $null = New-Item -ItemType Directory -Force (Split-Path "$($case.Copy)/$file")
            Copy-Item -LiteralPath "$root/$file" "$($case.Copy)/$file"
        }
        # The test asks Git for the source files.
        git init -q $case.Copy
        if ($case.File) {
            $text = [IO.File]::ReadAllText("$($case.Copy)/$($case.File)")
            $changed = ([regex]$case.Old).Replace($text, $case.New, 1)
            if ($changed -ceq $text) { throw "Nothing to weaken for '$($case.Name)'." }
            [IO.File]::WriteAllText("$($case.Copy)/$($case.File)", $changed)
        }
    }
    $failed = $cases | ForEach-Object -ThrottleLimit 3 -Parallel {
        $case = $_
        $output = (& $using:pwsh -NoProfile -File "$($case.Copy)/scripts/test-stack.ps1" -Part Images 2>&1 | Out-String)
        $code = $LASTEXITCODE
        $noticed = @([regex]::Matches($output, '(?m)^FAIL  (.*?)\r?$').ForEach({ $_.Groups[1].Value }))
        $expected = @($case.Fails)
        # Without that file the build itself stops, too.
        if ($case.Stops) { $expected += 'test ran to the end' }
        $same = -not (Compare-Object @($expected + '-') @($noticed + '-'))
        $ok = $same -and ($code -eq 0) -eq ($expected.Count -eq 0) -and $output.Contains('PASS  cleanup removed everything this test created') -and $output -notmatch 'canary-[0-9a-f]{32}'
        Write-Host "$($ok ? 'PASS' : 'FAIL')  $($case.Name): $($noticed.Count) checks failed"
        if (-not $ok) { Write-Host ($output -replace 'canary-[0-9a-f]{32}', '(canary shown!)'); $case.Name }
    }
}
finally { Remove-Item -Recurse -Force -LiteralPath $folder }
Write-Host "$($cases.Count) cases, $(@($failed).Count) failed."
exit [int](@($failed).Count -gt 0)
