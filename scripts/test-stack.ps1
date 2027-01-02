#Requires -Version 7
<#
.SYNOPSIS
    Tests the complete system in containers: nginx, backend, PostgreSQL and Mailpit.
.DESCRIPTION
    Builds the images from the current files and starts them as their own Compose project with a random name, new passwords, free
    ports and a new volume. At the end it deletes only that project and its images. The development database and its settings
    files are not used. Needs Docker, Git, the Node.js of the project, frontend/node_modules ("npm ci") and Edge or Chrome. It does not replace the tests of the code: run "mvnw clean verify" and "npm run test:run" first.
.PARAMETER Part
    Images checks only what reaches the builds and images, and who can write where, without starting the system. It is used by
    scripts/test-stack-failures.ps1 and does not replace the complete test.
#>
param([ValidateSet('All', 'Images')] [string] $Part = 'All')

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked below.
$root = Split-Path $PSScriptRoot -Parent
$project = "cun-stack-$([guid]::NewGuid().ToString('N'))"
$work = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) $project)
$infrastructure = Join-Path $work 'infrastructure'
$results = [Collections.Generic.List[bool]]::new()
$expectedChecks = $Part -eq 'All' ? 80 : 8
$secrets = [Collections.Generic.List[string]]::new()
$index = $null
. "$PSScriptRoot/test-support.ps1"

# What each build needs. Git decides which files there are sources, so files that it ignores do not count.
$sources = [ordered]@{
    backend  = '.mvn', 'mvnw', 'pom.xml', 'src/main'
    frontend = '.npmrc', 'package.json', 'package-lock.json', 'index.html', 'tsconfig.json', 'vite.config.ts', 'src', 'test'
}
function Get-SourceFile([string] $Name) {
    $files = git -C "$root/$Name" -c core.quotepath=off ls-files --cached --others --exclude-standard -- @($sources[$Name])
    if ($LASTEXITCODE -ne 0 -or -not $files) { throw "Git did not list the source files of $Name." }
    $files | Sort-Object -Unique | Where-Object { Test-Path -LiteralPath "$root/$Name/$_" }
}
$canaries = 'backend/.env', 'backend/.mvn/settings.xml', 'backend/src/main/java/com/cun/ecommerce/private.pem', 'backend/src/main/resources/.env', 'backend/src/main/resources/application-local.yml',
    'backend/src/main/resources/credentials.txt', 'backend/src/main/resources/keystore.p12', 'backend/src/main/resources/db/migration/.env.local', 'frontend/.env', 'frontend/.env.production.local', 'frontend/src/.env.local',
    'frontend/src/features/status/server.key', 'frontend/src/shared/api/credentials.json', 'frontend/src/id_rsa', 'frontend/test/.env.test'
# Lists for each image the files that contain the canary, also inside the JAR. The file /tmp/control proves that the search works.
# The images are searched at the same time, because each contains thousands of files.
function Find-Canary([string[]] $Images) {
    $search = 'for jar in /app/cun-backend.jar /build/target/cun-backend-*.jar; do [ -f "$jar" ] && unzip -qo "$jar" -d /tmp/jar; done
        [ -n "$(find /tmp/jar -name application.yml 2>/dev/null)" ] && echo JAR
        echo "$1" > /tmp/control; find / -xdev -type f -print0 | xargs -0 -P 2 -n 200 grep -lF "$1" 2>&1; true'
    $containers = foreach ($image in $Images) {
        Invoke-Docker run -d --label "com.docker.compose.project=$project" --network none --user 0 --entrypoint sh "$project-$image" -c $search _ $canary
    }
    foreach ($number in 0..($Images.Count - 1)) {
        $code = Invoke-Docker wait $containers[$number]
        "$($Images[$number]) $((Invoke-Docker logs $containers[$number]) -split '\s+' -join ' ')$($code -ne '0' ? " exit code $code" : '')"
        $null = Invoke-Docker rm $containers[$number]
    }
}
# Tries to write to every file and folder below the given places, each on its own, and lists where it worked. Changes no content.
$tryWriting = 'echo "uid=$(id -u)"
    for place in "$@"; do
        [ -e "$place" ] || echo "missing=$place"
        find "$place" -xdev | while read -r path; do
            if [ -d "$path" ]; then touch "$path/.probe" 2>/dev/null && rm "$path/.probe" && echo "writable=$path"
            elif [ -f "$path" ]; then (: >> "$path") 2>/dev/null && echo "writable=$path"; fi
        done
    done; true'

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
# Connects to the terminal of a container as "docker attach" does, which refuses to work inside a script. The log of a container
# does not help here: it gets a question only when its line has ended.
function Open-Terminal([string] $Container) {
    $address = $env:DOCKER_HOST ? $env:DOCKER_HOST : (Invoke-Docker context inspect --format '{{.Endpoints.docker.Host}}')
    if ($address -match '^npipe:////\./pipe/(.+)$') {
        $stream = [IO.Pipes.NamedPipeClientStream]::new('.', $Matches[1], [IO.Pipes.PipeDirection]::InOut)
        $stream.Connect(5000)
    }
    elseif ($address -match '^unix://(.+)$') {
        $socket = [Net.Sockets.Socket]::new([Net.Sockets.AddressFamily]::Unix, [Net.Sockets.SocketType]::Stream, [Net.Sockets.ProtocolType]::Unspecified)
        $socket.Connect([Net.Sockets.UnixDomainSocketEndPoint]::new($Matches[1]))
        $stream = [Net.Sockets.NetworkStream]::new($socket, $true)
    }
    else { throw "Unknown address of Docker: $address" }
    $bytes = [Text.Encoding]::ASCII.GetBytes("POST /containers/$Container/attach?logs=1&stream=1&stdin=1&stdout=1 HTTP/1.1`r`nHost: docker`r`nConnection: Upgrade`r`nUpgrade: tcp`r`n`r`n")
    $stream.Write($bytes, 0, $bytes.Length); $stream.Flush()
    @{ Stream = $stream; Screen = ''; Buffer = [byte[]]::new(4096); Read = $null }
}
# Reads until the program shows this text or ends the connection. False after a minute.
function Wait-Text($Terminal, [string] $Text) {
    $end = [DateTime]::UtcNow.AddMinutes(1)
    while (-not $Terminal.Screen.Contains($Text)) {
        $Terminal.Read ??= $Terminal.Stream.ReadAsync($Terminal.Buffer, 0, 4096)
        if (-not $Terminal.Read.Wait([Math]::Max(0, [int] ($end - [DateTime]::UtcNow).TotalMilliseconds))) { return $false }
        $count = $Terminal.Read.Result
        $Terminal.Read = $null
        if ($count -eq 0) { return $false }
        $Terminal.Screen += [Text.Encoding]::UTF8.GetString($Terminal.Buffer, 0, $count)
    }
    $true
}
function Get-Container([string] $Service) { (Invoke-Docker inspect (Invoke-Compose ps -aq --no-trunc $Service) | ConvertFrom-Json)[0] }

$names = Get-SettingName
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name); Set-EnvironmentValue $name }

Write-Host "Project $project"
try {
    $null = New-Item -ItemType Directory $infrastructure
    Copy-Item "$root/infrastructure/*.yaml", "$root/infrastructure/postgres", "$root/infrastructure/nginx", "$root/infrastructure/mailpit" $infrastructure -Recurse
    foreach ($name in $sources.Keys) {
        foreach ($file in @(Get-SourceFile $name) + '.dockerignore', 'Dockerfile') {
            $null = New-Item -ItemType Directory -Force (Split-Path "$work/$name/$file")
            Copy-Item -LiteralPath "$root/$name/$file" "$work/$name/$file"
        }
    }
    New-Settings
    $webPort, $mailPort = 'WEB', 'MAIL' | ForEach-Object { (Select-String "$infrastructure/.env.backend" -Pattern "^CUN_$($_)_PORT=(\d+)").Matches[0].Groups[1].Value }
    # Files that a developer could forget there. Their content is made up and must not appear anywhere.
    $canary = "canary-$([guid]::NewGuid().ToString('N'))"
    $secrets.Add($canary)
    foreach ($file in $canaries) {
        $null = New-Item -ItemType Directory -Force (Split-Path "$work/$file")
        Set-Content "$work/$file" "# $canary"
    }

    Set-Content "$work/context.Dockerfile" "FROM scratch`nCOPY . /"
    foreach ($name in $sources.Keys) {
        $null = Invoke-Docker build -f "$work/context.Dockerfile" --output "type=local,dest=$work/context-$name" "$work/$name"
        $sent = Get-ChildItem "$work/context-$name" -Recurse -File -Force | ForEach-Object { [IO.Path]::GetRelativePath("$work/context-$name", $_.FullName).Replace('\', '/') }
        $difference = Compare-Object @(Get-SourceFile $name) @($sent) | ForEach-Object { "$($_.SideIndicator -eq '<=' ? 'missing' : 'not allowed'): $($_.InputObject)" }
        Add-Check "build of the $name gets all source files and nothing else" (-not $difference) ($difference -join ', ')
    }

    $build = Invoke-Compose build
    foreach ($name in $sources.Keys) { $null = Invoke-Docker build --target build -t "$project-stage-$name" --build-context "nginx=$infrastructure/nginx" "$work/$name" }
    $found = Find-Canary 'stage-backend', 'stage-frontend', 'backend', 'web'
    Add-Check 'forgotten files are not in the build stages' ("$($found[0, 1])" -ceq 'stage-backend JAR /tmp/control stage-frontend /tmp/control') "$($found[0, 1])"
    Add-Check 'forgotten files are not in the final images, also not inside the JAR' ("$($found[2, 3])" -ceq 'backend JAR /tmp/control web /tmp/control') "$($found[2, 3])"

    # A new container with all settings of the service, but without starting the application.
    $access = Invoke-Compose run --rm --no-deps -T --entrypoint sh backend -c $tryWriting _ /app /etc /opt/java /run/secrets /tmp
    Add-Check 'backend is not root and can write to /tmp only' ($access -match '(?m)^uid=[1-9]\d*\s+writable=/tmp\Z') $access
    $access = Invoke-Compose run --rm --no-deps -T --entrypoint sh web -c $tryWriting _ /srv/cun /etc /usr/sbin /var/tmp /tmp
    Add-Check 'nginx is not root and can write to /tmp only' ($access -match '(?m)^uid=[1-9]\d*\s+writable=/tmp\Z') $access
    # The read-only file system would hide wrong rights of the files. /var/tmp shows that it is really off here.
    $access = Invoke-Docker run --rm --network none --entrypoint sh "$project-web" -c $tryWriting _ /srv/cun /etc /usr/sbin /var/tmp /tmp
    Add-Check 'files of nginx are protected without the read-only file system too' ($access -match '^uid=[1-9]\d*\s+writable=/var/tmp\s+writable=/tmp$') $access

    if ($Part -eq 'All') {
        $null = Invoke-Compose up -d --wait
        $containers = 'db', 'backend', 'web', 'mail' | ForEach-Object { Get-Container $_ }
        Add-Check 'one command starts everything, and all services are healthy' (@($containers.State.Health.Status -eq 'healthy').Count -eq 4)
        $published = $containers | ForEach-Object { $_.NetworkSettings.Ports.PSObject.Properties.Value } | Where-Object { $_ }
        Add-Check 'only web, database and Mailpit have ports, on this computer only' `
            (@($published).Count -eq 4 -and @($published.HostIp -ne '127.0.0.1').Count -eq 0 -and -not (Invoke-Docker port $containers[1].Id)) "$($published | ConvertTo-Json -Compress)"
        $users = 'backend', 'web' | ForEach-Object { Invoke-Compose exec -T $_ sh -c 'echo $(id -u) $(cat /proc/1/comm)' }
        Add-Check 'applications run without root, as process 1' ("$users" -match '^[1-9]\d* java [1-9]\d* nginx$' -and $containers[3].Config.User -eq '10001:10001' -and $containers[3].HostConfig.ReadonlyRootfs) "$users $($containers[3].Config.User)"
        Add-Check 'applications have no Linux capabilities and cannot get new ones' `
            (@($containers[1, 2, 3] | Where-Object { "$($_.HostConfig.CapDrop)" -eq 'ALL' -and $_.HostConfig.SecurityOpt -contains 'no-new-privileges:true' }).Count -eq 3)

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

        # Registration as a guest does it: any GET sets the cookie, here the 401 that every guest gets.
        $me = Get-Page '/api/v1/auth/me'
        $token = "$($me.Headers['Set-Cookie'])" -replace '^XSRF-TOKEN=([^;]+).*', '$1'
        $person = [guid]::NewGuid().ToString('N')
        foreach ($value in "mail$person", "Name$person", "pass$person", $person) { $secrets.Add($value) }
        $form = @{ email = "mail$person@example.test"; password = "pass$person"; displayName = "Name$person"; role = 'ADMIN' } | ConvertTo-Json -Compress
        $json = @('-H', 'Content-Type: application/json', '--data-binary', "@$work/form.json")
        [IO.File]::WriteAllText("$work/form.json", $form)
        $valid = $json + @('-H', "Cookie: XSRF-TOKEN=$token", '-H', "X-XSRF-TOKEN: $token")
        $created = Get-Page '/api/v1/auth/register' ($valid + @('-H', 'X-Forwarded-For: 203.0.113.9', '-H', 'Forwarded: for=203.0.113.9'))
        Add-Check 'guest gets a CSRF token and registers as a customer, without a session' ($me.Status -eq '401' -and $created.Status -eq '201' -and
            -not $created.Headers['Location'] -and "$(($created.Body | ConvertFrom-Json).roles)" -ceq 'CUSTOMER' -and "$($created.Headers['Set-Cookie'])" -notmatch 'SESSION') "$($me.Status) $($created.Status) $($created.Headers['Location']) $($created.Body)"
        $taken = Get-Page '/api/v1/auth/register' ($valid + @('-H', 'X-Forwarded-For: 203.0.113.10', '-H', 'X-Real-IP: 203.0.113.10'))
        Add-Check 'same address again is 409' ($taken.Status -eq '409' -and ($taken.Body | ConvertFrom-Json).code -eq 'EMAIL_TAKEN') "$($taken.Status) $($taken.Body)"
        # The addresses inside the network of the containers. The hash of one of them must be the key of its counter.
        $network = "$($project)_web"
        $address = @{}
        foreach ($name in 'backend', 'web') { $address[$name] = (Get-Container $name).NetworkSettings.Networks.$network.IPAddress }
        function Get-Counter { (Invoke-Sql admin "SELECT attempts || ' ' || encode(key_hash, 'hex') FROM cun.auth_throttle WHERE scope = '$($args[0] ?? 'REGISTRATION_ADDRESS')' ORDER BY attempts DESC") -split '\s*\n' }
        function Get-Key([string] $Address) { [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Net.IPAddress]::Parse($Address).GetAddressBytes())).ToLower() }
        $counters = @(Get-Counter)
        Add-Check 'forged addresses do not give a new counter, and the counter is not that of nginx' ($counters.Count -eq 1 -and $counters[0] -match '^2 [0-9a-f]{64}$' -and
            ($counters[0] -split ' ')[1] -notin (Get-Key '203.0.113.9'), (Get-Key '203.0.113.10'), (Get-Key $address.web), (Get-Key '127.0.0.1')) "$counters"
        # A second client: a request to nginx from the container of the backend.
        $null = Invoke-Compose exec -T backend sh -c ('wget -q -O /dev/null --header "Content-Type: application/json" --header "Cookie: XSRF-TOKEN=t" --header "X-XSRF-TOKEN: t" ' +
            '--header "X-Forwarded-For: 203.0.113.9" --post-data ''{"email":"second@example.test","password":"violet-kettle-on-a-boat","displayName":"Second"}'' http://web:8080/api/v1/auth/register')
        $counters = @(Get-Counter)
        Add-Check 'another client has its own counter, under its real address' ($counters.Count -eq 2 -and $counters[1] -eq "1 $(Get-Key $address.backend)") "$counters"

        # Size of the body. nginx forgets its counts at a restart; otherwise the limit for floods would answer first.
        $null = Invoke-Compose restart --no-deps web
        if (-not (Wait-Until { Test-Health $up })) { throw 'nginx did not come back.' }
        $limit = 64KB
        $large = $form -replace "mail$person", 'large'
        $chunked = @('-H', 'Transfer-Encoding: chunked')
        function Get-Filled([string] $Json, [int] $Size) { $Json.Substring(0, $Json.Length - 1) + ',"note":"' + ('x' * ($Size - $Json.Length - 10)) + '"}' }
        function Send-Body([string] $Body, [string[]] $More = @()) {
            # Without "Expect", because its answer 100 would come before the real one.
            [IO.File]::WriteAllText("$work/body.json", $Body)
            Get-Page '/api/v1/auth/register?token=probe-in-query' (@('-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/body.json", '-H', "Cookie: XSRF-TOKEN=$token", '-H', "X-XSRF-TOKEN: $token") + $More)
        }
        # Six requests that count for nginx: everything without a length in advance, and everything that fits.
        $fit = (Send-Body (Get-Filled $form ($limit - 1))), (Send-Body (Get-Filled $form $limit)), (Send-Body $form.PadRight($limit) $chunked), (Send-Body "$large {}")
        Add-Check 'body of up to 64 KiB reaches the backend, which refuses text after the JSON' ("$($fit.Status)" -eq '409 409 409 400') "$($fit.Status)"
        $refused = (Send-Body $large.PadRight($limit + 1) $chunked), (Send-Body (Get-Filled $large 1100000) $chunked),
            (Send-Body (Get-Filled $large ($limit + 1))), (Send-Body $large.PadRight($limit + 1)), (Send-Body (Get-Filled $large 1100000)), (Send-Body $large.PadRight(1100000))
        Add-Check 'one byte more is 413, with and without a length, also if the rest is only spaces' ("$($refused.Status)" -eq '413 413 413 413 413 413') "$($refused.Status)"
        $named = Send-Body (Get-Filled $large ($limit + 1)) @('-H', 'X-Request-ID: size-test-1')
        $unnamed = Send-Body (Get-Filled $large ($limit + 1)) @('-H', 'X-Request-ID: bad"id')
        $newId = $unnamed.Headers['X-Request-ID']
        # Must be the text that RegistrationRequestTests expects from the backend.
        $expected = '{"type":"about:blank","title":"Content Too Large","status":413,"detail":"The request body is too large.","instance":"/api/v1/auth/register","code":"CONTENT_TOO_LARGE","requestId":"'
        Add-Check '413 of nginx has the error format, the request ID and the security headers' ($named.Body -ceq ($expected + 'size-test-1"}') -and $named.Headers['X-Request-ID'] -eq 'size-test-1' -and
            $newId -match '^[0-9a-f]{32}$' -and $unnamed.Body -ceq ($expected + $newId + '"}') -and $named.Headers['Content-Type'] -eq 'application/problem+json' -and $named.Headers['Cache-Control'] -eq 'no-store' -and
            $named.Headers['X-Content-Type-Options'] -eq 'nosniff' -and $named.Headers['X-Frame-Options'] -eq 'DENY' -and -not $named.Headers['Retry-After']) "$($named.Headers | ConvertTo-Json -Compress) $($named.Body)"
        $stored = Invoke-Sql admin "SELECT string_agg(split_part(email, '@', 1), ' ' ORDER BY created_at) FROM cun.user_account"
        $counters = @(Get-Counter)
        Add-Check 'too large or broken bodies create no account and are not counted' ($stored -eq "mail$person second" -and "$($counters[0])" -match '^5 ') "$stored $counters"

        # Login of the same person. Every answer to a GET request gives a token when the browser has none.
        function Get-Cookie([object] $Answer, [string] $Name) { "$(@($Answer.Headers['Set-Cookie']) -match "^$Name=[^;]")" -replace '^[^=]+=([^;]+).*', '$1' }
        function Send-Login([string] $Password, [string[]] $More = @()) {
            [IO.File]::WriteAllText("$work/login.json", (@{ email = "MAIL$person@example.test"; password = $Password } | ConvertTo-Json -Compress))
            Get-Page '/api/v1/auth/login' (@('-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/login.json", '-H', "Cookie: XSRF-TOKEN=$token", '-H', "X-XSRF-TOKEN: $token") + $More)
        }
        $wrong = Send-Login "x$person" @('-H', 'X-Forwarded-For: 203.0.113.9')
        $counters = @(Get-Counter 'LOGIN_ADDRESS')
        Add-Check 'wrong password is 401 and counted under the real address' ($wrong.Status -eq '401' -and ($wrong.Body | ConvertFrom-Json).code -eq 'INVALID_CREDENTIALS' -and $counters.Count -eq 1 -and
            $counters[0] -match '^1 ' -and ($counters[0] -split ' ')[1] -notin (Get-Key '203.0.113.9'), (Get-Key $address.web), (Get-Key '127.0.0.1')) "$($wrong.Status) $($wrong.Body) $counters"
        $login = Send-Login "pass$person"
        $session = Get-Cookie $login 'CUN_SESSION'
        $me = Get-Page '/api/v1/auth/me' @('-H', "Cookie: CUN_SESSION=$session")
        $userToken = Get-Cookie $me 'XSRF-TOKEN'
        foreach ($value in $token, $session, $userToken) { if ($value) { $secrets.Add($value) } }
        $accountId = ($login.Body | ConvertFrom-Json).id
        Add-Check 'login gives a session cookie for this computer, and the session knows the user' ($login.Status -eq '200' -and $me.Status -eq '200' -and $me.Body -ceq $login.Body -and $login.Headers['Cache-Control'] -match 'no-store' -and
            "$(@($login.Headers['Set-Cookie']) -match '^CUN_SESSION=')" -cmatch '^CUN_SESSION=[0-9a-f-]{36}; Path=/; HttpOnly; SameSite=Lax$' -and "$($login.Headers['Set-Cookie'])" -match 'XSRF-TOKEN=;' -and
            $userToken -and $userToken -cne $token) "$($login.Status) $($me.Status) $($login.Headers['Set-Cookie'])"
        $large = Send-Login ('x' * $limit) @('-H', 'X-Request-ID: size-test-2')
        Add-Check 'login has the same limit for the body' ($large.Status -eq '413' -and $large.Body -ceq (($expected -replace 'register', 'login') + 'size-test-2"}')) "$($large.Status) $($large.Body)"
        $large = $form -replace "mail$person", 'large'

        # The account of the same person: name, address, password.
        function Send-Mine([string] $Method, [string] $Path, [object] $Body, [string[]] $More = @()) {
            [IO.File]::WriteAllText("$work/mine.json", $(if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Compress }))
            Get-Page "/api/v1/me$Path" (@('-X', $Method, '-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/mine.json", '-H', "Cookie: CUN_SESSION=$session", '-H', "X-XSRF-TOKEN: $userToken") + $More)
        }
        $named = Send-Mine PATCH '' @{ displayName = "name$person"; role = 'ADMIN' }
        $home1 = Send-Mine POST '/addresses' @{ recipient = "to$person"; phone = '+84 912 345 678'; province = "in$person"; ward = "ward$person"; street = "at$person" } @('-H', 'Host: evil.example')
        $addressId = ($home1.Body | ConvertFrom-Json).id
        $listed = (Get-Page '/api/v1/me/addresses' @('-H', "Cookie: CUN_SESSION=$session")).Body | ConvertFrom-Json
        Add-Check 'name and address are stored, and no answer contains the host that the client claims' ("$($named.Status) $($home1.Status)" -eq '200 201' -and ($named.Body | ConvertFrom-Json).displayName -ceq "name$person" -and
            $home1.Headers['Location'] -ceq "/api/v1/me/addresses/$addressId" -and $listed.items.Count -eq 1 -and $listed.items[0].phone -eq '0912345678' -and $listed.items[0].isDefault) "$($named.Status) $($home1.Status) $($home1.Headers['Location'])"
        $tooLarge = @(('PATCH', ''), ('PUT', '/password'), ('POST', '/addresses'), ('PUT', "/addresses/$addressId") | ForEach-Object { Send-Mine $_[0] $_[1] ('x' * ($limit + 1)) @('-H', 'X-Request-ID: size-test-3') })
        Add-Check 'addresses of the API without a block of their own have the limit for the body too' ("$($tooLarge.Status)" -eq '413 413 413 413' -and
            $tooLarge[3].Body -ceq (($expected -replace 'auth/register', "me/addresses/$addressId") + 'size-test-3"}')) "$($tooLarge.Status) $($tooLarge[3].Body)"
        $padded = Get-Filled (@{ displayName = "name$person" } | ConvertTo-Json -Compress) $limit
        $edge = (Send-Mine PATCH '' $padded.Remove($padded.LastIndexOf('x'), 1)), (Send-Mine PATCH '' $padded), (Send-Mine PATCH '' $padded $chunked),
            (Send-Mine PATCH '' "$padded "), (Send-Mine PATCH '' "$padded " $chunked)
        Add-Check '65,535 and 65,536 bytes reach the backend there, 65,537 do not, with and without a length' ("$($edge.Status)" -eq '200 200 200 413 413') "$($edge.Status)"
        # Neither a line break nor a quotation mark may get into the text that nginx writes, so it names only /api then.
        $strange = @('%0A', '/addresses/%22x%22', '/addresses/x' | ForEach-Object { Send-Mine PUT $_ ('x' * ($limit + 1)) })
        $named = @($strange | ForEach-Object { $problem = $_.Body | ConvertFrom-Json; if ($problem.requestId -ceq $_.Headers['X-Request-ID']) { $problem.instance } })
        Add-Check 'text of the client does not reach the answer of nginx' ("$($strange.Status) $named" -ceq '413 413 413 /api /api /api/v1/me/addresses/x') "$($strange.Status) $($strange.Body)"
        # Unknown, later milestones, and written in another way: nginx decodes an address before it chooses the block.
        $other = '/api', '/api/v1/unknown', '/api/v1/seller/products', '/%61pi/v1/me', '//api/v1/me' | ForEach-Object { Get-Page $_ @('-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/mine.json") }
        Add-Check 'no spelling and no unknown address of the API escapes the limit' (@($other | Where-Object { $_.Status -eq '413' -and ($_.Body | ConvertFrom-Json).code -eq 'CONTENT_TOO_LARGE' }).Count -eq 5) "$($other.Status)"
        $changedPassword = "changed$person"
        foreach ($value in $changedPassword, "to$person", "in$person", "ward$person", "at$person", '0912345678', '912 345 678') { $secrets.Add($value) }
        $changed = Send-Mine PUT '/password' @{ currentPassword = "pass$person"; newPassword = $changedPassword }
        $oldSession = $session
        $session = Get-Cookie $changed 'CUN_SESSION'
        $me = Get-Page '/api/v1/auth/me' @('-H', "Cookie: CUN_SESSION=$session")
        $userToken = Get-Cookie $me 'XSRF-TOKEN'
        foreach ($value in $session, $userToken) { if ($value) { $secrets.Add($value) } }
        $ended = Get-Page '/api/v1/auth/me' @('-H', "Cookie: CUN_SESSION=$oldSession")
        Add-Check 'password change gives a new session and ends the old one' ("$($changed.Status) $($me.Status) $($ended.Status)" -eq '204 200 401' -and $session -and $session -cne $oldSession -and $userToken -and
            "$($changed.Headers['Set-Cookie'])" -match 'XSRF-TOKEN=;') "$($changed.Status) $($me.Status) $($ended.Status)"

        # Password reset of the second person. Nobody else has a session at the end of this part.
        $newPassword = "new$person"
        $secrets.Add($newPassword)
        function Send-Json([string] $Path, [hashtable] $Body, [string[]] $More = @()) {
            [IO.File]::WriteAllText("$work/json.json", ($Body | ConvertTo-Json -Compress))
            Get-Page "/api/v1/auth/$Path" (@('-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/json.json", '-H', "Cookie: XSRF-TOKEN=$token", '-H', "X-XSRF-TOKEN: $token") + $More)
        }
        function Get-Mail([string] $Path) { (Get-Answer "http://localhost:$mailPort/api/v1/$Path").Body | ConvertFrom-Json }
        $unknown = Send-Json 'password-reset-requests' @{ email = "nobody$person@example.test" }
        $asked = Send-Json 'password-reset-requests' @{ email = 'Second@Example.test' } @('-H', 'Host: evil.example', '-H', 'X-Forwarded-Host: evil.example')
        $arrived = Wait-Until { (Get-Mail 'messages').total -ge 1 }
        $mail = Get-Mail 'message/latest'
        $link = [regex]::Match("$($mail.Text)", '(?m)^(\S+)/reset-password#token=([\w-]{43})\s*$')
        $resetToken = $link.Groups[2].Value
        if ($resetToken) { $secrets.Add($resetToken) }
        Add-Check 'reset link arrives in Mailpit and leads to this system, whatever host the client claims' ($arrived -and "$($unknown.Status)$($unknown.Body) $($asked.Status)$($asked.Body)" -eq '202 202' -and
            $mail.To[0].Address -eq 'second@example.test' -and $link.Groups[1].Value -eq "http://localhost:$webPort") "$($unknown.Status) $($asked.Status) $($link.Groups[1].Value)"
        $used = 1..2 | ForEach-Object { Send-Json 'password-resets' @{ token = $resetToken; newPassword = $newPassword } }
        $logins = 'violet-kettle-on-a-boat', $newPassword | ForEach-Object { Send-Json 'login' @{ email = 'second@example.test'; password = $_ } }
        Add-Check 'link works once, and only the new password logs in' ("$($used.Status) $($logins.Status)" -eq '204 400 401 200' -and ($used[1].Body | ConvertFrom-Json).code -eq 'RESET_LINK_INVALID') "$($used.Status) $($logins.Status) $($used[1].Body)"
        Add-Check 'unknown address got no email' ((Get-Mail 'messages').total -eq 1 -and (Invoke-Compose logs --no-log-prefix backend) -match 'Reset link not sent: unknown address')
        $foreign = (Get-Answer "http://localhost:$mailPort/api/v1/messages" @('-H', 'Host: evil.example')), (Get-Answer "http://localhost:$mailPort/api/v1/messages" @('-H', 'Origin: http://evil.example', '-X', 'DELETE'))
        Add-Check 'Mailpit shows emails only under the name of this computer, and not to foreign pages' ("$($foreign.Status)" -eq '403 403') "$($foreign.Status)"
        $tooLarge = 'password-reset-requests', 'password-resets' | ForEach-Object { Send-Json $_ @{ note = 'x' * $limit } }
        Add-Check 'both addresses for the reset have the limit for the body' ("$($tooLarge.Status)" -eq '413 413' -and $tooLarge[1].Body -match '"instance":"/api/v1/auth/password-resets"') "$($tooLarge.Status)"

        # The first admin. The command needs a real terminal, which this test can give it only through the interface of Docker.
        $command = 'run', '--no-deps', '--name'
        $refused = docker compose -p $project -f "$infrastructure/compose.yaml" @command "$project-refused" -T backend --cun.command=grant-first-admin 2>&1 | Out-String
        Add-Check 'command for the first admin refuses to run without a terminal' ($LASTEXITCODE -eq 1 -and $refused -match 'needs an interactive terminal\. Nothing was changed\.') $refused
        # "compose run" gives no terminal to a script. The same service with one, in a file of its own:
        Set-Content "$infrastructure/admin.yaml" @"
services:
  admin:
    extends: { file: app.yaml, service: backend }
    build: !reset null
    image: $project-backend
    container_name: $project-admin
    command: ["--cun.command=grant-first-admin"]
    stdin_open: true
    tty: true
"@
        $null = Invoke-Docker compose -p $project -f "$infrastructure/compose.yaml" -f "$infrastructure/admin.yaml" up -d --no-deps --no-build admin
        $terminal = Open-Terminal "$project-admin"
        $code = ''
        $steps = [ordered]@{
            'Email: ' = { 'second@example.test' }
            'Password: ' = { $newPassword }
            'Code: ' = {
                $script:code = [regex]::Match((Get-Mail 'message/latest').Text, '(?m)^\d{8}\s*$').Value.Trim()
                # At once, because every later step can fail and print the screen.
                if ($script:code) { $secrets.Add($script:code) }
                $script:code
            }
            'first admin: ' = { 'GRANT ADMIN' }
        }
        foreach ($question in $steps.Keys) {
            if (-not (Wait-Text $terminal $question)) { break }
            $bytes = [Text.Encoding]::UTF8.GetBytes((& $steps[$question]) + "`n")
            $terminal.Stream.Write($bytes, 0, $bytes.Length); $terminal.Stream.Flush()
        }
        $null = Wait-Text $terminal 'Log in again'
        $terminal.Stream.Dispose()
        # Still running means that it asks something again.
        if (-not (Wait-Until { (Invoke-Docker inspect --format '{{.State.Running}}' "$project-admin") -eq 'false' } 30)) { $null = Invoke-Docker kill "$project-admin" }
        $exit = Invoke-Docker inspect --format '{{.State.ExitCode}}' "$project-admin"
        $screen = $terminal.Screen
        $roles = Invoke-Sql admin "SELECT string_agg(split_part(email, '@', 1) || ' ' || role, ',' ORDER BY role) FROM cun.user_account JOIN cun.user_role ON user_id = id WHERE email LIKE 'second@%'"
        $entry = Invoke-Sql admin "SELECT string_agg(concat_ws(' ', actor_type, action, details->>'role'), ',' ORDER BY id) FROM cun.audit_log"
        $session2 = Get-Cookie $logins[1] 'CUN_SESSION'
        $after = Get-Page '/api/v1/auth/me' @('-H', "Cookie: CUN_SESSION=$session2")
        if ($session2) { $secrets.Add($session2) }
        Add-Check 'command makes the first admin with both proofs, and ends the sessions of the account' ($exit -eq '0' -and $roles -eq 'second ADMIN,second CUSTOMER' -and
            $entry -eq 'ACCOUNT PASSWORD_CHANGED,ACCOUNT PASSWORD_RESET,COMMAND ROLE_GRANTED ADMIN' -and $after.Status -eq '401') "exit $exit, $roles, $entry, $($after.Status)`n$screen"
        Add-Check 'password and code are not on the screen' ($script:code -match '^\d{8}$' -and $screen -notmatch "$newPassword|$($script:code)")
        $example = "Code $($script:code). Other 12345678, longer 123456789."
        Add-Check 'report of a failed check hides the code, also one that the test has not read' ($script:code -and $secrets.Contains($script:code) -and
            (Format-Detail $example) -ceq 'Code ***. Other ***, longer 123456789.')
        $adminLog = $refused + $screen

        # The whole content of the database, with bytes as hexadecimal digits. This says whether a value exists, not in which column:
        # a second copy of a value that may be there stays unseen. StoredValuesTests compares the columns.
        $dump = 'PGPASSWORD=$(cat /run/secrets/db_admin_password) pg_dump --data-only -h 127.0.0.1 -U cun_admin -d cun "$@"'
        $content = Invoke-Compose exec -T db bash -c $dump
        $keys = Invoke-Compose exec -T db bash -c $dump _ -t cun.audit_log -t cun.auth_throttle
        function Test-Stored([string] $Value) { $Value -and ($content.Contains($Value) -or $content.Contains([Convert]::ToHexString([Text.Encoding]::UTF8.GetBytes($Value)).ToLower())) }
        $places = [ordered]@{ email = "mail$person"; name = "name$person"; street = "at$person"; phone = '0912345678'; session = $session; 'CSRF token' = $userToken
            'first name' = "Name$person"; password = "pass$person"; 'changed password' = $changedPassword; 'reset password' = $newPassword; 'reset link' = $resetToken; 'ended session' = $oldSession; 'guest token' = $token }
        $stored = @($places.Keys | Where-Object { Test-Stored $places[$_] }) -join ', '
        Add-Check 'database contains no password, link, code or ended session, and audit and counters no personal value' ($stored -ceq 'email, name, street, phone, session, CSRF token' -and $resetToken -and $oldSession -and
            $content -notmatch "(?<!\d)$($script:code)(?!\d)" -and $keys -match 'PASSWORD_CHANGED' -and $keys -notmatch "$person|@example|0912345678|\`$2a\`$" -and $content -match '\$2a\$') "Found: $stored"
        $null = Invoke-Docker rm "$project-refused" "$project-admin"

        $history = Invoke-Sql migration "SELECT string_agg(DISTINCT installed_by, ',') FROM flyway_schema_history"
        $sessions = Invoke-Sql admin "SELECT string_agg(DISTINCT usename, ',') FROM pg_stat_activity WHERE client_addr IS NOT NULL AND client_addr <> '127.0.0.1'"
        Add-Check 'migrations ran as cun_migration, the application works as cun_app' ($history -eq 'cun_migration' -and $sessions -eq 'cun_app') "$history $sessions"
        $given = Invoke-Compose exec -T backend sh -c 'ls /run/secrets; env'
        Add-Check 'backend gets two passwords as files, and not the one of the administrator' ($given -match '(?s)^CUN_DB_APP_PASSWORD\s+CUN_DB_MIGRATION_PASSWORD\s' -and $given -notmatch 'PASSWORD=|(?i)admin') (($given -split "`n" | Select-Object -First 4) -join ' ')
        $reach = 'web', 'backend' | ForEach-Object { Invoke-Compose exec -T $_ sh -c 'nc -z -w 2 db 5432 >/dev/null 2>&1 && echo yes || echo no' }
        Add-Check 'only the backend can reach the database' ("$reach" -eq 'no yes') "$reach"
        $reach = 'web', 'backend' | ForEach-Object { Invoke-Compose exec -T $_ sh -c 'nc -z -w 2 mail 1025 >/dev/null 2>&1 && echo yes || echo no' }
        $networks = $containers[3].NetworkSettings.Networks.PSObject.Properties.Name
        Add-Check 'only the backend can reach the emails, and Mailpit nothing else' ("$reach" -eq 'no yes' -and "$networks" -eq "$($project)_mail") "$reach $networks"

        # The same system as a person uses it. The values are only for this run, and the logs are searched for them at the end.
        $browser = [ordered]@{ CUN_URL = "http://localhost:$webPort"; CUN_MAIL_URL = "http://localhost:$mailPort"
            CUN_TEST_PASSWORD = "browser-$([guid]::NewGuid().ToString('N'))"; CUN_TEST_NEW_PASSWORD = "browser-$([guid]::NewGuid().ToString('N'))" }
        foreach ($name in 'CUN_TEST_PASSWORD', 'CUN_TEST_NEW_PASSWORD') { $secrets.Add($browser[$name]) }
        try {
            foreach ($name in $browser.Keys) { [Environment]::SetEnvironmentVariable($name, $browser[$name]) }
            # Each journey alone, because nginx and the backend count how often this computer registers and logs in.
            foreach ($journey in @(('system', 'a person registers, logs out in two tabs, resets the password and logs in with a browser'),
                    ('accounts', 'two tabs and two accounts never mix, whatever comes first or late'))) {
                $output = npm --prefix "$root/frontend" run --silent test:system -- "$($journey[0]).spec.ts" 2>&1 | Out-String
                $passed = $LASTEXITCODE -eq 0 -and $output -match '1 passed'
                if (-not $passed) {
                    # What the page showed, and what nginx answered. Otherwise a failure on another computer cannot be explained.
                    $pages = Get-ChildItem "$root/frontend/node_modules/.cache/browser-system" -Recurse -Filter error-context.md -ErrorAction Ignore | Get-Content -Raw
                    $output += [regex]::Matches("$pages", '(?s)```yaml.*?```').Value + (Invoke-Compose logs --no-log-prefix --tail 40 web) -join [Environment]::NewLine
                }
                Add-Check $journey[1] $passed $output
                # nginx forgets its counts at a restart.
                $null = Invoke-Compose restart --no-deps web
                if (-not (Wait-Until { Test-Health $up })) { throw 'nginx did not come back.' }
            }
        }
        finally { foreach ($name in $browser.Keys) { [Environment]::SetEnvironmentVariable($name, $null) } }

        # The files of the images themselves, not of the running containers.
        $content = Invoke-Compose exec -T backend sh -c 'find /app -type f; find / -xdev \( -name "*.java" -o -name ".env*" -o -name ".m2" -o -name "mvnw" \) 2>/dev/null; true'
        $content += Invoke-Compose exec -T web sh -c 'find /srv/cun -type f; find / -xdev \( -name node_modules -o -name ".env*" -o -name "*.tsx" \) 2>/dev/null; grep -rlE "mockServiceWorker|vitest|msw" /srv/cun || true'
        Add-Check 'images contain no source, test code or settings file' ($content -match 'cun-backend\.jar' -and $content -match 'index\.html' -and
            $content -match 'swagger-annotations' -and $content -notmatch '(?i)springdoc|swagger-(core|models|ui)|testcontainers|modulith|junit|mockito|fixture|\.java\b|\.env|\.m2|node_modules|\.tsx|mvnw|\.map\b|mockServiceWorker') $content

        # Faults. The page must open in each of them.
        $null = Invoke-Sql migration "CREATE TABLE probe AS SELECT 'kept' AS value"
        # Three times, because a connection that broke can stay in the pool: the database stops and returns while somebody is logged in (ID-21).
        $cookie = '-H', "Cookie: CUN_SESSION=$session"
        function Get-Mine { (Get-Page '/api/v1/auth/me' $cookie), (Get-Page '/api/v1/me/addresses' $cookie) }
        # Without the times, which each request changes.
        function Get-Stored { Invoke-Sql admin "SELECT md5((SELECT string_agg(a::text, '|' ORDER BY id) FROM cun.user_account a) || (SELECT string_agg(d::text, '|' ORDER BY id) FROM cun.address d) || (SELECT string_agg(primary_id || session_id, '|' ORDER BY primary_id) FROM cun.spring_session))" }
        $mine = Get-Mine
        $stored = Get-Stored
        $ready = "$($mine.Status)" -eq '200 200' -and ($mine[1].Body | ConvertFrom-Json).items.Count -eq 1 -and $stored -match '^[0-9a-f]{32}$'
        $faults, $returns = [Collections.Generic.List[string]]::new(), [Collections.Generic.List[string]]::new()
        $page = $true
        foreach ($round in 1..3) {
            $down = [Diagnostics.Stopwatch]::StartNew()
            $null = Invoke-Compose stop db
            $answers = @(Get-Mine) + (Send-Mine PATCH '' @{ displayName = 'Changed during the fault' })
            $health = Get-Page '/api/actuator/health'
            $page = $page -and (Test-Start '/status')
            foreach ($answer in $answers) {
                $problem = $answer.Body | ConvertFrom-Json -ErrorAction Ignore
                # Exit 0: the answer is complete. A deleted cookie would log the person out because of the fault.
                if ($answer.Exit -ne 0 -or $answer.Status -notin '500', '503' -or $answer.Headers['Content-Type'] -ne 'application/problem+json' -or $problem.requestId -ne "$($answer.Headers['X-Request-ID'])" -or
                    $answer.Headers['Set-Cookie'] -or $answer.Body -match "(?i)sql|jdbc|hikari|postgres|exception|\tat |$person|$session") { $faults.Add("round ${round}: exit $($answer.Exit), $($answer.Status), $($problem.code), cookies $(@($answer.Headers['Set-Cookie'] | Where-Object { $_ }).Count)") }
            }
            if ("$($health.Body) $($health.Status)" -ne '{"status":"DOWN"} 503') { $faults.Add("round ${round}: health $($health.Status)") }
            $null = Invoke-Compose start db
            $downtime = $down.Elapsed.TotalSeconds
            $back = [Diagnostics.Stopwatch]::StartNew()
            $healthy = $private = $null
            $seen = [Collections.Generic.List[string]]::new()
            while ($back.Elapsed.TotalSeconds -lt 60 -and -not ($null -ne $healthy -and $null -ne $private)) {
                if ($null -eq $healthy -and (Test-Health $up)) { $healthy = $back.Elapsed.TotalSeconds }
                if ($null -eq $private) { $answer = Get-Page '/api/v1/me/addresses' $cookie; $seen.Add($answer.Status); if ($answer.Status -eq '200') { $private = $back.Elapsed.TotalSeconds } }
                Start-Sleep -Milliseconds 250
            }
            $after = Get-Mine
            Write-Host ('      round {0}: database away {1:n1} s, private API {2}, health {3}; after the start: health {4:n1} s, private API {5:n1} s ({6})' -f $round, $downtime, "$($answers.Status)", $health.Status, $healthy, $private, "$seen")
            if ($null -eq $healthy -or $null -eq $private -or $seen -contains '401' -or $after[0].Body -cne $mine[0].Body -or $after[1].Body -cne $mine[1].Body -or (Get-Stored) -ne $stored) { $returns.Add("round ${round}: health $healthy, private $private, $seen, $($after.Status)") }
        }
        Add-Check 'database stopped: health is 503 without details, the page opens' ($page -and -not ($faults -match 'health'))
        Add-Check 'database stopped: somebody who is logged in gets a complete error without details, and stays logged in' ($ready -and -not $faults) "$ready $($faults -join '; ')"
        Add-Check 'database back: backend recovers without a restart' ((Test-Health $up) -and (Get-Container backend).State.StartedAt -eq $containers[1].State.StartedAt)
        Add-Check 'database back: the same session works, and nothing has changed' ($ready -and -not $returns) ($returns -join '; ')

        $null = Invoke-Compose stop backend
        $stopped = Get-Container backend
        Add-Check 'backend ends its work before it stops' ($stopped.State.ExitCode -eq 143 -and (Invoke-Compose logs backend) -match 'Graceful shutdown complete') "exit code $($stopped.State.ExitCode)"
        $null = Invoke-Compose restart --no-deps web
        $ready = Wait-Until { Test-Start '/status' }
        $gateway = Get-Page '/api/actuator/health'
        Add-Check 'backend stopped: nginx even starts, the page opens, the API is 502 without request ID' ($ready -and $gateway.Status -eq '502' -and -not $gateway.Headers['X-Request-ID'] -and $gateway.Body -notmatch 'backend|nginx/\d') "$ready $($gateway.Status) $($gateway.Body)"
        [IO.File]::WriteAllText("$work/mine.json", 'x' * ($limit + 1))
        $alone = Get-Page '/api/v1/unknown' @('-H', 'Expect:', '-H', 'Content-Type: application/json', '--data-binary', "@$work/mine.json")
        Add-Check 'backend stopped: nginx refuses a body that is too large by itself' ($alone.Status -eq '413' -and ($alone.Body | ConvertFrom-Json).code -eq 'CONTENT_TOO_LARGE') "$($alone.Status) $($alone.Body)"
        $web = Get-Container web
        # The logs of a container disappear with it. This one has registered and logged in.
        $log = Invoke-Compose logs --no-log-prefix backend
        $null = Invoke-Compose up -d --wait --force-recreate --no-deps backend
        Add-Check 'new backend container: nginx finds it without a restart' ((Wait-Until { Test-Health $up } 15) -and (Get-Container web).State.StartedAt -eq $web.State.StartedAt)

        # The session is in the database. Afterwards only the cookie of the ended session is left, as if somebody had copied it.
        $me = Get-Page '/api/v1/auth/me' @('-H', "Cookie: CUN_SESSION=$session")
        Add-Check 'session survives a new container' ($me.Status -eq '200' -and ($me.Body | ConvertFrom-Json).id -eq $accountId) "$($me.Status)"

        # The backend stops while its worker for reset links waits for a row that another transaction has locked (ID-14).
        $links = "SELECT count(*) || ' ' || (count(*) FILTER (WHERE used_at IS NULL)) FROM cun.password_reset_token"
        $linksBefore, $emailsBefore = (Invoke-Sql admin $links), (Get-Mail 'messages').total
        # Ends when it is told to, at the latest after two minutes.
        $null = Invoke-Compose exec -d db bash -c ('PGPASSWORD=$(cat /run/secrets/db_admin_password) PGAPPNAME=holder psql -h 127.0.0.1 -U cun_admin -d cun ' +
            "-c `"BEGIN; SELECT id FROM cun.user_account WHERE email = 'second@example.test' FOR NO KEY UPDATE; SELECT pg_sleep(120)`"")
        $locked = Wait-Until { (Invoke-Sql admin "SELECT count(*) FROM pg_stat_activity WHERE application_name = 'holder' AND wait_event = 'PgSleep'") -eq '1' }
        $asked = Send-Json 'password-reset-requests' @{ email = 'second@example.test' }
        $waiting = "SELECT count(*) FROM pg_stat_activity w JOIN pg_stat_activity h ON h.pid = ANY (pg_blocking_pids(w.pid)) WHERE w.usename = 'cun_app' AND h.application_name = 'holder'"
        $waits = Wait-Until { (Invoke-Sql admin $waiting) -eq '1' }
        $duration = [Diagnostics.Stopwatch]::StartNew()
        $null = Invoke-Compose stop backend
        $seconds = $duration.Elapsed.TotalSeconds
        $stopped = Get-Container backend
        $left = Invoke-Sql admin $waiting
        $null = Invoke-Sql admin "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE application_name = 'holder'"
        $free = Wait-Until { (Invoke-Sql admin "SELECT count(*) FROM pg_stat_activity WHERE usename = 'cun_app'") -eq '0' }
        $unchanged = (Invoke-Sql admin $links) -eq $linksBefore -and (Get-Mail 'messages').total -eq $emailsBefore
        Write-Host ('      stop with a waiting worker: {0:n1} s, exit code {1}, statements left in PostgreSQL {2}' -f $seconds, $stopped.State.ExitCode, $left)
        # 137 would mean that Docker had to kill it after 35 seconds.
        Add-Check 'backend stops by itself while its worker waits for the database, and leaves no link and no email' ($locked -and $asked.Status -eq '202' -and $waits -and $stopped.State.ExitCode -eq 143 -and $free -and $unchanged) `
            "$locked $($asked.Status) $waits, $seconds s, exit code $($stopped.State.ExitCode), $free $unchanged"
        $null = Invoke-Compose up -d --wait --no-deps backend
        $ready = Wait-Until { Test-Health $up }
        $asked = Send-Json 'password-reset-requests' @{ email = 'second@example.test' }
        Add-Check 'the next start sends a link again' ($ready -and $asked.Status -eq '202' -and (Wait-Until { (Get-Mail 'messages').total -eq $emailsBefore + 1 }) -and (Invoke-Sql admin $links) -ne $linksBefore) "$ready $($asked.Status)"
        # nginx forgets the two requests, so that the floods below are counted from zero.
        $null = Invoke-Compose restart --no-deps web
        if (-not (Wait-Until { Test-Health $up })) { throw 'nginx did not come back.' }

        $cookies = '-H', "Cookie: CUN_SESSION=$session; XSRF-TOKEN=$userToken", '-H', "X-XSRF-TOKEN: $userToken"
        $logout = Get-Page '/api/v1/auth/logout' (@('-X', 'POST') + $cookies)
        $replay = (Get-Page '/api/v1/auth/me' $cookies), (Get-Page '/api/v1/auth/logout' (@('-X', 'POST') + $cookies))
        Add-Check 'logout ends the session, also for a copy of its cookies' ($logout.Status -eq '204' -and "$($replay.Status)" -eq '401 401' -and
            "$(@($logout.Headers['Set-Cookie']) -match '^CUN_SESSION=;')" -match 'Max-Age=0' -and (Invoke-Sql admin 'SELECT count(*) FROM cun.spring_session') -eq '0') "$($logout.Status) $($replay.Status) $($logout.Headers['Set-Cookie'])"
        # Eleven at once. One more may pass if this takes longer than six seconds.
        $flood = 1..14 | ForEach-Object { Get-Page '/api/v1/auth/l%6Fgin?token=probe-in-query' ($json + @('-H', "X-Request-ID: login-flood-$_")) }
        $problem = $flood[-1].Body | ConvertFrom-Json
        Add-Check 'nginx stops a flood of logins after the first request and ten more' ("$($flood[0..10].Status)" -eq ((@('403') * 11) -join ' ') -and $flood[-1].Status -eq '429' -and $flood[-1].Headers['Retry-After'] -eq '6' -and
            $problem.code -eq 'RATE_LIMITED' -and $problem.instance -eq '/api/v1/auth/login' -and $problem.requestId -eq 'login-flood-14') "$($flood.Status) $($flood[-1].Body)"

        $flood = 1..8 | ForEach-Object { Get-Page '/api/v1/auth/password-reset-requests' $json }
        $flood += 1..14 | ForEach-Object { Get-Page '/api/v1/auth/password%2Dresets' $json }
        Add-Check 'nginx stops floods of both addresses for the reset' ("$($flood[0..5].Status) $($flood[8..18].Status)" -eq ((@('403') * 17) -join ' ') -and "$($flood[7, 21].Status)" -eq '429 429' -and
            "$($flood[7].Headers['Retry-After']) $($flood[21].Headers['Retry-After'])" -eq '12 6' -and $flood[21].Body -match '"instance":"/api/v1/auth/password-resets"') "$($flood.Status) $($flood[21].Body)"

        # nginx has forgotten its counts at its restart above; the database has not. Without a CSRF token the requests end before
        # the counter of the backend.
        # Five registrations above, three in the browser, and this one.
        $again = Get-Page '/api/v1/auth/register' $valid
        $counters = @(Get-Counter)
        Add-Check 'counter of the backend survives a new container' ($again.Status -eq '409' -and "$($counters[0])" -match '^9 ') "$($again.Status) $counters"
        $flood = 1..8 | ForEach-Object { Get-Page '/api/v1/auth/%72egister?token=probe-in-query' ($json + @('-H', "X-Request-ID: flood-test-$_")) }
        $limited = $flood[-1]
        $problem = $limited.Body | ConvertFrom-Json
        Add-Check 'nginx stops a flood after the first request and five more' ("$($flood.Status)" -eq '403 403 403 403 403 429 429 429') "$($flood.Status)"
        # The same fields and texts as an answer of the backend, so the client needs no second way to read it.
        Add-Check 'refusal of nginx has the error format, the request ID and the waiting time' ($limited.Headers['Content-Type'] -eq 'application/problem+json' -and
            $limited.Headers['X-Request-ID'] -eq 'flood-test-8' -and $limited.Headers['Retry-After'] -eq '12' -and $limited.Headers['Cache-Control'] -eq 'no-store' -and $limited.Headers['X-Content-Type-Options'] -eq 'nosniff' -and
            ($problem.PSObject.Properties.Name -join ' ') -eq 'type title status detail instance code requestId' -and $problem.type -eq 'about:blank' -and $problem.title -eq 'Too Many Requests' -and
            $problem.status -eq 429 -and $problem.detail -eq 'Too many attempts. Try again later.' -and $problem.instance -eq '/api/v1/auth/register' -and $problem.code -eq 'RATE_LIMITED' -and $problem.requestId -eq 'flood-test-8') "$($limited.Headers | ConvertTo-Json -Compress) $($limited.Body)"
        $strange = Get-Page '/api/v1/auth/register' ($json + @('-H', 'X-Request-ID: bad"id'))
        $id = ($strange.Body | ConvertFrom-Json).requestId
        Add-Check 'other addresses are not limited, and an unusable request ID is replaced' ((Test-Health $up) -and $strange.Status -eq '429' -and $id -match '^[0-9a-f]{32}$' -and $strange.Headers['X-Request-ID'] -eq $id) "$($strange.Status) $($strange.Body)"

        # No CSRF token and too many requests: a length in the header is checked before both, a body in chunks after them.
        [IO.File]::WriteAllText("$work/body.json", $large.PadRight($limit + 1))
        $data = '-H', 'Content-Type: application/json', '--data-binary', "@$work/body.json"
        $first = (Get-Page '/api/v1/auth/register' $data), (Get-Page '/api/v1/auth/register' ($data + $chunked))
        Add-Check 'announced size is checked before the limit for floods, a body in chunks after it' ("$($first.Status)" -eq '413 429') "$($first.Status)"

        $log += Invoke-Compose logs --no-log-prefix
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
        $text = $log + $adminLog + $build + (Invoke-Compose config) + (Invoke-Docker inspect @((Invoke-Compose ps -aq) -split '\s+')) + (Invoke-Docker history --no-trunc "$project-backend") + (Invoke-Docker history --no-trunc "$project-web")
        $lines = $log -split "`n"
        $wrong = [ordered]@{
            'a secret' = (Hide-Secret $text) -cne $text
            'a hash' = $text -match '\$2a\$'
            'the code of the command' = $text -match "(?<!\d)$($script:code)(?!\d)"
            'a query string' = $text -match 'probe-in-query'
            'no line of the denied request' = -not ($lines -match '"requestId":"stack-test-1".*"path":"/api/v1/unknown","status":"401"')
            'no line of the flood' = -not ($lines -match '"requestId":"flood-test-8".*"path":"/api/v1/auth/%72egister","status":"429"')
            'no line of the large body' = -not ($lines -match '"requestId":"size-test-1".*"path":"/api/v1/auth/register","status":"413","upstreamStatus":""')
            'no line of the login with the account' = -not ($lines -match 'Login succeeded' -match $accountId)
            'a forged address at a login' = [bool] ($lines -match 'Login (failed|succeeded)' -match '203\.0\.113')
        }
        $found = @($wrong.Keys | Where-Object { $wrong[$_] })
        Add-Check 'logs, settings and images show no password, token or query string' (-not $found) "$($found -join ', ')`n      $($lines -match 'probe-in-query|\$2a\$' -join "`n      ")"
    }
}
catch { Add-Check 'test ran to the end' $false "$_" }
finally {
    # Only this project's containers, networks, volume and images.
    $problem = ''
    docker ps -aq --filter "label=com.docker.compose.project=$project" 2>$null | ForEach-Object { $null = docker rm -f $_ 2>&1 }
    try { $null = Invoke-Compose down --volumes --rmi local } catch { $problem = "$_" }
    foreach ($name in $sources.Keys) { $null = docker rmi "$project-stage-$name" 2>&1 }
    try { $left = @(Get-ProjectResource) + @((Invoke-Docker images -q --filter "reference=$project-*") | Where-Object { $_ }) } catch { $left = @('unknown'); $problem += "$_" }
    Add-Check 'cleanup removed everything this test created' (-not $problem -and -not $left) "Left: $left. $problem"
    foreach ($name in $names) { Set-EnvironmentValue $name $before[$name] }
    Remove-Item -Recurse -Force -LiteralPath $work # Contains the passwords of the test.
}

$failed = @($results | Where-Object { -not $_ }).Count
if (-not $failed -and $results.Count -ne $expectedChecks) { Write-Host "FAIL  expected $expectedChecks checks"; $failed = 1 }
Write-Host "$($results.Count) checks, $failed failed."
exit [int]($failed -gt 0)
