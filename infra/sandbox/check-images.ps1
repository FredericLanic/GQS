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

# Reminder: for each base image of the Dockerfile (Java LTS 17, 21, 25), tells whether a new digest exists
# for the same tag. Changes nothing: read-only (no image is downloaded). Dependabot does not track these images (D26).
# Usage: .\infra\sandbox\check-images.ps1
# Exit code: 0 everything is up to date, 1 at least one digest has changed, 2 the check could not be done.

$ErrorActionPreference = 'Stop'
$dockerfile = Join-Path $PSScriptRoot 'Dockerfile'
$pattern = '^FROM (?<image>[^@ ]+)@(?<digest>sha256:[0-9a-f]+) AS jdk'
$images = Select-String -Path $dockerfile -Pattern $pattern
if (-not $images) {
    Write-Error "No image found in $dockerfile."
    exit 2
}

$outdated = $false
foreach ($line in $images) {
    $image = $line.Matches[0].Groups['image'].Value
    $pinned = $line.Matches[0].Groups['digest'].Value
    $current = docker buildx imagetools inspect --format '{{.Manifest.Digest}}' $image 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $current) {
        Write-Error "Cannot read the digest of $image (Docker or network)."
        exit 2
    }
    if ($current -eq $pinned) {
        Write-Output "Up to date: $image"
    } else {
        Write-Output "New digest: $image"
        Write-Output "  in the Dockerfile: $pinned"
        Write-Output "  published:         $current"
        $outdated = $true
    }
}

if ($outdated) {
    Write-Output 'To update: replace the digest in infra/sandbox/Dockerfile, rebuild the images (see README), then run mvnw verify.'
    exit 1
}
exit 0
