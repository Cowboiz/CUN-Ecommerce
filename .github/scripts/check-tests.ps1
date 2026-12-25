#Requires -Version 7
<#
.SYNOPSIS
    Fails when test reports are missing, contain a failed or skipped test, or contain fewer tests than expected.
.DESCRIPTION
    A build can be green because tests did not run. Raise the minimum when tests are added; lower it only with a reason in the pull request.
#>
param([Parameter(Mandatory)] [string] $Path, [Parameter(Mandatory)] [int] $Minimum)
$ErrorActionPreference = 'Stop'
$cases = @(Get-ChildItem $Path -ErrorAction Ignore | ForEach-Object { ([xml](Get-Content -Raw $_)).SelectNodes('//testcase') })
$bad = @($cases | Where-Object { $_.SelectSingleNode('failure|error|skipped') })
Write-Host "$Path`: $($cases.Count) tests, $($bad.Count) failed or skipped, at least $Minimum expected."
if ($bad -or $cases.Count -lt $Minimum) { Write-Host "::error::Tests are missing, failed or skipped in $Path"; exit 1 }
