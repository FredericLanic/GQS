# Copyright (C) 2026  Frédéric Lanic
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as published
# by the Free Software Foundation, either version 3 of the License, or
# any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.
# Cleans up SonarQube: the projects created by GQS (key "gqs:owner:repo") that have not been analysed for a long time.
# Without -Delete, the script only SHOWS what it would delete. The other Sonar projects are never touched,
# and a GQS project that was never analysed is shown but kept.
# Deleting a project erases its history and the hotspots already reviewed; GQS creates it again at the next analysis.
# Do not run with -Delete while "gqs analyse" or "gqs process" is running.
# Administrator token: SONAR_TOKEN environment variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env (User Token, squ_).
# The gqs-analyse account cannot delete anything, and this script does not change its permissions.
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: .\infra\sonar\clean-gqs-projects.ps1 [-Days 90] [-Delete] [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param(
    [ValidateRange(1, 9999)][int]$Days = 90,
    [switch]$Delete
)

$ErrorActionPreference = 'Stop'
$SonarDir = $PSScriptRoot
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }
# The exact key GQS gives to a repository: the Sonar search finds "gqs:" anywhere in the name.
$GqsKey = '^gqs:[a-z0-9-]+:[a-z0-9._-]+$'
$PageSize = 500

# Returns the administrator token, from the environment or the .env file, and stops if it is missing.
function Read-AdminToken {
    if ($env:SONAR_TOKEN) {
        return $env:SONAR_TOKEN
    }
    $envFile = Join-Path $SonarDir '.env'
    if (Test-Path $envFile) {
        $line = Select-String -Path $envFile -Pattern '^SONAR_TOKEN=(.+)$' | Select-Object -First 1
        if ($line) {
            return $line.Matches[0].Groups[1].Value.Trim()
        }
    }
    throw "Administrator token not found: set SONAR_TOKEN, or add SONAR_TOKEN=… to $envFile."
}

# Turns a failed call to the Sonar API into a clear message.
function Get-SonarErrorMessage($ErrorRecord) {
    $response = $ErrorRecord.Exception.Response
    if (-not $response) {
        return "SonarQube cannot be reached at $SonarUrl. Is it started (start-sonar)?"
    }
    switch ([int]$response.StatusCode) {
        401 { return 'Administrator token refused: it is wrong or expired.' }
        403 { return "Administration permission missing: use a User Token of an administrator." }
        default {
            $detail = $ErrorRecord.ErrorDetails.Message
            return "SonarQube error $([int]$response.StatusCode): $detail"
        }
    }
}

# Calls the Sonar API; parameters are sent as a form for a POST, as a query string for a GET.
function Invoke-SonarApi([string]$Method, [string]$Path, [hashtable]$Parameters = @{}) {
    try {
        return Invoke-RestMethod -Method $Method -Uri "$SonarUrl/$Path" -Headers $script:AuthHeader -Body $Parameters
    } catch {
        throw (Get-SonarErrorMessage $_)
    }
}

# Returns the GQS projects that match the filter, all pages read.
function Get-GqsProject([hashtable]$Filter) {
    $page = 1
    do {
        $answer = Invoke-SonarApi Get 'api/projects/search' (@{ q = 'gqs:'; ps = $PageSize; p = $page } + $Filter)
        if ($null -eq $answer.paging.total) {
            throw 'Unexpected SonarQube answer: the project list cannot be read.'
        }
        $answer.components | Where-Object key -cmatch $GqsKey
        $more = $page * $PageSize -lt $answer.paging.total
        $page++
    } while ($more)
}

# Returns the day of the last analysis, whether PowerShell read it as a date or as text.
function Get-AnalysisDay($Project) {
    $date = $Project.lastAnalysisDate
    if (-not $date) { return '' }
    if ($date -is [datetime]) { return $date.ToString('yyyy-MM-dd') }
    return ([string]$date).Substring(0, 10)
}

# Prints a title with the number of projects, then the projects.
function Show-GqsProject([string]$Title, [object[]]$Project) {
    Write-Output "${Title}: $($Project.Count)"
    foreach ($one in $Project) {
        Write-Output "  $($one.key) $(Get-AnalysisDay $one)".TrimEnd()
    }
}

function Remove-GqsProject {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Key)
    if ($PSCmdlet.ShouldProcess($Key, 'Delete the Sonar project')) {
        Invoke-SonarApi Post 'api/projects/delete' @{ project = $Key } | Out-Null
        Write-Output "Deleted: $Key"
    }
}

$adminToken = Read-AdminToken
$script:AuthHeader = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${adminToken}:")) }
$limit = (Get-Date).AddDays(-$Days).ToString('yyyy-MM-dd')

# The date is checked again here: if Sonar ignored the filter, every project would be deleted.
$old = @(Get-GqsProject @{ analyzedBefore = $limit } | Where-Object {
        $day = Get-AnalysisDay $_
        $day -and [string]::CompareOrdinal($day, $limit) -lt 0
    })
$never = @(Get-GqsProject @{ onProvisionedOnly = 'true' })
Show-GqsProject "GQS projects not analysed since $limit ($Days days)" $old
Show-GqsProject 'GQS projects never analysed, kept' $never

if ($old.Count -eq 0) {
    Write-Output 'Nothing to delete.'
} elseif (-not $Delete) {
    Write-Output "Nothing was deleted. To delete the projects not analysed since $limit, add -Delete."
} else {
    foreach ($project in $old) {
        Remove-GqsProject $project.key
    }
}
