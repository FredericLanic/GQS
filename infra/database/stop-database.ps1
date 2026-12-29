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

# Stops the PostgreSQL database of GQS. Its data is kept.
# Usage: .\infra\database\stop-database.ps1

$ErrorActionPreference = 'Stop'
# Compose needs a value even to stop: the template serves when .env is lost.
$EnvFile = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path $EnvFile)) {
    $EnvFile = Join-Path $PSScriptRoot '.env.example'
}
docker compose --project-directory $PSScriptRoot --env-file $EnvFile stop
if ($LASTEXITCODE -ne 0) {
    throw 'docker compose stop failed.'
}
