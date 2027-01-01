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

-- Chaque demande garde le compte qui l'a ajoutée (D79). Sans compte : la ligne de commande, le jeton de l'API et les
-- demandes d'avant cette version ; seuls les administrateurs les voient sur le site.
ALTER TABLE queued_project ADD COLUMN account_id BIGINT REFERENCES account (id);

-- Deux comptes ont chacun leur demande en attente d'un même dépôt ; « sans compte » vaut pour un seul.
DROP INDEX queued_project_waiting;
CREATE UNIQUE INDEX queued_project_waiting
  ON queued_project (account_id, lower(owner), lower(name), ref) NULLS NOT DISTINCT
  WHERE status = 'WAITING';

-- La liste des demandes d'un compte.
CREATE INDEX queued_project_account ON queued_project (account_id, id);
