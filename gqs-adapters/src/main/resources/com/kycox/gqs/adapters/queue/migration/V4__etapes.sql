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

-- Les étapes de l'analyse en cours, dans l'ordre de leur numéro. Une même étape peut revenir. Elles sont effacées quand
-- l'analyse s'arrête ; après un arrêt brutal, elles restent jusqu'à la prise suivante, sans être montrées (D66).
CREATE TABLE analysis_step (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  request_id  INTEGER NOT NULL,
  step        TEXT NOT NULL,
  started_at  TEXT NOT NULL,
  finished_at TEXT
);

CREATE INDEX analysis_step_request ON analysis_step (request_id);
