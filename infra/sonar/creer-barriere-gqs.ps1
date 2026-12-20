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

# Crée ou met à jour la barrière qualité « GQS » dans SonarQube, puis en fait la barrière par défaut.
# Les seuils viennent de barriere-gqs.conditions. Le script peut être relancé : le résultat est le même.
# Jeton : variable d'environnement SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env.
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : .\infra\sonar\creer-barriere-gqs.ps1 [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$GateName = 'GQS'
$SonarDir = $PSScriptRoot
$ConditionsFile = Join-Path $SonarDir 'barriere-gqs.conditions'
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }

# Renvoie le jeton Sonar, depuis l'environnement ou le fichier .env, et s'arrête s'il manque.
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
    throw "Jeton Sonar introuvable : définir SONAR_TOKEN, ou ajouter SONAR_TOKEN=… dans $envFile."
}

# Traduit l'échec d'un appel à l'API Sonar en un message clair.
function Get-SonarErrorMessage($ErrorRecord) {
    $response = $ErrorRecord.Exception.Response
    if (-not $response) {
        return "SonarQube injoignable sur $SonarUrl. Est-il démarré (demarrer-sonar) ?"
    }
    switch ([int]$response.StatusCode) {
        401 { return 'Jeton Sonar refusé : il est faux ou expiré.' }
        403 { return "Droit « Administer Quality Gates » manquant : utiliser un jeton de type User Token d'un administrateur." }
        default {
            $detail = $ErrorRecord.ErrorDetails.Message
            return "Erreur SonarQube $([int]$response.StatusCode) : $detail"
        }
    }
}

# Appelle l'API Sonar ; les paramètres partent en formulaire pour un POST, en requête pour un GET.
function Invoke-SonarApi([string]$Method, [string]$Path, [hashtable]$Parameters = @{}) {
    try {
        return Invoke-RestMethod -Method $Method -Uri "$SonarUrl/$Path" -Headers $script:AuthHeader -Body $Parameters
    } catch {
        throw (Get-SonarErrorMessage $_)
    }
}

# Lit les conditions du fichier de seuils : une par ligne, « métrique opérateur seuil ».
function Read-GateCondition {
    Get-Content $ConditionsFile |
        Where-Object { $_ -match '\S' -and $_ -notmatch '^\s*#' } |
        ForEach-Object {
            $fields = -split $_
            if ($fields.Count -ne 3) {
                throw "Ligne invalide dans $ConditionsFile : « $_ » (attendu : métrique opérateur seuil)."
            }
            [pscustomobject]@{ Metric = $fields[0]; Op = $fields[1]; Error = $fields[2] }
        }
}

# Vérifie toutes les conditions avant de toucher au serveur, pour ne jamais laisser une barrière à moitié faite.
function Assert-GateConditionValid($Conditions) {
    $knownMetrics = (Invoke-SonarApi Get 'api/metrics/search' @{ ps = 500 }).metrics.key
    foreach ($condition in $Conditions) {
        if ($condition.Metric -notin $knownMetrics) {
            throw "Métrique inconnue de SonarQube : $($condition.Metric)."
        }
        if ($condition.Op -notin 'GT', 'LT') {
            throw "Opérateur invalide pour $($condition.Metric) : $($condition.Op) (GT ou LT)."
        }
        if ($condition.Error -notmatch '^\d+(\.\d+)?$') {
            throw "Seuil invalide pour $($condition.Metric) : $($condition.Error)."
        }
    }
}

# Renvoie la barrière qualité de ce nom, ou $null si elle n'existe pas encore.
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
    if ($PSCmdlet.ShouldProcess($Name, 'Créer la barrière qualité')) {
        Invoke-SonarApi Post 'api/qualitygates/create' @{ name = $Name } | Out-Null
    }
}

function Remove-GateCondition {
    [CmdletBinding(SupportsShouldProcess)]
    param($Condition)
    if ($PSCmdlet.ShouldProcess("$($Condition.metric) $($Condition.op) $($Condition.error)", 'Retirer la condition')) {
        Invoke-SonarApi Post 'api/qualitygates/delete_condition' @{ id = $Condition.id } | Out-Null
    }
}

function Add-GateCondition {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$GateName, $Condition)
    if ($PSCmdlet.ShouldProcess("$($Condition.Metric) $($Condition.Op) $($Condition.Error)", 'Ajouter la condition')) {
        Invoke-SonarApi Post 'api/qualitygates/create_condition' @{
            gateName = $GateName; metric = $Condition.Metric; op = $Condition.Op; error = $Condition.Error
        } | Out-Null
    }
}

function Set-DefaultQualityGate {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Name)
    if ($PSCmdlet.ShouldProcess($Name, 'Définir comme barrière par défaut')) {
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
    Write-Output "Barrière « $GateName » prête, par défaut, avec $($conditions.Count) conditions."
}
