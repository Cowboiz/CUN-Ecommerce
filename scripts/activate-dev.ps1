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
        'FNM_RESOLVE_ENGINES', 'FNM_ARCH'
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
        # Reuse the link of an earlier activation instead of creating a new one each time.
        if (-not $env:FNM_MULTISHELL_PATH -or -not (Test-Path -LiteralPath $env:FNM_MULTISHELL_PATH)) {
            & $fnmExe env --shell powershell | Out-String | Invoke-Expression
        }
        else { $previousNode = & $fnmExe current }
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
        $actual = [ordered]@{}
        foreach ($name in 'java', 'javac', 'node', 'npm') {
            $command = Get-Command $name -ErrorAction SilentlyContinue | Select-Object -First 1
            if (-not $command) { throw "$name cannot be found after activation." }
            $actual[$name] = $command.Source
        }
        if ($actual['java'] -ne $java -or $actual['javac'] -ne $javac) { throw "Another Java is used: $($actual['java'])" }
        $activeNode = & $actual['node'] --version
        if ($activeNode -ne "v$nodeVersion") { throw "Expected Node.js v$nodeVersion, but found $activeNode at $($actual['node'])" }

        Write-Host 'CUN development environment is active in this window.' -ForegroundColor Green
        Write-Host "  Java    $javaVersion  ($javaHome)"
        Write-Host "  Node.js $nodeVersion"
        if ($mavenCache) { Write-Host "  Maven   cache in $mavenCache" }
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
