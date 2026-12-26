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

# Creates or updates the "GQS" quality gate in SonarQube, then makes it the default gate.
# The thresholds come from gqs-gate.conditions. The script can be run again: the result is the same.
# Token: SONAR_TOKEN environment variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env.
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: .\infra\sonar\create-gqs-gate.ps1 [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$GateName = 'GQS'
$SonarDir = $PSScriptRoot
$ConditionsFile = Join-Path $SonarDir 'gqs-gate.conditions'
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }

# Returns the Sonar token, from the environment or the .env file, and stops if it is missing.
function Read-SonarToken {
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
    throw "Sonar token not found: set SONAR_TOKEN, or add SONAR_TOKEN=… to $envFile."
}

# Turns a failed call to the Sonar API into a clear message.
function Get-SonarErrorMessage($ErrorRecord) {
    $response = $ErrorRecord.Exception.Response
    if (-not $response) {
        return "SonarQube cannot be reached at $SonarUrl. Is it started (start-sonar)?"
    }
    switch ([int]$response.StatusCode) {
        401 { return 'Sonar token refused: it is wrong or expired.' }
        403 { return "'Administer Quality Gates' permission missing: use a User Token of an administrator." }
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

# Reads the conditions of the threshold file: one per line, "metric operator threshold".
function Read-GateCondition {
    Get-Content $ConditionsFile |
        Where-Object { $_ -match '\S' -and $_ -notmatch '^\s*#' } |
        ForEach-Object {
            $fields = -split $_
            if ($fields.Count -ne 3) {
                throw "Invalid line in ${ConditionsFile}: '$_' (expected: metric operator threshold)."
            }
            [pscustomobject]@{ Metric = $fields[0]; Op = $fields[1]; Error = $fields[2] }
        }
}

# Checks every condition before touching the server, so that a gate is never left half done.
function Assert-GateConditionValid($Conditions) {
    $knownMetrics = (Invoke-SonarApi Get 'api/metrics/search' @{ ps = 500 }).metrics.key
    foreach ($condition in $Conditions) {
        if ($condition.Metric -notin $knownMetrics) {
            throw "Metric unknown to SonarQube: $($condition.Metric)."
        }
        if ($condition.Op -notin 'GT', 'LT') {
            throw "Invalid operator for $($condition.Metric): $($condition.Op) (GT or LT)."
        }
        if ($condition.Error -notmatch '^\d+(\.\d+)?$') {
            throw "Invalid threshold for $($condition.Metric): $($condition.Error)."
        }
    }
}

# Returns the quality gate of this name, or $null if it does not exist yet.
function Get-QualityGate([string]$Name) {
    $gate = (Invoke-SonarApi Get 'api/qualitygates/list').qualitygates | Where-Object name -eq $Name
    if (-not $gate) {
        return $null
    }
    return Invoke-SonarApi Get 'api/qualitygates/show' @{ name = $Name }
}

function New-QualityGate {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Name)
    if ($PSCmdlet.ShouldProcess($Name, 'Create the quality gate')) {
        Invoke-SonarApi Post 'api/qualitygates/create' @{ name = $Name } | Out-Null
    }
}

function Remove-GateCondition {
    [CmdletBinding(SupportsShouldProcess)]
    param($Condition)
    if ($PSCmdlet.ShouldProcess("$($Condition.metric) $($Condition.op) $($Condition.error)", 'Remove the condition')) {
        Invoke-SonarApi Post 'api/qualitygates/delete_condition' @{ id = $Condition.id } | Out-Null
    }
}

function Add-GateCondition {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$GateName, $Condition)
    if ($PSCmdlet.ShouldProcess("$($Condition.Metric) $($Condition.Op) $($Condition.Error)", 'Add the condition')) {
        Invoke-SonarApi Post 'api/qualitygates/create_condition' @{
            gateName = $GateName; metric = $Condition.Metric; op = $Condition.Op; error = $Condition.Error
        } | Out-Null
    }
}

function Set-DefaultQualityGate {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Name)
    if ($PSCmdlet.ShouldProcess($Name, 'Set as the default gate')) {
        Invoke-SonarApi Post 'api/qualitygates/set_as_default' @{ name = $Name } | Out-Null
    }
}

$token = Read-SonarToken
$script:AuthHeader = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${token}:")) }

$conditions = @(Read-GateCondition)
Assert-GateConditionValid $conditions

$gate = Get-QualityGate $GateName
if ($gate) {
    $gate.conditions | ForEach-Object { Remove-GateCondition $_ }
} else {
    New-QualityGate $GateName
}
$conditions | ForEach-Object { Add-GateCondition $GateName $_ }
Set-DefaultQualityGate $GateName

if (-not $WhatIfPreference) {
    Write-Output "Gate '$GateName' ready, set as default, with $($conditions.Count) conditions."
}
