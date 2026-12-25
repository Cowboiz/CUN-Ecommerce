#Requires -Version 7
<#
.SYNOPSIS
    Tests the complete system in containers: nginx, backend and PostgreSQL.
.DESCRIPTION
    Builds the images from the current files and starts them as their own Compose project with a random name, new passwords, free
    ports and a new volume. At the end it deletes only that project and its images. The development database and its settings
    files are not used. Needs Docker. It does not replace the tests of the code: run "mvnw clean verify" and "npm run test:run" first.
#>
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked below.
$root = Split-Path $PSScriptRoot -Parent
$project = "cun-stack-$([guid]::NewGuid().ToString('N'))"
$work = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) $project)
$infrastructure = Join-Path $work 'infrastructure'
$results = [Collections.Generic.List[bool]]::new()
$expectedChecks = 29
$secrets = [Collections.Generic.List[string]]::new()
$curl = (Get-Command curl -CommandType Application)[0].Source
$index = $null
. "$PSScriptRoot/test-support.ps1"

# Sends a request and returns what a client sees. Exit is not 0 when the answer is incomplete.
function Get-Answer([string] $Url, [string[]] $Options = @()) {
    $file = "$work/headers"
    $body = (& $curl -s -m 20 -D $file @Options $Url) -join "`n"
    $code = $LASTEXITCODE
    $lines = @(Get-Content $file -ErrorAction Ignore)
    $headers = @{}
    foreach ($line in $lines | Select-Object -Skip 1) { if ($line -match '^([^:]+): ?(.*)$') { $headers[$Matches[1]] = @($headers[$Matches[1]]) + $Matches[2] | Where-Object { $_ } } }
    Remove-Item $file -ErrorAction Ignore
    [pscustomobject]@{ Exit = $code; Status = "$($lines | Select-Object -First 1)" -replace '^\S+ (\d+).*', '$1'; Headers = $headers; Body = $body }
}
function Get-Page([string] $Path, [string[]] $Options = @()) { Get-Answer "http://localhost:$webPort$Path" $Options }
function Test-Health([string] $Expected) { $answer = Get-Page '/api/actuator/health'; "$($answer.Body) $($answer.Status)" -eq $Expected }
$up = '{"status":"UP"} 200'
function Test-Start([string] $Path) { $page = Get-Page $Path; $page.Status -eq '200' -and $page.Body -ceq $index }
function Get-Container([string] $Service) { (Invoke-Docker inspect (Invoke-Compose ps -aq --no-trunc $Service) | ConvertFrom-Json)[0] }

$names = Get-SettingName
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name); Set-EnvironmentValue $name }

Write-Host "Project $project"
try {
    # The same files that the .dockerignore files let through, next to a copy of the infrastructure folder.
    $null = New-Item -ItemType Directory $infrastructure, "$work/backend/src", "$work/frontend"
    Copy-Item "$root/infrastructure/*.yaml", "$root/infrastructure/postgres", "$root/infrastructure/nginx" $infrastructure -Recurse
    foreach ($item in '.dockerignore', 'Dockerfile', '.mvn', 'mvnw', 'pom.xml') { Copy-Item "$root/backend/$item" "$work/backend" -Recurse }
    Copy-Item "$root/backend/src/main" "$work/backend/src" -Recurse
    foreach ($item in '.dockerignore', 'Dockerfile', '.npmrc', 'package.json', 'package-lock.json', 'index.html', 'tsconfig.json', 'vite.config.ts', 'src', 'test') { Copy-Item "$root/frontend/$item" "$work/frontend" -Recurse }
    New-Settings
    # Files that must not reach an image.
    Set-Content "$work/backend/.env", "$work/frontend/.env", "$work/frontend/src/.env.local" "PROBE=$($secrets[0])"
    $webPort = (Select-String "$infrastructure/.env.backend" -Pattern '^CUN_WEB_PORT=(\d+)').Matches[0].Groups[1].Value

    $build = Invoke-Compose up -d --build --wait
    $containers = 'db', 'backend', 'web' | ForEach-Object { Get-Container $_ }
    Add-Check 'one command starts everything, and all services are healthy' (@($containers.State.Health.Status -eq 'healthy').Count -eq 3)
    $published = $containers | ForEach-Object { $_.NetworkSettings.Ports.PSObject.Properties.Value } | Where-Object { $_ }
    Add-Check 'only web and database have a port, on this computer only' `
        (@($published).Count -eq 2 -and @($published.HostIp -ne '127.0.0.1').Count -eq 0 -and -not (Invoke-Docker port $containers[1].Id)) "$($published | ConvertTo-Json -Compress)"
    $users = 'backend', 'web' | ForEach-Object { Invoke-Compose exec -T $_ sh -c 'echo $(id -u) $(cat /proc/1/comm); touch /app/x /srv/cun/x /etc/x 2>/dev/null && echo writable; true' }
    Add-Check 'applications run without root, as process 1, and cannot change their files' ("$users" -match '^[1-9]\d* java [1-9]\d* nginx$') "$users"
    Add-Check 'applications have no Linux capabilities and cannot get new ones' `
        (@($containers[1, 2] | Where-Object { "$($_.HostConfig.CapDrop)" -eq 'ALL' -and $_.HostConfig.SecurityOpt -contains 'no-new-privileges:true' }).Count -eq 2)

    $health = Get-Page '/api/actuator/health'
    Add-Check 'health through nginx is unchanged' ("$($health.Body) $($health.Status)" -eq $up -and $health.Headers['Content-Type'] -like 'application/*json*' -and
        $health.Headers['Cache-Control'] -match 'no-store' -and "$($health.Headers['X-Request-ID'])" -match '^[0-9a-f-]{36}$' -and @($health.Headers['X-Frame-Options']).Count -eq 1) "$($health | ConvertTo-Json -Compress)"

    $start = Get-Page '/'
    $index = $start.Body
    Add-Check 'start page is not kept by browsers' ($index -match '<div id="root">' -and $start.Headers['Cache-Control'] -eq 'no-cache' -and $start.Headers['X-Content-Type-Options'] -eq 'nosniff') "$($start.Headers | ConvertTo-Json -Compress)"
    Add-Check 'addresses of React Router get the start page' ((Test-Start '/status') -and (Test-Start '/status?x=1') -and (Test-Start '/no/such/page') -and (Test-Start '/apifoo'))
    $files = [regex]::Matches($index, '/assets/[^"]+').Value | Sort-Object
    $types = $files | ForEach-Object { $file = Get-Page $_; "$($file.Status) $($file.Headers['Content-Type']) $($file.Headers['Cache-Control'])" }
    Add-Check 'files with a hash have the right type and are kept' (@($types -match '^200 (text/css|(text|application)/javascript) public, max-age=31536000, immutable$').Count -eq @($files).Count -and @($files).Count -ge 2) "$types"
    $missing = '/assets/old-123.js', '/assets/', '/missing.js', '/missing.css', '/.env.json' | ForEach-Object { $file = Get-Page $_; "$($file.Status) $($file.Headers['Cache-Control'])" }
    Add-Check 'missing files are 404 and not kept' (@($missing -ne '404 ').Count -eq 0) "$missing"

    $denied = Get-Page '/api/v1/unknown?token=probe-in-query' @('-H', 'X-Request-ID: stack-test-1', '-H', 'Origin: http://evil.example', '-H', "Authorization: Bearer $($secrets[1])")
    $problem = $denied.Body | ConvertFrom-Json
    Add-Check 'unknown API address stays denied, in the error format, with the request ID' ($denied.Status -eq '401' -and $denied.Headers['Content-Type'] -like 'application/problem+json*' -and
        $problem.code -eq 'UNAUTHENTICATED' -and $problem.instance -eq '/api/v1/unknown' -and $problem.requestId -eq 'stack-test-1' -and $denied.Headers['X-Request-ID'] -eq 'stack-test-1') $denied.Body
    Add-Check 'no CORS' (-not ($denied.Headers.Keys -like 'Access-Control-*'))
    $post = Get-Page '/api/v1/unknown' @('-X', 'POST')
    $others = '/api', '/api/', '/api/actuator', '/api/actuator/env', '/api/missing.js' | ForEach-Object { (Get-Page $_).Status }
    Add-Check 'change without CSRF token is 403; nothing else is open' ($post.Status -eq '403' -and $post.Body -match '"code":"\w+"' -and @($others -ne '401').Count -eq 0) "$($post.Status) $others"

    $history = Invoke-Sql migration "SELECT string_agg(DISTINCT installed_by, ',') FROM flyway_schema_history"
    $sessions = Invoke-Sql admin "SELECT string_agg(DISTINCT usename, ',') FROM pg_stat_activity WHERE client_addr IS NOT NULL AND client_addr <> '127.0.0.1'"
    Add-Check 'migrations ran as cun_migration, the application works as cun_app' ($history -eq 'cun_migration' -and $sessions -eq 'cun_app') "$history $sessions"
    $given = Invoke-Compose exec -T backend sh -c 'ls /run/secrets; env'
    Add-Check 'backend gets two passwords as files, and not the one of the administrator' ($given -match '(?s)^CUN_DB_APP_PASSWORD\s+CUN_DB_MIGRATION_PASSWORD\s' -and $given -notmatch 'PASSWORD=|(?i)admin') (($given -split "`n" | Select-Object -First 4) -join ' ')
    $reach = 'web', 'backend' | ForEach-Object { Invoke-Compose exec -T $_ sh -c 'nc -z -w 2 db 5432 >/dev/null 2>&1 && echo yes || echo no' }
    Add-Check 'only the backend can reach the database' ("$reach" -eq 'no yes') "$reach"

    # The files of the images themselves, not of the running containers.
    $content = Invoke-Compose exec -T backend sh -c 'find /app -type f; find / -xdev \( -name "*.java" -o -name ".env*" -o -name ".m2" -o -name "mvnw" \) 2>/dev/null; true'
    $content += Invoke-Compose exec -T web sh -c 'find /srv/cun -type f; find / -xdev \( -name node_modules -o -name ".env*" -o -name "*.tsx" \) 2>/dev/null; grep -rlE "mockServiceWorker|vitest|msw" /srv/cun || true'
    Add-Check 'images contain no source, test code or settings file' ($content -match 'cun-backend\.jar' -and $content -match 'index\.html' -and
        $content -notmatch '(?i)testcontainers|modulith|junit|mockito|fixture|\.java\b|\.env|\.m2|node_modules|\.tsx|mvnw|\.map\b|mockServiceWorker') $content

    # Faults. The page must open in each of them.
    $null = Invoke-Sql migration "CREATE TABLE probe AS SELECT 'kept' AS value"
    $null = Invoke-Compose stop db
    Add-Check 'database stopped: health is 503 without details, the page opens' ((Test-Health '{"status":"DOWN"} 503') -and (Test-Start '/status'))
    $null = Invoke-Compose start db
    $recovered = Wait-Until { Test-Health $up }
    Add-Check 'database back: backend recovers without a restart' ($recovered -and (Get-Container backend).State.StartedAt -eq $containers[1].State.StartedAt)

    $null = Invoke-Compose stop backend
    $stopped = Get-Container backend
    Add-Check 'backend ends its work before it stops' ($stopped.State.ExitCode -eq 143 -and (Invoke-Compose logs backend) -match 'Graceful shutdown complete') "exit code $($stopped.State.ExitCode)"
    $null = Invoke-Compose restart --no-deps web
    $ready = Wait-Until { Test-Start '/status' }
    $gateway = Get-Page '/api/actuator/health'
    Add-Check 'backend stopped: nginx even starts, the page opens, the API is 502 without request ID' ($ready -and $gateway.Status -eq '502' -and -not $gateway.Headers['X-Request-ID'] -and $gateway.Body -notmatch 'backend|nginx/\d') "$ready $($gateway.Status) $($gateway.Body)"
    $web = Get-Container web
    $null = Invoke-Compose up -d --wait --force-recreate --no-deps backend
    Add-Check 'new backend container: nginx finds it without a restart' ((Wait-Until { Test-Health $up } 15) -and (Get-Container web).State.StartedAt -eq $web.State.StartedAt)

    $log = Invoke-Compose logs --no-log-prefix
    $null = Invoke-Compose down
    $null = Invoke-Compose up -d --wait
    Add-Check 'data survives removing all containers' ((Invoke-Sql migration 'SELECT value FROM probe') -eq 'kept' -and (Test-Health $up) -and (Get-Container db).Id -ne $containers[0].Id)

    # A substitute backend with faulty answers, in place of the real one and only in this project.
    $null = Invoke-Compose stop backend
    $null = Invoke-Docker run -d --rm --name "$project-upstream" --label "com.docker.compose.project=$project" --network "$($project)_web" --network-alias backend `
        -v "$PSScriptRoot/test-stack-upstream.mjs:/upstream.mjs:ro" node:24.24.0-alpine3.24 node /upstream.mjs
    # Several good answers in a row: nginx may still learn that the name was missing for a moment.
    if (-not (Wait-Until { @(1..8 | ForEach-Object { Start-Sleep -Milliseconds 400; (Get-Page '/api/ok').Status } | Where-Object { $_ -ne '200' }).Count -eq 0 })) { throw 'The substitute backend did not start.' }
    $echo = Get-Page '/api/echo/a%2Fb?x=1&y=%20' @('-H', 'Cookie: SESSION=example', '-H', 'X-XSRF-TOKEN: example', '-H', 'X-Forwarded-For: 203.0.113.9', '-H', 'X-Forwarded-Proto: https', '-H', 'X-Forwarded-Host: evil.example',
        '-H', 'X-Forwarded-Prefix: /evil', '-H', 'Forwarded: for=203.0.113.9', '-H', 'X-Real-IP: 203.0.113.9')
    $sent = $echo.Body | ConvertFrom-Json
    Add-Check 'address, cookies and CSRF header pass unchanged' ($sent.url -ceq '/api/echo/a%2Fb?x=1&y=%20' -and $sent.headers.cookie -eq 'SESSION=example' -and $sent.headers.'x-xsrf-token' -eq 'example' -and
        $sent.headers.host -eq "localhost:$webPort" -and $echo.Headers['Set-Cookie'] -eq 'XSRF-TOKEN=example; Path=/' -and $echo.Headers['Cache-Control'] -eq 'no-store') $echo.Body
    Add-Check 'forwarded headers of the client do not reach the backend' ($echo.Body -notmatch '203\.0\.113\.9|evil' -and $sent.headers.'x-forwarded-proto' -eq 'http' -and $sent.headers.'x-forwarded-host' -eq "localhost:$webPort") $echo.Body
    $statuses = foreach ($status in 400, 401, 403, 409, 500, 503) {
        $answer = Get-Page "/api/problem/$status"
        $same = $answer.Headers['Content-Type'] -eq 'application/problem+json' -and $answer.Headers['X-Request-ID'] -eq 'upstream-1' -and
            $answer.Body -ceq ('{"status":0,"code":"EXAMPLE","requestId":"upstream-1"}' -replace '0', $status)
        "$($answer.Status)$same"
    }
    Add-Check 'errors of the backend are not replaced' ("$statuses" -eq '400True 401True 403True 409True 500True 503True') "$statuses"
    $cuts = 'cut-length', 'cut-chunked', 'cut-large' | ForEach-Object { $answer = Get-Page "/api/$_`?token=probe-in-query"; "$($answer.Status) exit $($answer.Exit)" }
    $complete = Get-Page '/api/ok'
    Add-Check 'answer that is cut stays visibly incomplete' (@($cuts -eq '200 exit 18').Count -eq 3 -and $complete.Exit -eq 0) "$cuts`n$(Invoke-Compose logs web --no-log-prefix --tail 12)"
    $refused = Get-Page '/api/refuse' @('-X', 'POST')
    Add-Check 'change without an answer is 502 and is not sent again' ($refused.Status -eq '502' -and (Get-Page '/api/posts').Body -eq '1') "$($refused.Status)"

    $log += Invoke-Compose logs --no-log-prefix
    $text = $log + $build + (Invoke-Compose config) + (Invoke-Docker inspect @((Invoke-Compose ps -aq) -split '\s+')) + (Invoke-Docker history --no-trunc "$project-backend") + (Invoke-Docker history --no-trunc "$project-web")
    $lines = $log -split "`n"
    Add-Check 'logs, settings and images show no password, token or query string' ((Hide-Secret $text) -ceq $text -and $text -notmatch 'probe-in-query' -and
        $lines -match '"requestId":"stack-test-1".*"path":"/api/v1/unknown","status":"401"') ($lines -match 'probe-in-query' -join "`n      ")
}
catch { Add-Check 'test ran to the end' $false "$_" }
finally {
    # Only this project's containers, networks, volume and images.
    $problem = ''
    $null = docker rm -f "$project-upstream" 2>&1
    try { $null = Invoke-Compose down --volumes --rmi local } catch { $problem = "$_" }
    try { $left = @(Get-ProjectResource) + @((Invoke-Docker images -q --filter "reference=$project-*") | Where-Object { $_ }) } catch { $left = @('unknown'); $problem += "$_" }
    Add-Check 'cleanup removed everything this test created' (-not $problem -and -not $left) "Left: $left. $problem"
    foreach ($name in $names) { Set-EnvironmentValue $name $before[$name] }
    Remove-Item -Recurse -Force -LiteralPath $work # Contains the passwords of the test.
}

$failed = @($results | Where-Object { -not $_ }).Count
if (-not $failed -and $results.Count -ne $expectedChecks) { Write-Host "FAIL  expected $expectedChecks checks"; $failed = 1 }
Write-Host "$($results.Count) checks, $failed failed."
exit [int]($failed -gt 0)
