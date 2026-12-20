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

# Rappel : pour chaque image de base du Dockerfile (Java LTS 17, 21, 25), dit si une nouvelle empreinte existe
# pour le même tag. Ne modifie rien : lecture seule (aucune image téléchargée). Dependabot ne suit pas ces images (D26).
# Usage : .\infra\sandbox\verifier-images.ps1
# Code de sortie : 0 tout est à jour, 1 au moins une empreinte a changé, 2 vérification impossible.

$ErrorActionPreference = 'Stop'
$dockerfile = Join-Path $PSScriptRoot 'Dockerfile'
$pattern = '^FROM (?<image>[^@ ]+)@(?<digest>sha256:[0-9a-f]+) AS jdk'
$images = Select-String -Path $dockerfile -Pattern $pattern
if (-not $images) {
    Write-Error "Aucune image trouvée dans $dockerfile."
    exit 2
}

$outdated = $false
foreach ($line in $images) {
    $image = $line.Matches[0].Groups['image'].Value
    $pinned = $line.Matches[0].Groups['digest'].Value
    $current = docker buildx imagetools inspect --format '{{.Manifest.Digest}}' $image 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $current) {
        Write-Error "Impossible de lire l'empreinte de $image (Docker ou réseau)."
        exit 2
    }
    if ($current -eq $pinned) {
        Write-Output "À jour       : $image"
    } else {
        Write-Output "Nouvelle empreinte : $image"
        Write-Output "  actuelle dans le Dockerfile : $pinned"
        Write-Output "  publiée                     : $current"
        $outdated = $true
    }
}

if ($outdated) {
    Write-Output 'Pour mettre à jour : remplacer l''empreinte dans infra/sandbox/Dockerfile, reconstruire les images (voir README), puis lancer mvnw verify.'
    exit 1
}
exit 0
