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
# Fait le ménage dans SonarQube : les projets créés par GQS (clé « gqs:auteur:depot ») sans analyse depuis longtemps.
# Sans -Supprimer, le script MONTRE seulement ce qu'il supprimerait. Les autres projets de Sonar ne sont jamais touchés,
# et un projet GQS jamais analysé est montré mais gardé.
# Supprimer un projet efface son historique et les points sensibles déjà revus ; GQS le recrée à la prochaine analyse.
# Ne pas lancer avec -Supprimer pendant « gqs analyse » ou « gqs process ».
# Jeton administrateur : variable d'environnement SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env (User Token, squ_).
# Le compte gqs-analyse ne peut rien supprimer, et ce script ne change pas ses droits.
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : .\infra\sonar\menage-projets-gqs.ps1 [-Jours 90] [-Supprimer] [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param(
    [ValidateRange(1, 9999)][int]$Jours = 90,
    [switch]$Supprimer
)

$ErrorActionPreference = 'Stop'
$SonarDir = $PSScriptRoot
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }
# La clé exacte que GQS donne à un dépôt : la recherche de Sonar, elle, trouve « gqs: » n'importe où dans le nom.
$GqsKey = '^gqs:[a-z0-9-]+:[a-z0-9._-]+$'
$PageSize = 500

# Renvoie le jeton administrateur, depuis l'environnement ou le fichier .env, et s'arrête s'il manque.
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
    throw "Jeton administrateur introuvable : définir SONAR_TOKEN, ou ajouter SONAR_TOKEN=… dans $envFile."
}

# Traduit l'échec d'un appel à l'API Sonar en un message clair.
function Get-SonarErrorMessage($ErrorRecord) {
    $response = $ErrorRecord.Exception.Response
    if (-not $response) {
        return "SonarQube injoignable sur $SonarUrl. Est-il démarré (demarrer-sonar) ?"
    }
    switch ([int]$response.StatusCode) {
        401 { return 'Jeton administrateur refusé : il est faux ou expiré.' }
        403 { return "Droit d'administration manquant : utiliser un jeton de type User Token d'un administrateur." }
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

# Renvoie les projets de GQS qui répondent au filtre, toutes pages lues.
function Get-GqsProject([hashtable]$Filter) {
    $page = 1
    do {
        $answer = Invoke-SonarApi Get 'api/projects/search' (@{ q = 'gqs:'; ps = $PageSize; p = $page } + $Filter)
        if ($null -eq $answer.paging.total) {
            throw 'Réponse de SonarQube inattendue : liste des projets illisible.'
        }
        $answer.components | Where-Object key -cmatch $GqsKey
        $more = $page * $PageSize -lt $answer.paging.total
        $page++
    } while ($more)
}

# Renvoie le jour de la dernière analyse, que PowerShell l'ait lu comme une date ou comme un texte.
function Get-AnalysisDay($Project) {
    $date = $Project.lastAnalysisDate
    if (-not $date) { return '' }
    if ($date -is [datetime]) { return $date.ToString('yyyy-MM-dd') }
    return ([string]$date).Substring(0, 10)
}

# Écrit un titre avec le nombre de projets, puis les projets.
function Show-GqsProject([string]$Title, [object[]]$Project) {
    Write-Output "$Title : $($Project.Count)"
    foreach ($one in $Project) {
        Write-Output "  $($one.key) $(Get-AnalysisDay $one)".TrimEnd()
    }
}

function Remove-GqsProject {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Key)
    if ($PSCmdlet.ShouldProcess($Key, 'Supprimer le projet Sonar')) {
        Invoke-SonarApi Post 'api/projects/delete' @{ project = $Key } | Out-Null
        Write-Output "Supprimé : $Key"
    }
}

$adminToken = Read-AdminToken
$script:AuthHeader = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${adminToken}:")) }
$limit = (Get-Date).AddDays(-$Jours).ToString('yyyy-MM-dd')

# La date est revérifiée ici : si Sonar ignorait le filtre, tous les projets seraient supprimés.
$old = @(Get-GqsProject @{ analyzedBefore = $limit } | Where-Object {
        $day = Get-AnalysisDay $_
        $day -and [string]::CompareOrdinal($day, $limit) -lt 0
    })
$never = @(Get-GqsProject @{ onProvisionedOnly = 'true' })
Show-GqsProject "Projets GQS sans analyse depuis le $limit ($Jours jours)" $old
Show-GqsProject 'Projets GQS jamais analysés, gardés' $never

if ($old.Count -eq 0) {
    Write-Output 'Rien à supprimer.'
} elseif (-not $Supprimer) {
    Write-Output "Rien n'a été supprimé. Pour supprimer les projets sans analyse depuis le $limit : ajouter -Supprimer."
} else {
    foreach ($project in $old) {
        Remove-GqsProject $project.key
    }
}
