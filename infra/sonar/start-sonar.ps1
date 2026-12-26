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

# Starts the local SonarQube server of GQS and waits until it is ready.
# Usage: .\infra\sonar\start-sonar.ps1

$ErrorActionPreference = 'Stop'
$SonarDir = $PSScriptRoot
$EnvFile = Join-Path $SonarDir '.env'
$StatusUrl = 'http://localhost:9000/api/system/status'
$TimeoutSeconds = 300

# Creates .env from the template, with a random database password.
function New-EnvFile {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if (-not $PSCmdlet.ShouldProcess($EnvFile, 'Create the .env file')) {
        return
    }
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $password = [Convert]::ToBase64String($bytes) -replace '[+/=]', ''
    (Get-Content (Join-Path $SonarDir '.env.example')) -replace '^SONAR_DB_PASSWORD=.*', "SONAR_DB_PASSWORD=$password" |
        Set-Content -Path $EnvFile -Encoding utf8
    Write-Output ".env file created with a random password."
}

# Returns the server status (UP, STARTING…), or $null if it does not answer yet.
function Get-SonarStatus {
    try {
        return Invoke-RestMethod -Uri $StatusUrl -TimeoutSec 5
    } catch {
        return $null
    }
}

# Waits until the server answers UP, or stops with an error after the timeout.
function Wait-SonarUp {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $status = Get-SonarStatus
        if ($status -and $status.status -eq 'UP') {
            return $status
        }
        Start-Sleep -Seconds 5
    }
    throw "SonarQube is not ready after $TimeoutSeconds s. See: docker compose logs sonarqube"
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker was not found. Install Docker Desktop, then run this script again.'
}
if (-not (Test-Path $EnvFile)) {
    New-EnvFile
}

docker compose --project-directory $SonarDir up -d
if ($LASTEXITCODE -ne 0) {
    throw 'docker compose up failed.'
}

Write-Output 'Waiting for SonarQube to start (1 to 3 minutes)…'
$status = Wait-SonarUp
Write-Output "SonarQube $($status.version) is ready: http://localhost:9000"
