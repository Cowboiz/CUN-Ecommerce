<#
.SYNOPSIS
  Prepares the current PowerShell window for CUN: Java 21, the Node.js version in .node-version, and the Maven cache.
.DESCRIPTION
  Changes environment variables of this window only. Closing the window undoes everything.
  Machine paths come from scripts/dev-env.local.psd1 (not committed) or CUN_* environment variables.
  See docs/DEVELOPMENT_ENVIRONMENT.md.
.EXAMPLE
  . .\scripts\activate-dev.ps1
#>
[CmdletBinding()]
param()

# The child scope keeps helper variables and preferences out of the caller's window.
& {
    param([string] $ScriptDir)

    Set-StrictMode -Version 2.0
    $ErrorActionPreference = 'Stop'
    $requiredJavaMajor = 21
    $help = 'See docs/DEVELOPMENT_ENVIRONMENT.md.'

    # On failure every variable is restored, so the window is never left half activated.
    $names = 'Path', 'JAVA_HOME', 'MAVEN_USER_HOME', 'MAVEN_ARGS', 'FNM_DIR', 'FNM_MULTISHELL_PATH',
        'FNM_VERSION_FILE_STRATEGY', 'FNM_LOGLEVEL', 'FNM_NODE_DIST_MIRROR', 'FNM_COREPACK_ENABLED',
        'FNM_RESOLVE_ENGINES', 'FNM_ARCH', 'CUN_FNM_LINK', 'COMPOSE_PROJECT_NAME', 'CUN_PROJECT'
    $previousNode = $null
    $before = @{}
    foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable($name) }

    # Puts a folder first in PATH and removes earlier copies, so repeated runs do not grow PATH.
    function Set-PathFirst([string] $Folder) {
        $rest = $env:Path -split ';' | Where-Object { $_ -and $_.TrimEnd('\') -ne $Folder.TrimEnd('\') }
        $env:Path = (@($Folder) + @($rest)) -join ';'
    }

    try {
        # 1. Settings: an environment variable wins over the local file.
        $localFile = Join-Path $ScriptDir 'dev-env.local.psd1'
        $local = @{}
        if (Test-Path -LiteralPath $localFile) { $local = Import-PowerShellDataFile -LiteralPath $localFile }

        function Get-Setting([string] $Key, [string] $Variable) {
            $value = [Environment]::GetEnvironmentVariable($Variable)
            if (-not $value -and $local.ContainsKey($Key)) { $value = $local[$Key] }
            return $value
        }
        $javaHome = Get-Setting 'JavaHome' 'CUN_JAVA_HOME'
        $fnmExe = Get-Setting 'FnmExe' 'CUN_FNM_EXE'
        $fnmDir = Get-Setting 'FnmDir' 'CUN_FNM_DIR'
        $mavenCache = Get-Setting 'MavenCache' 'CUN_MAVEN_CACHE'

        # 2. Java
        if (-not $javaHome) {
            throw "JavaHome is not set. Copy scripts/dev-env.example.psd1 to scripts/dev-env.local.psd1 and edit it. $help"
        }
        $java = Join-Path $javaHome 'bin\java.exe'
        $javac = Join-Path $javaHome 'bin\javac.exe'
        foreach ($exe in $java, $javac) {
            if (-not (Test-Path -LiteralPath $exe)) { throw "Not found: $exe. JavaHome must be a full JDK. $help" }
        }
        $javaVersion = (& $java --version | Select-Object -First 1) -replace '^\S+\s+(\S+).*$', '$1'
        $javacVersion = (& $javac --version | Select-Object -First 1) -replace '^\S+\s+(\S+).*$', '$1'
        foreach ($version in $javaVersion, $javacVersion) {
            if (($version -split '\.')[0] -ne "$requiredJavaMajor") {
                throw "CUN needs Java $requiredJavaMajor, but $javaHome contains $version. $help"
            }
        }

        # 3. Node.js through fnm
        if (-not $fnmExe) {
            $found = Get-Command fnm -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($found) { $fnmExe = $found.Source }
        }
        if (-not $fnmExe -or -not (Test-Path -LiteralPath $fnmExe)) { throw "fnm not found (FnmExe: '$fnmExe'). $help" }
        $nodeFile = Join-Path (Split-Path $ScriptDir -Parent) '.node-version'
        if (-not (Test-Path -LiteralPath $nodeFile)) { throw "Not found: $nodeFile" }
        $nodeVersion = (Get-Content -LiteralPath $nodeFile -TotalCount 1).Trim().TrimStart('v')

        if ($fnmDir) { $env:FNM_DIR = $fnmDir }
        # Checked first, because "fnm use" would stop and ask a question for a missing version.
        if (-not (& $fnmExe list | Select-String -SimpleMatch "v$nodeVersion" -Quiet)) {
            throw "Node.js $nodeVersion is not installed in fnm. $help"
        }
        # fnm selects a version by changing a link folder. Child processes inherit the variable that names it, so using an
        # inherited link would also change Node.js in the parent window. Only a link created by this process is reused.
        $inheritedLink = $env:FNM_MULTISHELL_PATH
        if ($inheritedLink -and $env:CUN_FNM_LINK -eq "$PID|$inheritedLink" -and (Test-Path -LiteralPath $inheritedLink)) {
            $previousNode = & $fnmExe current
        }
        else {
            & $fnmExe env --shell powershell | Out-String | Invoke-Expression
            if (-not $env:FNM_MULTISHELL_PATH -or $env:FNM_MULTISHELL_PATH -eq $inheritedLink) {
                throw 'fnm did not create a link for this window.'
            }
            if ($inheritedLink) { $env:Path = @($env:Path -split ';' | Where-Object { $_ -ne $inheritedLink }) -join ';' }
            $env:CUN_FNM_LINK = "$PID|$env:FNM_MULTISHELL_PATH"
        }
        & $fnmExe use $nodeVersion --log-level error
        if ($LASTEXITCODE -ne 0) { throw "fnm could not select Node.js $nodeVersion." }
        Set-PathFirst $env:FNM_MULTISHELL_PATH
        Set-PathFirst (Split-Path $fnmExe -Parent)

        $env:JAVA_HOME = $javaHome
        Set-PathFirst (Join-Path $javaHome 'bin')

        # 4. Maven cache (optional): wrapper downloads and the local repository
        if ($mavenCache) {
            if ($mavenCache -match '\s') { throw "MavenCache must not contain spaces: $mavenCache" }
            New-Item -ItemType Directory -Force -Path $mavenCache | Out-Null  # no effect when it exists
            $env:MAVEN_USER_HOME = $mavenCache
            $kept = "$env:MAVEN_ARGS" -split '\s+' | Where-Object { $_ -and $_ -notlike '-Dmaven.repo.local=*' }
            $env:MAVEN_ARGS = (@($kept) + "-Dmaven.repo.local=$(Join-Path $mavenCache 'repository')") -join ' '
        }

        # 5. Check what this window really resolves
        $link = $env:FNM_MULTISHELL_PATH
        $expected = [ordered]@{ java = $java; javac = $javac; node = "$link\node.exe"; npm = "$link\npm.cmd" }
        foreach ($name in $expected.Keys) {
            $command = Get-Command $name -ErrorAction SilentlyContinue | Select-Object -First 1
            if (-not $command) { throw "$name cannot be found after activation." }
            if ('Application', 'ExternalScript' -notcontains "$($command.CommandType)") {
                throw "$name is hidden by a PowerShell $("$($command.CommandType)".ToLower()) in this window. Remove it, or use a new window."
            }
            # npm has several shims (npm.ps1, npm.cmd), so the folder is compared, not the file.
            if ((Split-Path $command.Source) -ne (Split-Path $expected[$name])) { throw "Another $name is used: $($command.Source)" }
        }
        $activeNode = & $expected['node'] --version
        if ($LASTEXITCODE -ne 0 -or $activeNode -ne "v$nodeVersion") { throw "Expected Node.js v$nodeVersion, but found '$activeNode'." }

        # npm's shim prefers an npm installed in the global prefix, which may not fit this Node.js version.
        $bundledNpm = (Get-Content -Raw -LiteralPath "$link\node_modules\npm\package.json" | ConvertFrom-Json).version
        $npmVersion = "$(& $expected['npm'] --version)".Trim()
        if ($LASTEXITCODE -ne 0) { throw "npm does not run (exit code $LASTEXITCODE)." }
        if ($npmVersion -ne $bundledNpm) {
            throw "npm $npmVersion is used instead of npm $bundledNpm, which belongs to Node.js $nodeVersion. Is another npm installed globally? $help"
        }

        # 6. The project of this copy comes only from infrastructure/.env. With COMPOSE_PROJECT_NAME, "docker compose down" would
        # even ignore a refused configuration and stop or delete the project of that name.
        $removed = @('COMPOSE_PROJECT_NAME', 'CUN_PROJECT' | Where-Object { Test-Path "Env:$_" })
        foreach ($name in $removed) { Remove-Item "Env:$name" }

        Write-Host 'CUN development environment is active in this window.' -ForegroundColor Green
        Write-Host "  Java    $javaVersion  ($javaHome)"
        Write-Host "  Node.js $nodeVersion, npm $npmVersion"
        if ($mavenCache) { Write-Host "  Maven   cache in $mavenCache" }
        if ($removed) { Write-Host "  Removed from this window: $($removed -join ', ') (see infrastructure/README.md)" }
    }
    catch {
        # Remove, not "set to nothing": PowerShell would store an empty value, which fnm rejects next time.
        foreach ($name in $names) {
            if ($null -eq $before[$name]) { Remove-Item "Env:$name" -ErrorAction SilentlyContinue }
            else { Set-Item "Env:$name" $before[$name] }
        }
        # A reused link is a folder, not a variable, so its Node.js version has to be selected again.
        if ($previousNode -and $previousNode -ne 'none') { & $fnmExe use $previousNode --log-level error | Out-Null }
        throw "CUN environment was not activated: $($_.Exception.Message)"
    }
} $PSScriptRoot
