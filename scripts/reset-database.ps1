#Requires -Version 7
<#
.SYNOPSIS
    Deletes the development database of this copy of the repository, after a confirmation.
.DESCRIPTION
    Shows the project and the volume and asks for the name of the project. Refuses when the volume or a container on it does not
    belong to this folder. Deletes exactly that one volume; images and other projects stay. Cannot be undone.
.PARAMETER ConfirmProject
    Name of the project, instead of typing it.
#>
param([string] $ConfirmProject)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false # Exit codes are checked.
$infrastructure = Join-Path (Split-Path $PSScriptRoot -Parent) 'infrastructure'
. "$PSScriptRoot/workspace.ps1"

$project = Get-WorkspaceProject
if (-not $project) { Stop-Script 'This copy has no identity. Run scripts/init-workspace.ps1 first. Nothing was deleted.' }
if ((Get-IdentityFolder $project) -ne $infrastructure) { Stop-Script "The project $project belongs to another folder. Run scripts/init-workspace.ps1 to see what to do. Nothing was deleted." }
foreach ($name in 'COMPOSE_PROJECT_NAME', 'CUN_PROJECT') {
    $value = [Environment]::GetEnvironmentVariable($name)
    if ($value -and $value -ne $project) { Stop-Script "This window sets $name=$value, but this copy is $project. Remove the variable. Nothing was deleted." }
}
$volume = "$($project)_db-data"
$found = docker volume inspect $volume 2>$null | ConvertFrom-Json
if ($LASTEXITCODE -ne 0) { Stop-Script "Docker does not know the volume $volume, or is not running. Nothing was deleted." }
if ($found[0].Labels.'com.docker.compose.project' -ne $project -or $found[0].Labels.'com.docker.compose.volume' -ne 'db-data') { Stop-Script "The volume $volume was not created by this project. Nothing was deleted." }
$foreign = @(Get-ForeignContainer $project)
if ($foreign) { Stop-Script "Another folder uses this project: $($foreign -join ', '). Nothing was deleted." }

Write-Host "Workspace: $infrastructure`nProject:   $project`nVolume:    $volume, created $($found[0].CreatedAt)`nThis deletes ALL data in this database. It cannot be undone."
if (-not $ConfirmProject) { $ConfirmProject = Read-Host 'Type the name of the project to delete its database' }
if ($ConfirmProject -cne $project) { Stop-Script "The name is not $project. Nothing was deleted." }

docker compose -f "$infrastructure/compose.yaml" down
if ($LASTEXITCODE -ne 0) { Stop-Script 'Compose could not stop the project. The volume was not deleted.' }
$null = docker volume rm $volume
if ($LASTEXITCODE -ne 0) { Stop-Script "Docker could not delete $volume." }
Write-Host "Deleted $volume. The next start creates an empty database."
