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

-- Le nombre de fois où la demande a été prise : celle qui a échoué par une panne repasse derrière les autres.
ALTER TABLE queued_project ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;

-- Le résultat. Un verdict (statut DONE) a un commit, un verdict et un rapport JSON ; un échec (FAILED) a une raison.
ALTER TABLE queued_project ADD COLUMN finished_at TEXT;
ALTER TABLE queued_project ADD COLUMN commit_sha TEXT;
ALTER TABLE queued_project ADD COLUMN verdict TEXT;
ALTER TABLE queued_project ADD COLUMN report TEXT;
ALTER TABLE queued_project ADD COLUMN failure TEXT;
