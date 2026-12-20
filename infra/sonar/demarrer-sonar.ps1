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

# Démarre le serveur SonarQube local de GQS et attend qu'il soit prêt.
# Usage : .\infra\sonar\demarrer-sonar.ps1

$ErrorActionPreference = 'Stop'
$SonarDir = $PSScriptRoot
$EnvFile = Join-Path $SonarDir '.env'
$StatusUrl = 'http://localhost:9000/api/system/status'
$TimeoutSeconds = 300

# Crée .env depuis le modèle, avec un mot de passe de base tiré au hasard.
function New-EnvFile {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if (-not $PSCmdlet.ShouldProcess($EnvFile, 'Créer le fichier .env')) {
        return
    }
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $password = [Convert]::ToBase64String($bytes) -replace '[+/=]', ''
    (Get-Content (Join-Path $SonarDir '.env.example')) -replace '^SONAR_DB_PASSWORD=.*', "SONAR_DB_PASSWORD=$password" |
        Set-Content -Path $EnvFile -Encoding utf8
    Write-Output "Fichier .env créé avec un mot de passe aléatoire."
}

# Renvoie l'état du serveur (UP, STARTING…), ou $null s'il ne répond pas encore.
function Get-SonarStatus {
    try {
        return Invoke-RestMethod -Uri $StatusUrl -TimeoutSec 5
    } catch {
        return $null
    }
}

# Attend que le serveur réponde UP, ou s'arrête en erreur après le délai.
function Wait-SonarUp {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $status = Get-SonarStatus
        if ($status -and $status.status -eq 'UP') {
            return $status
        }
        Start-Sleep -Seconds 5
    }
    throw "SonarQube n'est pas prêt après $TimeoutSeconds s. Voir : docker compose logs sonarqube"
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker est introuvable. Installer Docker Desktop, puis relancer ce script.'
}
if (-not (Test-Path $EnvFile)) {
    New-EnvFile
}

docker compose --project-directory $SonarDir up -d
if ($LASTEXITCODE -ne 0) {
    throw 'docker compose up a échoué.'
}

Write-Output 'Attente du démarrage de SonarQube (1 à 3 minutes)…'
$status = Wait-SonarUp
Write-Output "SonarQube $($status.version) est prêt : http://localhost:9000"
