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

-- Le programme qui a pris la demande et le moment de la prise. La demande reste WAITING : elle n'est « en cours » que
-- tant que ce programme tourne. Après un arrêt brutal, ces colonnes ne demandent donc aucune réparation (D54).
ALTER TABLE queued_project ADD COLUMN started_at TEXT;
ALTER TABLE queued_project ADD COLUMN runner_pid INTEGER;
ALTER TABLE queued_project ADD COLUMN runner_started_at TEXT;
