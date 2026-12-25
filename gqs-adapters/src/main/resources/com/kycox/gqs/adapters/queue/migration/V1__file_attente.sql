-- Copyright (C) 2026  Frédéric Lanic
--
-- This program is free software: you can redistribute it and/or modify
-- it under the terms of the GNU Affero General Public License as published
-- by the Free Software Foundation, either version 3 of the License, or
-- any later version.
--
-- This program is distributed in the hope that it will be useful,
-- but WITHOUT ANY WARRANTY; without even the implied warranty of
-- MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
-- GNU Affero General Public License for more details.
--
-- You should have received a copy of the GNU Affero General Public License
-- along with this program.  If not, see <https://www.gnu.org/licenses/>.

-- Les dépôts à juger. Le propriétaire et le nom sont gardés à part. À la relecture, l'adresse doit être reconstruite
-- puis vérifiée par RepositoryUrl.parse : le fichier a pu être modifié.
CREATE TABLE queued_project (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  owner    TEXT NOT NULL,
  name     TEXT NOT NULL,
  ref      TEXT NOT NULL,
  status   TEXT NOT NULL,
  added_at TEXT NOT NULL
);

-- Une seule demande en attente par dépôt (casse ignorée, comme GitHub) et par référence.
CREATE UNIQUE INDEX queued_project_waiting
  ON queued_project (lower(owner), lower(name), ref)
  WHERE status = 'WAITING';
