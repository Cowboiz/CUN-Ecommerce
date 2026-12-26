# Shared by init-workspace.ps1 and reset-database.ps1, which load it with ". file" and define $infrastructure first.

function Stop-Script([string] $Message) { Write-Host "STOPPED: $Message" -ForegroundColor Yellow; exit 1 }

# The project that .env names, or nothing.
function Get-WorkspaceProject {
    $lines = @(Get-Content "$infrastructure/.env" -ErrorAction Ignore | Where-Object { $_ -match '^\s*CUN_PROJECT\s*=' })
    if ($lines.Count -gt 1) { Stop-Script 'infrastructure/.env contains CUN_PROJECT more than once.' }
    if ($lines) { ($lines[0] -split '=', 2)[1].Trim() }
}
function Get-IdentityFile([string] $Project) { "$infrastructure/.env.workspace-$Project" }
# The folder for which the identity was created. A copied folder also contains the identity, but has another path.
function Get-IdentityFolder([string] $Project) {
    $line = Get-Content (Get-IdentityFile $Project) -Encoding utf8 -TotalCount 1 -ErrorAction Ignore
    if ($line) { $line -replace '^# ' }
}
# Containers of this project or on its volume that another folder has created.
function Get-ForeignContainer([string] $Project) {
    $ids = @(docker ps -aq --no-trunc --filter "label=com.docker.compose.project=$Project") + @(docker ps -aq --no-trunc --filter "volume=$($Project)_db-data")
    if ($LASTEXITCODE -ne 0) { Stop-Script 'Docker does not answer. Start Docker Desktop.' }
    foreach ($id in $ids | Sort-Object -Unique) {
        $container = (docker inspect $id | ConvertFrom-Json)[0]
        $folder = $container.Config.Labels.'com.docker.compose.project.working_dir'
        if ($container.Config.Labels.'com.docker.compose.project' -ne $Project -or -not $folder -or [IO.Path]::GetFullPath($folder) -ne $infrastructure) { "$($container.Name.Trim('/')) from $folder" }
    }
}
