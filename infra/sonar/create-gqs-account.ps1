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
# Creates the technical account "gqs-analyse" in SonarQube and a token for it: the one GQS uses (GQS_SONAR_TOKEN
# variable). The account is NOT an administrator: it can only run analyses and create projects.
# The administrator token of .env is only used to run this script: never give it to GQS.
# The script can be run again: the account is kept, and a new token replaces the old one (a token cannot be read again).
# The token is printed alone in the output, only once; messages go to the information stream.
# Administrator token: SONAR_TOKEN environment variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env (User Token, squ_).
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: .\infra\sonar\create-gqs-account.ps1 [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$Login = 'gqs-analyse'
$TokenName = 'gqs'
$SonarDir = $PSScriptRoot
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }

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

# Returns a random password: the account is only used with its token, the password is thrown away.
function Get-RandomPassword {
    $bytes = [byte[]]::new(24)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    return 'Gqs-' + [Convert]::ToHexString($bytes) + '-A1'
}

function New-GqsAccount {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if ($PSCmdlet.ShouldProcess($Login, 'Create the account')) {
        Invoke-SonarApi Post 'api/users/create' @{ login = $Login; name = 'GQS analyse'; password = (Get-RandomPassword) } | Out-Null
        Write-Information "Account $Login created." -InformationAction Continue
    }
}

# "scan": run analyses; "provisioning": create projects. No administration.
function Grant-GqsPermission {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Permission)
    if ($PSCmdlet.ShouldProcess($Login, "Grant '$Permission'")) {
        Invoke-SonarApi Post 'api/permissions/add_user' @{ login = $Login; permission = $Permission } | Out-Null
    }
}

function New-GqsToken {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if ($PSCmdlet.ShouldProcess($Login, 'Generate the token')) {
        $existing = (Invoke-SonarApi Get 'api/user_tokens/search' @{ login = $Login }).userTokens | Where-Object name -eq $TokenName
        if ($existing) {
            Invoke-SonarApi Post 'api/user_tokens/revoke' @{ login = $Login; name = $TokenName } | Out-Null
        }
        $generated = Invoke-SonarApi Post 'api/user_tokens/generate' @{ login = $Login; name = $TokenName; type = 'USER_TOKEN' }
        if (-not $generated.token) {
            throw "SonarQube did not return a token."
        }
        Write-Information "Account $Login ready (analysis and project creation, no administration)." -InformationAction Continue
        Write-Information 'Token below, shown only once: put it in the GQS_SONAR_TOKEN variable.' -InformationAction Continue
        Write-Output $generated.token
    }
}

$adminToken = Read-AdminToken
$script:AuthHeader = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${adminToken}:")) }

$known = (Invoke-SonarApi Get 'api/users/search' @{ q = $Login }).users | Where-Object login -eq $Login
if (-not $known) {
    New-GqsAccount
}
Grant-GqsPermission 'scan'
Grant-GqsPermission 'provisioning'
New-GqsToken
