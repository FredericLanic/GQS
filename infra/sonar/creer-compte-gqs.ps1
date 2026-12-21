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
# Crée le compte technique « gqs-analyse » dans SonarQube et un jeton pour lui : celui que GQS utilise (variable
# GQS_SONAR_TOKEN). Le compte n'est PAS administrateur : il peut seulement lancer des analyses et créer des projets.
# Le jeton administrateur de .env ne sert qu'à lancer ce script : ne jamais le donner à GQS.
# Le script peut être relancé : le compte est gardé, et un nouveau jeton remplace l'ancien (un jeton ne se relit pas).
# Le jeton est écrit seul dans la sortie, une seule fois ; les messages vont dans le flux d'information.
# Jeton administrateur : variable d'environnement SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env (User Token, squ_).
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : .\infra\sonar\creer-compte-gqs.ps1 [-WhatIf]

[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$Login = 'gqs-analyse'
$TokenName = 'gqs'
$SonarDir = $PSScriptRoot
$SonarUrl = if ($env:SONAR_URL) { $env:SONAR_URL } else { 'http://localhost:9000' }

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

# Renvoie un mot de passe tiré au hasard : le compte ne sert qu'avec son jeton, le mot de passe est jeté.
function Get-RandomPassword {
    $bytes = [byte[]]::new(24)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    return 'Gqs-' + [Convert]::ToHexString($bytes) + '-A1'
}

function New-GqsAccount {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if ($PSCmdlet.ShouldProcess($Login, 'Créer le compte')) {
        Invoke-SonarApi Post 'api/users/create' @{ login = $Login; name = 'GQS analyse'; password = (Get-RandomPassword) } | Out-Null
        Write-Information "Compte $Login créé." -InformationAction Continue
    }
}

# « scan » : lancer des analyses ; « provisioning » : créer des projets. Pas d'administration.
function Grant-GqsPermission {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Permission)
    if ($PSCmdlet.ShouldProcess($Login, "Accorder « $Permission »")) {
        Invoke-SonarApi Post 'api/permissions/add_user' @{ login = $Login; permission = $Permission } | Out-Null
    }
}

function New-GqsToken {
    [CmdletBinding(SupportsShouldProcess)]
    param()
    if ($PSCmdlet.ShouldProcess($Login, 'Générer le jeton')) {
        $existing = (Invoke-SonarApi Get 'api/user_tokens/search' @{ login = $Login }).userTokens | Where-Object name -eq $TokenName
        if ($existing) {
            Invoke-SonarApi Post 'api/user_tokens/revoke' @{ login = $Login; name = $TokenName } | Out-Null
        }
        $generated = Invoke-SonarApi Post 'api/user_tokens/generate' @{ login = $Login; name = $TokenName; type = 'USER_TOKEN' }
        if (-not $generated.token) {
            throw "SonarQube n'a pas renvoyé de jeton."
        }
        Write-Information "Compte $Login prêt (analyse et création de projets, sans administration)." -InformationAction Continue
        Write-Information 'Jeton ci-dessous, affiché une seule fois : le mettre dans la variable GQS_SONAR_TOKEN.' -InformationAction Continue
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
