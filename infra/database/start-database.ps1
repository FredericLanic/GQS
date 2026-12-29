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

# Starts the PostgreSQL database of GQS and waits until it accepts connections.
# Usage: .\infra\database\start-database.ps1

$ErrorActionPreference = 'Stop'
$DatabaseDir = $PSScriptRoot
$EnvFile = Join-Path $DatabaseDir '.env'
$Volume = 'gqs-database_postgresql'
$TimeoutSeconds = 120

# Creates .env from the template, with a random password.
function New-EnvFile {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    # The password is set when the volume is created: a new one would not open an existing database.
    $existing = docker volume ls --quiet --filter "name=^$Volume`$"
    if ($LASTEXITCODE -ne 0) {
        throw 'docker volume ls failed. Is Docker running?'
    }
    if ($existing) {
        throw "$EnvFile is missing but the database already exists (volume $Volume). Restore it: GQS_DB_PASSWORD= followed by the content of ~/.gqs/database.password."
    }
    if (-not $PSCmdlet.ShouldProcess($EnvFile, 'Create the .env file')) {
        return
    }
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $password = [Convert]::ToBase64String($bytes) -replace '[+/=]', ''
    (Get-Content (Join-Path $DatabaseDir '.env.example')) -replace '^GQS_DB_PASSWORD=.*', "GQS_DB_PASSWORD=$password" |
        Set-Content -Path $EnvFile -Encoding utf8
    Write-Output '.env file created with a random password.'
}

# GQS reads the password from its own folder: it is copied there on every start.
function Copy-Password {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    $gqsDir = Join-Path $HOME '.gqs'
    $target = Join-Path $gqsDir 'database.password'
    if (-not $PSCmdlet.ShouldProcess($target, 'Write the database password')) {
        return
    }
    $line = @(Get-Content $EnvFile) -match '^GQS_DB_PASSWORD=' | Select-Object -First 1
    if (-not $line) {
        throw "$EnvFile holds no GQS_DB_PASSWORD line."
    }
    New-Item -ItemType Directory -Force -Path $gqsDir | Out-Null
    [System.IO.File]::WriteAllText($target, ($line -replace '^GQS_DB_PASSWORD=', ''))
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker was not found. Install Docker Desktop, then run this script again.'
}
if (-not (Test-Path $EnvFile)) {
    New-EnvFile
}
# The template value is public: it must never become the password.
if (Select-String -Path $EnvFile -Pattern '^GQS_DB_PASSWORD=a-remplacer' -Quiet) {
    throw "$EnvFile still holds the template password. Delete it, then run this script again."
}

docker compose --project-directory $DatabaseDir up -d --wait --wait-timeout $TimeoutSeconds
if ($LASTEXITCODE -ne 0) {
    throw 'docker compose up failed.'
}
Copy-Password
Write-Output 'The GQS database is ready on 127.0.0.1:5433.'
