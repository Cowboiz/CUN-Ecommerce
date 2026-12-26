#Requires -Version 7
<#
.SYNOPSIS
    Gives this copy of the repository its own settings files, passwords and Compose project.
.DESCRIPTION
    Creates infrastructure/.env and .env.backend with random passwords, a project name such as cun-1a2b3c4d5e6f, and an identity file
    with that name. Git ignores all three. Changes nothing when they exist. Never creates, changes or deletes anything in Docker.
.PARAMETER ExistingProject
    Only for a copy that was set up before projects had their own names: keeps its project and database, normally "cun".
    Also for a folder that was moved. Needs Docker, to see that the database exists and that no other folder uses it.
#>
param([ValidatePattern('^[a-z0-9][a-z0-9_-]*$')] [string] $ExistingProject)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked.
$infrastructure = Join-Path (Split-Path $PSScriptRoot -Parent) 'infrastructure'
. "$PSScriptRoot/workspace.ps1"

$settings = '.env', '.env.backend'
$present = @($settings | Where-Object { Test-Path "$infrastructure/$_" })
if ($present.Count -eq 1) { Stop-Script "Only infrastructure/$present exists. Restore the other settings file; the passwords of a database are in both." }
$project = Get-WorkspaceProject

if (-not $present) {
    if ($ExistingProject) { Stop-Script "This copy has no settings files, so it does not have the passwords of $ExistingProject. Run the script without -ExistingProject." }
    $project = "cun-$([guid]::NewGuid().ToString('N').Substring(0, 12))"
    foreach ($file in $settings) {
        Get-Content "$infrastructure/$file.example" | ForEach-Object {
            if ($_ -match '_PASSWORD=$') { $_ + [guid]::NewGuid().ToString('N') } elseif ($_ -eq 'CUN_PROJECT=') { $_ + $project } else { $_ }
        } | Set-Content -Encoding ascii "$infrastructure/$file"
    }
}
elseif ($ExistingProject) {
    if ($project -and $project -ne $ExistingProject) { Stop-Script "This copy already belongs to the project $project." }
    $created = docker volume inspect --format '{{.CreatedAt}}' "$($ExistingProject)_db-data" 2>$null
    if ($LASTEXITCODE -ne 0) { Stop-Script "Docker does not know the volume $($ExistingProject)_db-data, or is not running. Nothing was changed." }
    $foreign = @(Get-ForeignContainer $ExistingProject)
    if ($foreign) { Stop-Script "Another folder uses this project: $($foreign -join ', '). Nothing was changed." }
    if (-not $project) {
        # Leaves the passwords as they are.
        $text = [IO.File]::ReadAllText("$infrastructure/.env") -replace '(?m)^\s*CUN_PROJECT\s*=[^\n]*\n?'
        [IO.File]::WriteAllText("$infrastructure/.env", "CUN_PROJECT=$ExistingProject`n$text")
    }
    $project = $ExistingProject
    Write-Host "Keeps the database volume $($project)_db-data, created $created."
}
elseif (-not $project) {
    Stop-Script @'
This copy was set up before each copy had a project of its own. Nothing was changed.
If its database is the one of the project "cun", keep it with:
    pwsh -File scripts/init-workspace.ps1 -ExistingProject cun
Do this in one copy only: the one whose passwords belong to that database.
'@
}
elseif (-not (Test-Path (Get-IdentityFile $project)) -or (Get-IdentityFolder $project) -ne $infrastructure) {
    Stop-Script @"
The settings files name the project $project, but it belongs to another folder: $((Get-IdentityFolder $project) ?? 'unknown'). Nothing was changed.
If you MOVED this folder:  pwsh -File scripts/init-workspace.ps1 -ExistingProject $project
If you COPIED it:          delete .env, .env.backend and .env.workspace-$project in the infrastructure folder of this copy, then run this script again.
"@
}

if ((Get-IdentityFolder $project) -ne $infrastructure) { Set-Content -Encoding utf8 (Get-IdentityFile $project) "# $infrastructure" }
Write-Host "Workspace: $infrastructure`nProject:   $project"
foreach ($name in 'COMPOSE_PROJECT_NAME', 'CUN_PROJECT') {
    $value = [Environment]::GetEnvironmentVariable($name)
    if ($value -and $value -ne $project) { Write-Host "WARNING: this window sets $name=$value, so Compose will refuse to start. Remove it: Remove-Item Env:$name" -ForegroundColor Yellow }
}
