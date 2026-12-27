#Requires -Version 7
<#
.SYNOPSIS
    Writes the list of common passwords that registration refuses.
.DESCRIPTION
    Takes one file of SecLists, at a fixed version and with a fixed checksum, and keeps the entries that the length rule alone
    would accept. Run it only to change the version or the selection, then review the difference. The application and the build
    never download anything.
#>
$ErrorActionPreference = 'Stop'
$version = '2026.2'
$sha256 = '424a3e03a17df0a2bc2b3ca749d81b04e79d59cb7aeec8876a5a3f308d0caf51'
$source = "https://raw.githubusercontent.com/danielmiessler/SecLists/$version/Passwords/Common-Credentials/xato-net-10-million-passwords-1000000.txt"
# Sorted by frequency. Further down are passwords that hardly anybody shares, some with names in them.
$ranks = 300000

$download = New-TemporaryFile
try {
    Invoke-WebRequest $source -OutFile $download
    if ((Get-FileHash $download -Algorithm SHA256).Hash -ne $sha256) { throw 'The file is not the expected one.' }
    $entries = Get-Content $download -Encoding utf8 -TotalCount $ranks |
        ForEach-Object { $_.Normalize([Text.NormalizationForm]::FormC).ToLowerInvariant() } |
        # An "@" can be the email address of a person.
        Where-Object { $_.Length -ge 15 -and $_ -notmatch '@|^# ' } | Select-Object -Unique
}
finally { Remove-Item $download }

$header = @"
# Common passwords with 15 or more characters, in lower case. Written by scripts/update-common-passwords.ps1.
# Source: SecLists $version, xato-net-10-million-passwords-1000000.txt, the first $ranks lines
# (https://github.com/danielmiessler/SecLists). $($entries.Count) entries.
#
# MIT License
#
# Copyright (c) 2018 Daniel Miessler
#
# Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation
# files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy,
# modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
# Software is furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in all copies or substantial portions of the
# Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
# WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
# COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
# ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
"@ -split '\r?\n'
$target = "$PSScriptRoot/../backend/src/main/resources/passwords/common.txt"
[IO.File]::WriteAllText($target, (($header + $entries) -join "`n") + "`n")
Write-Host "$($entries.Count) entries."
